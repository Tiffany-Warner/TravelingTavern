// TravelingTavern bridge part for the questions the Memory Books extension asks in pop-ups of its own. Injected by the app before
// bridge.js, which calls the factory below once with its kit. Memory Books' names come only from
// window.__ttSelectors.memoryBooks.questions (st-selectors.js).
//
// While the app's own chat is on view, such a pop-up is taken out of sight as it opens and posted as `memoryQuestion`; the app
// shows a sheet of its own. `answerMemoryQuestion` presses the pop-up's own button, so Memory Books goes on as if the user had
// tapped there. `memoryQuestionClosed` follows when it is over, whoever ended it. The kinds:
//   needsLorebook     a memory (or something else to keep) is due, and the chat has no lorebook, or it can't be opened
//   confirmMemory     it asks before it makes a memory, most often because it is a long one
//   suggestSummary    there are enough memories for an Arc, or enough of those for a Chapter …
//   progressPending   a memory was saved, but where it ends couldn't be kept, as the chat changed meanwhile
//   unfinishedSummary the page ended while an Arc (a Chapter …) was being saved; asked when the next page loads
//   rollBackMemories  messages in the middle of the chat were deleted, and they are part of memories
//   rollBackSummaries those memories are part of summaries, which would go too
//
// An automatic memory asks in the middle of the reply that set it off, and SillyTavern saves that reply only once the pop-up is
// closed. So the questions of automatic memories, and suggestSummary, are closed at once (Cancel, which writes nothing) and only
// the app goes on asking (`waits` false): it then asks for the memory itself, with `makeMemory`, once the user has answered.
//
// Nothing waits unseen for good: a pop-up whose button is missing or doesn't work is shown again as it is, one whose chat is
// no longer the open one is closed without an answer, and full SillyTavern shows them all. A pop-up this file doesn't know, and
// any in a group chat, is Memory Books' own to show.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const MB = S.memoryBooks;
        const M = MB.questions;
        const Q = S.popups;
        /** How long a pop-up may take to go after its button was pressed. */
        const CLOSE_LIMIT = 5000;
        /** How long Memory Books may take to be free again after that. */
        const IDLE_LIMIT = 3000;
        /** How long Memory Books may take to move where the memories end: it saves the chat and reads it back. */
        const PROGRESS_LIMIT = 40000;
        const SAVE_LIMIT = 8000;
        const STEP = 100;

        /** SillyTavern's `translate(fallback, key)`; null until Memory Books is known to be on, in a version this file knows. */
        let translate = null;
        /** () → the names of all lorebooks the page knows. */
        let lorebooks = null;
        let started = false;
        let lastId = 0;
        /** The question the app was told of: `{ id, kind, dialog, chat, isAutomatic, data }`, or null. `dialog` is null once that was closed and only the app asks. */
        let shown = null;
        let isAnswering = false;
        /** The memory the user said yes to after its pop-up was closed: `{ start, end }`. The one that opens for it gets that answer. */
        let confirmed = null;
        /** Pop-ups that opened in full SillyTavern: the user may have asked for them there. */
        const openedInFull = new WeakSet();
        /** Recovery pop-ups whose saved summaries are being ticked off. */
        const settling = new WeakSet();
        /** Pop-ups given back to the page: Memory Books shows them itself. */
        const givenBack = new WeakSet();

        function onReady(ctx) {
            if (started) return;
            started = true;
            Promise.all([kit.memoryBooksOn(), kit.memoryBook().checkedVersion(M.versions), kit.translator(), kit.lorebookLister()]).then(function (results) {
                if (!results[0] || !results[1] || !document.body || typeof MutationObserver !== 'function') return;
                translate = results[2];
                lorebooks = results[3];
                new MutationObserver(check).observe(document.body, { childList: true });
                ctx[S.context.eventSource].on(ctx[S.context.eventTypes][S.events.chatChanged], onChatChanged);
                check();
            }).catch(function (e) {
                started = false;
                kit.postError('Memory Books questions failed: ' + e);
            });
        }

        function isLive(dialog) {
            return !!dialog.open && dialog.isConnected && !dialog.hasAttribute(Q.closing);
        }

        function isAppsChat() {
            return document.body.classList.contains(S.cleanClass);
        }

        /** Tells of a question that closed, then of the next one. One at a time. */
        function check() {
            if (!translate) return;
            if (shown && shown.dialog && !isLive(shown.dialog)) closeShown();
            const dialogs = Array.from(document.querySelectorAll(Q.open)).filter(isLive);
            if (!isAppsChat()) {
                dialogs.forEach(function (dialog) { openedInFull.add(dialog); });
                return;
            }
            if (!shown || !shown.dialog) dialogs.some(take);
        }

        /** Shows [dialog]'s question in the app; false when it isn't one the app can ask. */
        function take(dialog) {
            if (givenBack.has(dialog) || kit.memoryBook().ownsPopup(dialog)) return false;
            const chat = kit.openChat();
            if (settling.has(dialog)) return true;
            if (chat && settleSaved(dialog)) return true;
            const found = chat ? read(dialog) : null;
            if (!found) return false;
            const isMemory = found.kind === 'needsLorebook' || found.kind === 'confirmMemory';
            const isAutomatic = isMemory && !openedInFull.has(dialog) && !kit.memoryBook().asked();
            const isLetGo = isAutomatic || found.kind === 'suggestSummary';
            dialog.classList.add(M.asked);
            if (found.kind === 'confirmMemory' && isConfirmed(found)) {
                pressQuietly(dialog, Q.okButton);
                return true;
            }
            if (isLetGo) pressQuietly(dialog, Q.cancelButton);
            // The app is asking already, the user has put it off, or it has its lorebook by now.
            if (isLetGo && (shown || (isAutomatic && (isPutOff() || isSettled(dialog, found))))) return true;
            if (shown) closeShown();
            shown = { id: ++lastId, kind: found.kind, dialog: isLetGo ? null : dialog, chat: chat, isAutomatic: isAutomatic, data: found };
            if (!isLetGo) dialog.addEventListener('close', check);
            kit.post('memoryQuestion', Object.assign({ id: shown.id, chat: chat, waits: !isLetGo }, found));
            return true;
        }

        /** The user said yes to this memory a moment ago. */
        function isConfirmed(found) {
            const asked = confirmed;
            confirmed = null;
            return !!asked && !!kit.memoryBook().asked() && asked.start === found.start && asked.end === found.end;
        }

        /** Answers [dialog] with [button] without the app; it shows again as it is when that doesn't close it. */
        function pressQuietly(dialog, button) {
            press(dialog, button).then(function (error) {
                if (!error) return;
                givenBack.add(dialog);
                dialog.classList.remove(M.asked);
                kit.memoryBook().checkPopups();
            });
        }

        function closeShown() {
            const closed = shown;
            shown = null;
            if (closed.dialog) closed.dialog.removeEventListener('close', check);
            kit.post('memoryQuestionClosed', { id: closed.id });
        }

        /** The shown question is over, but its pop-up has more to ask: the next `check` asks it. */
        function askAnew() {
            shown.dialog.classList.remove(M.asked);
            closeShown();
        }

        /** Memory Books' own pop-up shows again as it is, and the app's sheet goes. */
        function giveBack(isForGood) {
            if (!shown) return;
            if (shown.dialog) {
                if (isForGood) givenBack.add(shown.dialog);
                shown.dialog.classList.remove(M.asked);
            }
            closeShown();
            kit.memoryBook().checkPopups();
        }

        /** A question is about the chat it was asked in: in another one it can't be answered any more. An unfinished summary can. */
        function onChatChanged() {
            if (isAnswering) return;
            // One that opened before any chat did can be asked now.
            if (!shown) return check();
            const chat = kit.openChat();
            if (chat && chat.characterId === shown.chat.characterId && chat.chatFile === shown.chat.chatFile) return;
            const dialog = shown.dialog;
            if (shown.kind === 'unfinishedSummary') {
                askAnew();
                return check();
            }
            closeShown();
            if (dialog) pressQuietly(dialog, Q.cancelButton);
        }

        // ---- Reading the pop-ups

        function read(dialog) {
            // Its main window asks nothing: the user left it open, or the app opened it to make a summary.
            if (dialog.querySelector(M.mainWindow)) return null;
            if (dialog.querySelector(M.recovery.list)) return unfinishedSummary(dialog);
            if (dialog.querySelector(M.postpone)) return needsLorebook(dialog);
            if (dialog.querySelector(M.scene) && dialog.querySelector(M.scenePrompt)) return confirmMemory(dialog);
            const title = textOf(dialog.querySelector(M.title));
            if (title === '') return progressPending(dialog);
            if (title === say(M.titles.lorebook)) return needsLorebook(dialog);
            if (title === say(M.titles.summary)) return suggestSummary();
            if (title === say(M.titles.rollBack)) return rollBackMemories(dialog);
            if (title === say(M.titles.rollBackSummaries)) return rollBackSummaries(dialog);
            return null;
        }

        function textOf(element) {
            return element ? String(element.textContent || '').trim() : '';
        }

        function say(pair) {
            return String(translate(pair[0], pair[1])).trim();
        }

        function settings() {
            const own = (kit.context()[S.context.extensionSettings] || {})[MB.settingsKey] || {};
            return { own: own, module: own[MB.moduleSettings] || {} };
        }

        /** Memory Books' own part of the open chat's data; made when there is none and [create]. */
        function chatData(create) {
            const metadata = kit.context()[S.context.chatMetadata] || {};
            if (!metadata[MB.chatMetadataKey] && create) metadata[MB.chatMetadataKey] = {};
            return metadata[MB.chatMetadataKey] || {};
        }

        function messageTotal() {
            return (kit.context()[S.context.chat] || []).length;
        }

        /** The lorebook the open chat's memories go in, or null; a name whether or not there is such a lorebook. */
        function bookName() {
            const all = settings();
            const chat = kit.openChat();
            const name = all.module[MB.manualMode] === true
                ? kit.memoryBook().manualBook(all.own, chatData(false), chat && chat.characterId)
                : (kit.context()[S.context.chatMetadata] || {})[S.worldInfo.chatMetadataKey];
            return typeof name === 'string' && name ? name : null;
        }

        /** `{ book?, manual, start?, end? }`: the lorebook that can't be opened, and the messages a memory is due of. */
        function needsLorebook(dialog) {
            const found = { kind: 'needsLorebook', manual: settings().module[MB.manualMode] === true };
            const book = bookName();
            if (book) found.book = book;
            return Object.assign(found, dueMessages(dialog));
        }

        /**
         * The messages of the memory that waits for a lorebook: those the user asked for, else those of the automatic memory, counted
         * as Memory Books counts them. Empty when something else needs the lorebook, such as a side prompt.
         */
        function dueMessages(dialog) {
            const boundary = chatData(false)[MB.boundary];
            const first = Number.isInteger(boundary) ? boundary + 1 : 0;
            const newest = messageTotal() - 1;
            const asked = kit.memoryBook().asked();
            if (asked) return messages(Number.isInteger(asked.start) ? asked.start : first, Number.isInteger(asked.end) ? asked.end : newest);
            const module = settings().module;
            const keys = MB.settings.keys;
            if (module[keys.autoMemories] !== true) return {};
            const buffer = Math.min(50, Math.max(0, parseInt(module[M.buffer], 10) || 0));
            const isDue = module[keys.autoCount] === MB.settings.autoCounts.tokens
                ? !!dialog.querySelector(M.postpone) || textOf(dialog).indexOf(say(M.retry)) >= 0
                : newest - first + 1 >= module[keys.autoMessages] + buffer;
            return isDue ? messages(first, newest - buffer) : {};
        }

        function messages(start, end) {
            return start <= end ? { start: start, end: end } : {};
        }

        /** `{ start, end, tokens?, isLong, profile? }`; null when its messages can't be read. */
        function confirmMemory(dialog) {
            const text = textOf(dialog.querySelector(M.scene));
            const first = /#(\d+)/.exec(text);
            const range = kit.memoryBook().sceneRange();
            if (!first || range.start !== Number(first[1]) || range.end === null) return null;
            const found = { kind: 'confirmMemory', start: range.start, end: range.end, isLong: !!dialog.querySelector(M.warning) };
            const tokens = /(\d+)$/.exec(text);
            if (tokens) found.tokens = Number(tokens[1]);
            const profile = textOf(dialog.querySelector(M.profile));
            if (profile) found.profile = profile;
            return found;
        }

        /** `{ tier, count }`, from what Memory Books noted about its question; null for a kind the app can't make. */
        function suggestSummary() {
            const key = /^(\d+):(\d+)$/.exec(String(chatData(false)[M.suggested] || ''));
            const tier = key ? Number(key[1]) : 0;
            return tier >= 1 && tier <= MB.summary.tiers ? { kind: 'suggestSummary', tier: tier, count: Number(key[2]) } : null;
        }

        /** `{ start, end, next }`: the saved memory's messages, and where the next one would start. */
        function progressPending(dialog) {
            const row = progressRow(dialog);
            const saved = (settings().own[M.progress.key] || {})[M.progress.records] || {};
            const records = Object.values(saved).filter(function (record) { return record && row && record[M.progress.chatKey] === row.getAttribute(M.progress.rowKey); });
            const ends = records.map(function (record) { return record[M.progress.end]; });
            if (!records.length || !ends.every(Number.isInteger)) return null;
            const end = Math.max.apply(null, ends);
            const starts = records.map(function (record) {
                const before = (record[M.progress.origin] || {})[M.progress.before];
                return Number.isInteger(before) ? before + 1 : 0;
            });
            const start = Math.min.apply(null, starts);
            return start <= end ? { kind: 'progressPending', start: start, end: end, next: Math.min(end + 1, messageTotal()) } : null;
        }

        /** The open chat's row: the only one, with the two buttons a chat that is open has. */
        function progressRow(dialog) {
            const rows = dialog.querySelectorAll('[' + M.progress.rowKey + ']');
            return dialog.querySelector(M.progress.status) && rows.length === 1 && rows[0].querySelectorAll('button').length === 2 ? rows[0] : null;
        }

        /** The rows of a recovery pop-up with the record of each: `[{ row, record }]`. */
        function unfinished(dialog) {
            const records = settings().own[M.recovery.key];
            return Array.from(dialog.querySelectorAll(M.recovery.list + ' [' + M.recovery.rowKey + ']')).map(function (row) {
                const id = row.getAttribute(M.recovery.rowKey);
                return { row: row, record: (Array.isArray(records) ? records : []).find(function (one) { return one && one[M.recovery.id] === id; }) };
            });
        }

        /** `{ tier, book, title, unsure }` of the first summary in it; null for a kind the app doesn't know. */
        function unfinishedSummary(dialog) {
            const record = (unfinished(dialog)[0] || {}).record;
            if (!record) return null;
            const tier = Number((record[M.recovery.options] || {})[M.recovery.tier]);
            const title = String((record[M.recovery.candidate] || {})[M.recovery.title] || '').trim();
            if (!(tier >= 1 && tier <= MB.summary.tiers)) return null;
            return { kind: 'unfinishedSummary', tier: tier, book: String(record[M.recovery.book]), title: title, unsure: record[M.recovery.status] === M.recovery.unsure };
        }

        /**
         * True when [dialog] has summaries that are in their lorebook already: there is nothing to ask about them, so they are ticked
         * off unseen. What is left is asked after that; a pop-up with nothing left, or where that failed, is closed.
         */
        function settleSaved(dialog) {
            const saved = unfinished(dialog).filter(function (one) { return one.record && one.record[M.recovery.status] === M.recovery.saved; });
            if (!saved.length) return false;
            settling.add(dialog);
            dialog.classList.add(M.asked);
            (async function () {
                let error = null;
                for (const one of saved) error = await resume(dialog, one) || error;
                if (error || !unfinished(dialog).length) await press(dialog, Q.cancelButton);
            })().catch(function (e) {
                kit.postError('Unfinished summaries failed: ' + e);
            }).then(function () {
                settling.delete(dialog);
                if (isLive(dialog)) dialog.classList.remove(M.asked);
                kit.memoryBook().checkPopups();
                check();
            });
            return true;
        }

        /** Has Memory Books finish saving [one]. Null when that is over: its row is gone, or Memory Books isn't sure of it any more. */
        async function resume(dialog, one) {
            const button = one.row.querySelector(M.recovery.resume);
            if (!button) return 'failed';
            await followUpgrade(one.record);
            button.click();
            await until(function () { return !one.row.isConnected || !isLive(dialog) || !button.disabled; }, PROGRESS_LIMIT);
            return !one.row.isConnected || one.record[M.recovery.status] === M.recovery.unsure ? null : 'failed';
        }

        /**
         * SillyTavern may have rewritten the character filter of the entries [record]'s summary is made of since it noted their
         * hashes. Where that is all that changed, the hashes follow, or Memory Books would give the summary up. Nothing else is touched.
         */
        async function followUpgrade(record) {
            const R = M.recovery;
            const book = await (await kit.worldInfoModule())[S.worldInfo.module.load](record[R.book]);
            const entries = Object.values((book || {}).entries || {});
            (record[R.sources] || []).forEach(function (source) {
                const entry = entries.find(function (one) { return String(one.uid) === String(source[R.uid]); });
                if (!entry || contentHash(entry) === source[R.contentHash]) return;
                const before = beforeUpgrade(entry).find(function (one) { return contentHash(one) === source[R.contentHash]; });
                if (!before) return;
                if (hash(before) === source[R.hash]) source[R.hash] = hash(entry);
                source[R.contentHash] = contentHash(entry);
            });
        }

        /** What [entry] can have been before SillyTavern rewrote its filter: without one, or with the old kind of one. */
        function beforeUpgrade(entry) {
            const filter = entry[M.recovery.filter];
            if (!Array.isArray(filter)) return [];
            const without = Object.assign({}, entry);
            delete without[M.recovery.filter];
            const names = filter.map(function (one) { return one.name; });
            return [without].concat([false, true].map(function (isExclude) {
                return Object.assign({}, entry, { [M.recovery.filter]: { isExclude: isExclude, names: names, tags: [] } });
            }));
        }

        function contentHash(entry) {
            const content = Object.assign({}, entry);
            M.recovery.offKeys.forEach(function (key) { delete content[key]; });
            return hash(content);
        }

        /** Memory Books' own hash of an entry. */
        function hash(entry) {
            const text = JSON.stringify(entry, function (key, value) {
                if (!value || typeof value !== 'object' || Array.isArray(value)) return value;
                return Object.fromEntries(Object.keys(value).sort().map(function (name) { return [name, value[name]]; }));
            });
            let result = M.recovery.hashStart;
            for (let i = 0; i < text.length; i++) result = Math.imul(result ^ text.charCodeAt(i), M.recovery.hashStep);
            return (result >>> 0).toString(16).padStart(8, '0');
        }

        /** Saves the summary [question] is about (`save`), or has Memory Books forget about it (`forget`). Then the next one is asked. */
        async function settleSummary(question, answer) {
            const one = unfinished(question.dialog)[0];
            if (!one) return 'failed';
            if (answer === 'save') {
                const error = await resume(question.dialog, one);
                if (error) return error;
            } else {
                const button = one.row.querySelector(M.recovery.dismiss);
                // Without the button it became unsure just now; Memory Books has it from the next time on.
                if (!button) return finish(question, Q.cancelButton);
                button.click();
                if (!await until(function () { return !one.row.isConnected; }, PROGRESS_LIMIT)) return 'failed';
            }
            if (!unfinished(question.dialog).length) return finish(question, Q.cancelButton);
            if (shown === question) askAnew();
            return null;
        }

        /** `{ count }`: the memories the deleted messages are part of. Null when Memory Books is set to keep them. */
        function rollBackMemories(dialog) {
            if (settings().module[M.deletesMemories] !== true) return null;
            const template = say(M.rollBackBody);
            const slots = template.match(/\{\{\w+\}\}/g) || [];
            const pattern = template.replace(/[.*+?^${}()|[\]\\]/g, '\\$&').replace(/\\\{\\\{\w+\\\}\\\}/g, '(\\d+)');
            const found = new RegExp(pattern).exec(textOf(dialog));
            const count = found ? Number(found[1 + slots.indexOf('{{memories}}')]) : 0;
            return count > 0 ? { kind: 'rollBackMemories', count: count } : null;
        }

        /** `{ titles }`: the summaries that would go with their memories, without the lorebook's name Memory Books adds. */
        function rollBackSummaries(dialog) {
            const titles = Array.from(dialog.querySelectorAll(M.rows)).map(function (row) {
                const line = String((row.firstChild || row).textContent || '');
                const end = line.lastIndexOf(' \u2014 ');
                return (end > 0 ? line.slice(0, end) : line).trim();
            });
            return titles.length ? { kind: 'rollBackSummaries', titles: titles } : null;
        }

        // ---- Answers

        /** What each answer presses. What isn't here has a function of its own, and `later` is Cancel for every kind. */
        const BUTTONS = {
            needsLorebook: { again: Q.cancelButton },
            confirmMemory: { make: Q.okButton, fewer: Q.cancelButton },
            suggestSummary: { choose: Q.cancelButton },
            rollBackMemories: { all: M.all, affected: M.affected },
            rollBackSummaries: { remove: Q.okButton },
        };
        /** Answers that write nothing: they work whatever the chat is doing. */
        const HARMLESS = ['later', 'fewer', 'choose'];
        /** Answers to an automatic question that keep it from coming back after the next reply. */
        const PUT_OFF = ['later', 'fewer'];

        /**
         * Answers question [id] with [answer], a tap of the user's: `later` for each kind, and `lorebook` (with [value], its name) or
         * `again` for needsLorebook, `make` or `fewer` for confirmMemory, `choose` for suggestSummary, `move` or `keep` for
         * progressPending, `save` or `forget` for unfinishedSummary, `affected` or `all` for rollBackMemories, `remove` for rollBackSummaries. Answers `memoryQuestionResult`
         * tagged [requestId], once Memory Books has closed its pop-up: `gone` when it isn't open any more, `busy`, `loading` while the
         * chat is being read, or `failed`; Memory Books then shows its own pop-up, unless nothing was pressed yet.
         */
        function answerMemoryQuestion(requestId, id, answer, value) {
            respond(id, answer, value).catch(function (e) {
                kit.postError('answerMemoryQuestion failed: ' + e, 'answerMemoryQuestion');
                giveBack(true);
                return 'failed';
            }).then(function (error) {
                isAnswering = isAnswering && error === 'busy';
                // First that the question is over, so the app's sheet doesn't show again for a moment.
                check();
                kit.post('memoryQuestionResult', error ? { requestId: requestId, ok: false, error: error } : { requestId: requestId, ok: true });
            });
        }

        async function respond(id, answer, value) {
            if (isAnswering) return 'busy';
            const question = shown;
            if (!question || question.id !== id || (question.dialog && !isLive(question.dialog))) return 'gone';
            if (HARMLESS.indexOf(answer) < 0 && kit.chatIncomplete()) return 'loading';
            isAnswering = true;
            if (question.kind === 'progressPending' && answer !== 'later') return settleProgress(question, answer);
            if (question.kind === 'unfinishedSummary' && answer !== 'later') return settleSummary(question, answer);
            if (question.kind === 'needsLorebook' && answer === 'lorebook') return useLorebook(question, value);
            if (question.kind === 'needsLorebook' && answer === 'again' && question.data.book) await kit.learnLorebook(question.data.book);
            const button = answer === 'later' ? Q.cancelButton : BUTTONS[question.kind][answer];
            if (!button) return 'failed';
            if (HARMLESS.indexOf(answer) < 0) kit.noteChatWrite();
            if (question.isAutomatic && PUT_OFF.indexOf(answer) >= 0) putOff();
            if (!question.dialog && answer === 'make') confirmed = { start: question.data.start, end: question.data.end };
            return finish(question, button);
        }

        /** Presses [button], and gives the pop-up back when that didn't close it. A question without its pop-up is just over. */
        async function finish(question, button) {
            if (!question.dialog) {
                if (shown === question) closeShown();
                return null;
            }
            const error = await press(question.dialog, button);
            if (error && shown === question) giveBack(true);
            // The app may ask for the memory itself next.
            if (!error && question.kind === 'needsLorebook') await untilIdle();
            return error;
        }

        /** Presses [button] of [dialog]; null once it is closed. */
        async function press(dialog, button) {
            const found = dialog.querySelector(button);
            if (!found) return 'failed';
            found.click();
            return await until(function () { return !isLive(dialog); }, CLOSE_LIMIT) ? null : 'failed';
        }

        async function until(test, limit) {
            const end = Date.now() + limit;
            while (!test()) {
                if (Date.now() >= end) return false;
                await new Promise(function (resolve) { setTimeout(resolve, STEP); });
            }
            return true;
        }

        /** Memory Books takes no command while it still ends the one before. */
        async function untilIdle() {
            const end = Date.now() + IDLE_LIMIT;
            while (kit.memoryBook().asked() || await kit.memoryBook().isProcessing()) {
                if (Date.now() >= end) return;
                await new Promise(function (resolve) { setTimeout(resolve, STEP); });
            }
        }

        /** Automatic memories, and this question, wait for [M.putOffBy] more messages. It is saved along with the next message. */
        function putOff() {
            chatData(true)[M.nextPrompt] = messageTotal() + M.putOffBy;
        }

        function isPutOff() {
            const next = chatData(false)[M.nextPrompt];
            return Number.isInteger(next) && messageTotal() < next;
        }

        /** The chat got its lorebook while a second pop-up, from before that, was still to come. One about the lorebook itself names it. */
        function isSettled(dialog, found) {
            return !!found.book && lorebooks().indexOf(found.book) >= 0 && textOf(dialog).indexOf(found.book) < 0;
        }

        /**
         * The chat's memories go in lorebook [name] from now on. In Memory Books' manual mode that is its own setting, saved here;
         * else it is the chat's lorebook, which the app has set already.
         */
        async function useLorebook(question, name) {
            if (question.data.manual) {
                const data = chatData(true);
                const before = data[MB.manualLorebook];
                data[MB.manualLorebook] = name;
                kit.noteChatWrite();
                if (!await window.__ttSaveChat(kit, Date.now() + SAVE_LIMIT)) {
                    if (before === undefined) delete data[MB.manualLorebook]; else data[MB.manualLorebook] = before;
                    return 'failed';
                }
            }
            const error = await finish(question, Q.cancelButton);
            // Its manual pop-up puts automatic memories off when it is closed.
            if (!error) delete chatData(true)[M.nextPrompt];
            return error;
        }

        /** Moves where the memories end to the saved one's last message (`move`), or forgets about it (`keep`). */
        async function settleProgress(question, answer) {
            const row = progressRow(question.dialog);
            if (!row) return 'failed';
            const buttons = row.querySelectorAll('button');
            kit.noteChatWrite();
            if (answer === 'move') buttons[0].click();
            else if (!await discardProgress(question.dialog, buttons[1])) return 'failed';
            // Its buttons stop working while Memory Books is at it. The row goes when it worked; else they work again.
            await until(function () { return !row.isConnected || buttons[0].disabled; }, CLOSE_LIMIT);
            const isOver = await until(function () { return !row.isConnected || !isLive(question.dialog) || !buttons[0].disabled; }, PROGRESS_LIMIT);
            if (isOver && row.isConnected && isLive(question.dialog)) return 'failed';
            if (!isOver) {
                giveBack(true);
                return 'failed';
            }
            return isLive(question.dialog) ? finish(question, Q.cancelButton) : null;
        }

        /** Memory Books asks once more before it forgets it; the user has just said so in the app. */
        async function discardProgress(dialog, button) {
            const before = Array.from(document.querySelectorAll(Q.open));
            let confirm = null;
            button.click();
            await until(function () {
                confirm = Array.from(document.querySelectorAll(Q.open)).find(function (one) { return before.indexOf(one) < 0; }) || null;
                return !!confirm;
            }, CLOSE_LIMIT);
            if (!confirm || textOf(confirm.querySelector(M.title)) !== say(M.titles.discard)) return false;
            confirm.classList.add(MB.summary.driven);
            confirm.querySelector(Q.okButton).click();
            return until(function () { return !isLive(confirm); }, CLOSE_LIMIT);
        }

        /**
         * Whether deleting message [id] also deletes a memory, without a question: Memory Books rolls back, and it is the newest
         * message of the chat and part of a memory. For an older one it asks (`rollBackMemories`).
         */
        function deletesMemory(id) {
            if (!translate || !kit.openChat()) return false;
            const module = settings().module;
            const boundary = chatData(false)[MB.boundary];
            return module[MB.settings.keys.rollBack] === true && module[M.deletesMemories] === true &&
                Number.isInteger(boundary) && id <= boundary && id === messageTotal() - 1;
        }

        return {
            actions: { answerMemoryQuestion: answerMemoryQuestion },
            onReady: onReady,
            onFullSillyTavern: function () { if (!isAnswering) giveBack(false); },
            /** Before left-open.js, which leaves alone what the app shows. */
            onLeftFullSillyTavern: check,
            deletesMemory: deletesMemory,
        };
    });
})();
