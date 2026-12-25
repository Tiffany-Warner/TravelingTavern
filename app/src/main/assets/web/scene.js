// TravelingTavern bridge part for the Scene sheet (Chat → Scene). Injected by the app before bridge.js,
// which calls the factory below once with its kit and adds the returned actions to window.__ttBridge.
// SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// Mind read: while it is on in a chat, every other reply also shows what the character is secretly
// thinking. The model writes the thought because a hidden note, placed after the newest message, asks for
// it. The chat's data holds a copy of that note, so SillyTavern on a computer sends it too. In this page the
// note is picked anew at the start of every request, and the chat's own copy is put back after it.
// Nothing here asks the model for anything.
//
// Prompts, notes and messages are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** What Mind read asks for. The user's `{{char}}` macros are filled in by SillyTavern. */
    const MIND_READ_PROMPT = [
        "In {{char}}'s reply, show what {{char}} is secretly thinking: the thing they would never say out loud. Put it wherever in the reply it fits best. Write one thought, in first person, in {{char}}'s own voice and the language of the chat. Keep it to a sentence or two, never more than one short paragraph. Don't repeat what the reply already shows.",
        '',
        'Write the thought on its own line, with an empty line before and after it, like this:',
        '> 💭 the thought',
        '',
        'Lines like that are thoughts, not speech. {{char}} knows their own thoughts, but nobody else heard them.',
    ].join('\n');
    /** For replies without a thought, so the model doesn't copy the habit from earlier ones. */
    const NO_THOUGHT_NOTE = "[Some earlier replies may show {{char}}'s secret thoughts. They were never said out loud, so nobody else knows them. Don't write any in this reply.]";
    /** By how often: the line only the copy saved in the chat has, since on a computer nothing counts the replies. */
    const TURN_LINES = {
        2: "Only do this in every other reply: if {{char}}'s last reply has a thought, leave it out this time.",
        3: "Only do this in every third reply: if either of {{char}}'s last two replies has a thought, leave it out this time.",
    };

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const N = S.scene;
        const M = S.message;
        const E = N.entry;

        /** Counted from the request, for the whole change. Shorter than the app's own wait. */
        const SAVE_LIMIT_MS = 55000;

        /** The last change's end: two never run at once. */
        let last = Promise.resolve();
        /** The note picked for the reply whose request is being put together, or null. */
        let replyNote = null;
        /** A background request is being put together, maybe in the middle of a reply's. */
        let isQuiet = false;
        let isListening = false;
        /** The display script is in the page, but its save failed: the next turn-on saves again. */
        let scriptUnsaved = false;

        function isObject(value) {
            return !!value && typeof value === 'object' && !Array.isArray(value);
        }

        function hasOwn(object, key) {
            return Object.prototype.hasOwnProperty.call(object, key);
        }

        // ---- The notes

        /** Mind read shows a thought in every Nth reply. */
        function every() {
            return 2;
        }

        /** The note for a reply with a thought, as this page sends it. */
        function thoughtNote() {
            return '[' + MIND_READ_PROMPT + ']';
        }

        /** The copy of it for the chat's data. */
        function savedThoughtNote() {
            const line = TURN_LINES[every()];
            return '[' + MIND_READ_PROMPT + (line ? '\n' + line : '') + ']';
        }

        /** A saved note as SillyTavern's own injections are saved: after the newest message, as System. */
        function savedNote(text) {
            return {
                [E.text]: text, [E.position]: N.inChat, [E.depth]: 0,
                [E.scan]: false, [E.role]: N.system, [E.filter]: null,
            };
        }

        /** The open chat's saved injection [id], or null. */
        function savedEntry(metadata, id) {
            const all = metadata && metadata[N.injections];
            return isObject(all) && isObject(all[id]) ? all[id] : null;
        }

        // ---- Whose turn it is

        /** How many of the character's messages before [index] the model reads: hidden ones don't count. */
        function repliesBefore(messages, index) {
            return messages.slice(0, index).filter(function (message) {
                return !!message && !message[M.isUser] && !message[M.isSystem];
            }).length;
        }

        /**
         * Whether the reply written as message [index] of [messages] gets a thought: every [n]th one,
         * beginning with the first after Mind read was turned on, when there were [start] replies.
         */
        function isTurn(messages, index, start, n) {
            const since = repliesBefore(messages, index) - start;
            return ((since % n) + n) % n === 0;
        }

        /** The index of the message a request of [type] writes. */
        function writtenIndex(messages, type) {
            const latest = messages.length - 1;
            if (type === N.types.swipe || type === N.types.continue) return Math.max(latest, 0);
            // Regenerate on the user's message adds a reply; on the character's it replaces it.
            if (type === N.types.regenerate && latest >= 0 && !messages[latest][M.isUser]) return latest;
            return messages.length;
        }

        // ---- What goes along with a request

        /** Puts [text] in the page as Mind read's one note; '' for none. */
        function showNote(ctx, text) {
            ctx[N.setPrompt](N.promptPrefix + N.on, text, N.inChat, 0, false, N.system);
            ctx[N.setPrompt](N.promptPrefix + N.off, '', N.inChat, 0, false, N.system);
        }

        /** Puts the open chat's own notes back in the page, as SillyTavern does when a chat opens. */
        function showSavedNotes() {
            const ctx = kit.context();
            if (!ctx) return;
            [N.on, N.off].forEach(function (id) {
                const entry = savedEntry(ctx[S.context.chatMetadata], id);
                if (entry) ctx[N.setPrompt](N.promptPrefix + id, entry[E.text], entry[E.position], entry[E.depth], entry[E.scan], entry[E.role]);
                else delete ctx[N.prompts][N.promptPrefix + id];
            });
        }

        /** The note for a request of [type] in the open chat; null when the chat never had Mind read. */
        function noteFor(ctx, type) {
            const metadata = ctx[S.context.chatMetadata];
            const on = savedEntry(metadata, N.on);
            if (!on && !savedEntry(metadata, N.off)) return null;
            if (type === N.types.quiet) return '';
            if (!on || type === N.types.impersonate) return NO_THOUGHT_NOTE;
            const messages = ctx[S.context.chat] || [];
            const start = Number.isInteger(on.start) ? on.start : 0;
            return isTurn(messages, writtenIndex(messages, type), start, every()) ? thoughtNote() : NO_THOUGHT_NOTE;
        }

        /** Runs [step]; a failure is logged by its kind only, so a reply is never held up. */
        function safely(step) {
            try {
                step();
            } catch (e) {
                kit.postError('Mind read step failed: ' + (e && e.name));
            }
        }

        function onRequestStarted(type, options, dryRun) {
            if (dryRun) return;
            safely(function () {
                const ctx = kit.context();
                isQuiet = type === N.types.quiet;
                if (!isQuiet) replyNote = null;
                const note = noteFor(ctx, type);
                if (note === null) return;
                showNote(ctx, note);
                if (!isQuiet) replyNote = note;
            });
        }

        /**
         * The request is complete, so what happens to it later (an answer, Stop, a failure) no longer matters.
         * After a background request that ran while a reply's was being put together, the reply's note returns.
         */
        function onRequestBuilt(data, dryRun) {
            if (dryRun) return;
            safely(function () {
                const wasQuiet = isQuiet;
                isQuiet = false;
                if (wasQuiet && replyNote !== null) {
                    showNote(kit.context(), replyNote);
                    return;
                }
                replyNote = null;
                showSavedNotes();
            });
        }

        function onRequestOver() {
            replyNote = null;
            isQuiet = false;
            safely(showSavedNotes);
        }

        // ---- The open chat

        /**
         * Brings the open chat's copies up to date with this version's notes, in the page only: SillyTavern
         * saves them with its next save of the chat. Everything else in an entry stays, its `start` too.
         */
        function refreshCopies() {
            const metadata = kit.context()[S.context.chatMetadata];
            const on = savedEntry(metadata, N.on);
            const off = savedEntry(metadata, N.off);
            if (on) on[E.text] = savedThoughtNote();
            if (off) off[E.text] = NO_THOUGHT_NOTE;
        }

        /** Tells the app whether Mind read is on in the open chat; nothing while a chat is still loading. */
        function report() {
            const chat = kit.openChat();
            if (!chat || kit.chatLoading()) return;
            const on = savedEntry(kit.context()[S.context.chatMetadata], N.on) !== null;
            kit.post('mindRead', { characterId: chat.characterId, chatFile: chat.chatFile, on: on });
        }

        function onChatChanged() {
            safely(refreshCopies);
            onRequestOver();
            report();
        }

        function onReady(ctx) {
            if (!isListening) {
                isListening = true;
                const events = ctx[S.context.eventSource];
                const names = ctx[S.context.eventTypes];
                events.on(names[S.events.generationStarted], onRequestStarted);
                events.on(names[N.requestBuilt], onRequestBuilt);
                events.on(names[N.stopped], onRequestOver);
                events.on(names[S.events.chatChanged], onChatChanged);
            }
            onChatChanged();
        }

        // ---- The switch

        /** Writes Mind read [on] into the chat's data. Turned on again while on, it keeps its `start`. */
        function writeSwitch(ctx, metadata, on) {
            if (!isObject(metadata[N.injections])) metadata[N.injections] = {};
            const all = metadata[N.injections];
            if (on) {
                const messages = ctx[S.context.chat] || [];
                const start = all[N.on] && Number.isInteger(all[N.on].start) ? all[N.on].start : repliesBefore(messages, messages.length);
                all[N.on] = Object.assign(savedNote(savedThoughtNote()), { start: start });
                delete all[N.off];
            } else {
                all[N.off] = savedNote(NO_THOUGHT_NOTE);
                delete all[N.on];
            }
        }

        /** What [writeSwitch] replaces in [metadata]; the returned function puts exactly that back. */
        function rememberSwitch(metadata) {
            const had = hasOwn(metadata, N.injections);
            const all = isObject(metadata[N.injections]) ? metadata[N.injections] : {};
            const old = [N.on, N.off].filter(function (id) { return hasOwn(all, id); }).map(function (id) { return [id, all[id]]; });
            return function () {
                const now = metadata[N.injections];
                delete now[N.on];
                delete now[N.off];
                old.forEach(function (pair) { now[pair[0]] = pair[1]; });
                if (!had && Object.keys(now).length === 0) delete metadata[N.injections];
            };
        }

        /** Saves the open chat; true once the server has it. Gives up at [deadline]. */
        async function saveOpenChat(ctx, deadline) {
            const left = deadline - Date.now();
            const watch = kit.watchUpload(S.api.chatSaves[0], left);
            if (!watch) return false;
            let timer = null;
            try {
                const limit = new Promise(function (resolve) { timer = setTimeout(resolve, left); });
                await Promise.race([ctx[S.context.saveMetadata](), limit]);
                return await watch.uploaded();
            } finally {
                clearTimeout(timer);
                watch.stop();
            }
        }

        /** Null once Mind read is saved as [on] in the chat, else why not: `notFound`, `busy` or `failed`. */
        async function change(characterId, chatFile, on, deadline) {
            const script = await kit.scriptModule();
            const slash = await import(new URL(N.slashCommandsPath, location.href).href);
            if (Date.now() >= deadline) return 'failed';
            // From here to the write nothing waits, so what was checked still holds.
            const chat = kit.openChat();
            if (!chat || chat.characterId !== characterId || chat.chatFile !== chatFile || kit.chatLoading()) return 'notFound';
            const ctx = kit.context();
            if (kit.replyRunning(ctx) || script[S.isChatSaving]) return 'busy';
            const metadata = ctx[S.context.chatMetadata];
            const putBack = rememberSwitch(metadata);
            let isSaved = false;
            try {
                writeSwitch(ctx, metadata, on);
                slash[N.applySaved]();
                isSaved = await saveOpenChat(ctx, deadline);
            } finally {
                // Back to what the file still has, unless another chat is open by now.
                if (!isSaved && kit.context()[S.context.chatMetadata] === metadata) {
                    putBack();
                    if (replyNote === null) showSavedNotes();
                }
            }
            return isSaved ? null : 'failed';
        }

        /**
         * Turns Mind read on or off in character [characterId]'s chat [chatFile], which must be the open one,
         * and saves the chat. Answers `mindReadResult` tagged [requestId], after a fresh `mindRead`.
         */
        function setMindRead(requestId, characterId, chatFile, on) {
            const deadline = Date.now() + SAVE_LIMIT_MS;
            last = last
                .then(function () { return change(characterId, chatFile, on === true, deadline); })
                .catch(function (e) {
                    kit.postError('Mind read not saved: ' + (e && e.name));
                    return 'failed';
                })
                .then(function (error) {
                    // The answer goes out whatever happens here, so the app never waits for nothing.
                    safely(report);
                    kit.post('mindReadResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
                    if (error === null && on === true) addDisplayScript();
                });
        }

        // ---- The display script

        /**
         * Adds the one regex script that keeps the line right after a thought out of its quote, for display
         * only. One with its id that is already there, turned off or changed, is left as it is.
         */
        async function addDisplayScript() {
            try {
                const ctx = kit.context();
                const settings = ctx[S.context.extensionSettings];
                if (!Array.isArray(settings[N.regexScripts])) settings[N.regexScripts] = [];
                const scripts = settings[N.regexScripts];
                const isThere = scripts.some(function (script) { return !!script && script[N.scriptId] === N.displayScript[N.scriptId]; });
                if (isThere && !scriptUnsaved) return;
                if (!isThere) scripts.push(Object.assign({}, N.displayScript, { trimStrings: [], placement: N.displayScript.placement.slice() }));
                scriptUnsaved = true;
                await saveSettings(ctx);
            } catch (e) {
                kit.postError('Mind read display script not added: ' + (e && e.name));
            }
        }

        /** SillyTavern's own settings save. It doesn't say when it failed, only sends its event when it worked. */
        async function saveSettings(ctx) {
            const events = ctx[S.context.eventSource];
            const name = ctx[S.context.eventTypes][N.settingsSaved];
            const onSaved = function () { scriptUnsaved = false; };
            const script = await kit.scriptModule();
            events.on(name, onSaved);
            try {
                await script[N.saveSettings]();
            } finally {
                events.removeListener(name, onSaved);
            }
        }

        return {
            actions: {
                setMindRead: setMindRead,
                /** Posts `mindRead` for the open chat now, unless it is still loading. */
                requestMindRead: report,
            },
            onReady: onReady,
        };
    });
})();
