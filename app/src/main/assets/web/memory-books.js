// TravelingTavern bridge part for the Memory Books extension. Injected by the app just before
// bridge.js, which calls the factory below once with its kit (post, postError, context, openChat,
// memoryBooksOn, memoryBooksVersion, translate, readLorebook, popupModule, appInForeground) and adds
// the returned actions to window.__ttBridge. Memory Books' names come only from
// window.__ttSelectors.memoryBooks (st-selectors.js).
//
// Memory preview: while Memory Books is installed and on, posts `memoryPreview` when its preview
// pop-up opens (with the chat open then: Memory Books shows a memory's preview only while the chat
// it was made for is open) and `memoryPreviewClosed` when it closes; `answerMemoryPreview` fills the pop-up's
// fields and presses its button, so Memory Books still does the saving, numbering and hiding.
//
// Summary preview: the same for its consolidation preview, posted as `summaryPreview` with one card
// per summary and answered with `answerSummaryPreview`. Memory Books may ask the model again after
// an answer and open the next round's pop-up, whichever chat is open by then.
//
// Copies of a preview: Memory Books can open the same review twice for one job. The second pop-up is
// taken away as it opens, without an answer, so there is only ever one to answer.
//
// Pop-up waiting: `popupWaiting` says when a SillyTavern pop-up waits for an answer that isn't one of these reviews. The app may
// be asking the question itself (memory-questions.js).
//
// Making a summary: `requestSummarySources` answers `summarySources` with what each kind of summary
// can be made from, without opening anything. `makeSummary` (always a user's tap) opens Memory Books'
// own pop-ups unseen, fills them, reads them back and presses Run once, only when everything is what
// the user saw; else it closes them and says why (`summaryStarted`). A pop-up it gave up on that still
// opens within a minute is closed too, unless it may be one the user opened. `summaryFailed` follows
// when Memory Books then shows an error and has no Jobs drawer to show it in.
//
// Memory jobs: Memory Books' Jobs drawer lists the open chat's jobs. Each change other than the
// elapsed time is posted as `memoryJobs` with that chat; `cancelMemoryJob` and `retryMemoryJob`
// press the drawer's own buttons.
//
// Memory Book: posts `memoryBooksState` (on or off) when SillyTavern is ready and `memoryBookChanged`
// after a lorebook save; `requestMemoryBook` answers with the open chat's book, its boundary and
// Memory Books' entries in it, `requestMemories` with one book's entries. `makeMemory` runs
// Memory Books' own command for the next memory or for chosen messages (always a user's tap), and
// `memoryCommandOver` follows once Memory Books is done with it.
//
// Chat display: `requestChatDisplay` / `setChatDisplay` read and save Memory Books' line where
// memories end, its jump button and its Clip button, saved with SillyTavern's settings save.
//
// Settings and profiles: `requestMemoryBooksSettings` answers `memoryBooksSettings` with the
// settings the app's Memory Books screen shows, the profiles (never an endpoint or API key) and the
// default; `setMemoryBooksSetting` and the profile actions (save, create, make default, delete)
// change Memory Books' own settings object by its own rules and save it with SillyTavern's settings
// save, as its panel does, then answer the same way.
//
// Summary prompts: `requestMemoryPrompts` answers `memoryPrompts` with Memory Books' summary prompts
// (name, text, the profiles using each), read fresh from its prompt file. `saveMemoryPrompt`,
// `copyMemoryPrompt` and `deleteMemoryPrompt` each read the file fresh, change one prompt and write
// it back whole; a file they can't read or don't recognise is never written. Every answer also carries
// the whole file as read, for the app's copy on the phone; `restoreMemoryPrompts` writes such a copy
// back the same way. Memory Books keeps its own copy until the page reloads, which the app does after
// a write.
//
// Side prompts: `requestSidePrompts` answers `sidePrompts` with Memory Books' side prompts (name,
// texts, on or off, when each runs) and whether its file has sets. `saveSidePrompt` changes one
// prompt's name and texts, `setSidePromptEnabled` turns one on or off (with Memory Books' own command
// when nothing is waiting for a reload, which needs no reload) and `restoreSidePrompts` writes the
// app's copy back, all on the file read fresh, as for the summary prompts. Memory Assistance is
// never written.
//
// Busy check: `busy()` (Memory Books making a memory, or a summary being started) and `onChange(fn)` (its next jobs change or
// lorebook save) let bridge.js hold a page reload until the memory is done.
//
// Choosing messages: `startPicking` takes taps on the chat's messages (posting `messagePicked`
// instead of SillyTavern's or the app's own tap), `showPicked` marks the range with `tt-` classes,
// and `stopPicking` removes every mark. Nothing in SillyTavern changes.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const MB = S.memoryBooks;
        const P = MB.preview;
        const Q = S.popups;
        let observer = null;
        /** SillyTavern's pop-up module; null when it couldn't be loaded (copies of a preview then stay). */
        let popupApi = null;
        /** What each preview pop-up held when it opened (see `openingText`). */
        const openedAs = new WeakMap();
        let lastId = 0;
        /**
         * The preview the app was told about: `{ id, dialog, chat }`, with `locked` and `fields` (as
         * last read or written) for a memory, or `tier`, `saved`, `leftOver` and `cards` (as last read
         * or written) for summaries; null when there is none.
         */
        let shown = null;
        /**
         * Set when the answer to a summary review makes Memory Books write another round: that review's
         * `{ chat, tier }` and whether the next round must count `saved` summaries; null otherwise.
         */
        let nextRound = null;

        function onReady(ctx) {
            reportState(ctx);
            startJobs(ctx);
            if (observer) return;
            const popups = kit.popupModule().catch(function (e) {
                kit.postError('Pop-up module failed: ' + e);
                return null;
            });
            Promise.all([kit.memoryBooksOn(), checkedVersion(MB.previewVersions), popups]).then(function (results) {
                if (!results[0] || !results[1] || observer || !document.body || typeof MutationObserver !== 'function') return;
                popupApi = results[2];
                // Pop-ups are appended to the body itself; a closing one fires `close` (see show()).
                observer = new MutationObserver(check);
                observer.observe(document.body, { childList: true });
                check();
            }, function (e) {
                kit.postError('Memory Books check failed: ' + e);
            });
        }

        /**
         * True when the installed Memory Books is one of [versions] (a version, or a major.minor for its
         * patches). Any other version keeps its own UI: the app never drives what it doesn't know.
         */
        async function checkedVersion(versions) {
            const version = await kit.memoryBooksVersion();
            return versions.some(function (prefix) { return version === prefix || version.indexOf(prefix + '.') === 0; });
        }

        function isLive(dialog) {
            return !!dialog.open && dialog.isConnected && !dialog.hasAttribute(Q.closing);
        }

        /**
         * Takes away each newly opened preview that is a copy: another live pop-up of the same kind
         * opened with the same text, in the same chat. Memory Books opens one pop-up per redraw of
         * its Jobs drawer while a job waits for review, so two quick redraws open two for one job;
         * both would act on it. The first one stays, whatever was edited in it since.
         */
        function removeCopies() {
            const live = Array.from(document.querySelectorAll(P.popup)).filter(isLive);
            live.forEach(function (dialog) {
                if (openedAs.has(dialog)) return;
                const text = openingText(dialog);
                openedAs.set(dialog, text);
                const isCopy = text !== null && live.some(function (other) {
                    return other !== dialog && isLive(other) && openedAs.get(other) === text;
                });
                if (isCopy && popupApi) removeUnanswered(dialog);
            });
        }

        /**
         * Everything a preview pop-up shows, with the open chat, as one string: titles, texts,
         * keywords and what they were made from. Null for another pop-up, or when a part is missing,
         * the sources included: that one is never taken for a copy.
         */
        function openingText(dialog) {
            if (dialog.querySelector(P.summaries.list)) {
                const found = readSummaries(dialog);
                const cards = found ? cardInfos(found) : [];
                if (!cards.length || !cards.every(function (card) { return card.sources.length > 0; })) return null;
                return JSON.stringify(['summaries', currentChatId(), found.tier, found.saved, found.leftOver, cards]);
            }
            const fields = controls(dialog);
            const scene = Array.from(dialog.querySelectorAll(P.sceneLines)).map(textOf);
            return fields && scene.length ? JSON.stringify(['memory', currentChatId(), memoryFields(fields), scene]) : null;
        }

        /**
         * Removes [dialog] without giving Memory Books an answer: an answer, even Cancel, would end
         * or change the job whose first review is still open. SillyTavern moves its toasts into the
         * newest pop-up, so they are moved out first.
         */
        function removeUnanswered(dialog) {
            try {
                dialog.setAttribute(Q.closing, '');
                popupApi[Q.fixToasts]();
                const open = popupApi[Q.popup][Q.util][Q.list];
                const index = open.findIndex(function (popup) { return popup[Q.dialog] === dialog; });
                if (index >= 0) open.splice(index, 1);
                dialog.close();
                dialog.remove();
            } catch (e) {
                dialog.removeAttribute(Q.closing);
                kit.postError('Removing a copied review failed: ' + e);
            }
        }

        /**
         * Reads the page's pop-ups again: copies and a late pop-up of the app's own go, a preview
         * opening or closing and a waiting pop-up are reported.
         */
        function check() {
            removeCopies();
            closeLate();
            reportPreview();
            reportWaiting();
        }

        /** A memory's or summary's review. */
        function isPreview(dialog) {
            return !!dialog.querySelector(P.summaries.list) || !!dialog.querySelector(P.content);
        }

        let lastWaiting = false;

        function liveDialogs() {
            return Array.from(document.querySelectorAll(Q.open)).filter(isLive);
        }

        /**
         * Posts `popupWaiting` when a pop-up that has to be answered in the page opens or the last one
         * closes. A preview the app shows, or will show after the open one, isn't one of them, nor a
         * pop-up the app is closing itself. Checks again when one closes: it may stay in the page.
         */
        function reportWaiting() {
            if (starting) return;
            const dialogs = liveDialogs().filter(function (dialog) {
                if (dialog.querySelector(Q.loader) || dialog.classList.contains(U.driven)) return false;
                return !(isPreview(dialog) && shown);
            });
            // Adding the same listener again does nothing.
            dialogs.forEach(function (dialog) { dialog.addEventListener('close', check); });
            const waiting = dialogs.length > 0;
            if (waiting === lastWaiting) return;
            lastWaiting = waiting;
            kit.post('popupWaiting', { waiting: waiting });
        }

        /** Reports the shown preview closing, then a newly open one. One at a time: the next waits for this one to close. */
        function reportPreview() {
            if (shown && !(shown.dialog.open && shown.dialog.isConnected)) closeShown();
            if (shown) return;
            // Fields, buttons or the chat missing: that one isn't posted, and Memory Books' own pop-up stays in the chat.
            Array.from(document.querySelectorAll(P.popup)).some(function (dialog) {
                if (!dialog.open) return false;
                if (dialog.querySelector(P.summaries.list)) return showSummaries(dialog);
                return !!dialog.querySelector(P.content) && showMemory(dialog);
            });
        }

        /** Posts a memory's preview; false when it can't be read. */
        function showMemory(dialog) {
            const fields = controls(dialog);
            const chat = fields ? kit.openChat() : null;
            if (!chat) return false;
            const read = memoryFields(fields);
            shown = { id: ++lastId, dialog: dialog, chat: chat, locked: isLocked(fields.title), fields: read };
            dialog.addEventListener('close', check);
            const preview = {
                id: shown.id,
                title: read.title,
                content: read.content,
                keywords: read.keywords,
                titleLocked: shown.locked,
                scene: sceneInfo(dialog, shown.locked),
                chat: chat,
            };
            if (shown.locked) preview.trackerName = trackerName(fields.title.value);
            kit.post('memoryPreview', preview);
            return true;
        }

        /** Posts a round of summaries; false when it can't be read. */
        function showSummaries(dialog) {
            const found = readSummaries(dialog);
            const chat = found ? summariesChat(found) : null;
            if (!chat) return false;
            nextRound = null;
            const cards = cardInfos(found);
            shown = { id: ++lastId, dialog: dialog, chat: chat, tier: found.tier, saved: found.saved, leftOver: found.leftOver, cards: cards };
            dialog.addEventListener('close', check);
            watchAnswer(shown);
            const level = J.summaryTitles.indexOf(found.tier) + 1;
            kit.post('summaryPreview', {
                id: shown.id,
                tier: found.tier,
                level: level > 0 ? level : undefined,
                choices: found.choices,
                saved: found.saved,
                leftOver: found.leftOver,
                cards: cards,
                chat: chat,
            });
            reportJobs();
            return true;
        }

        function closeShown() {
            const closed = shown;
            shown = null;
            closed.dialog.removeEventListener('close', check);
            kit.post('memoryPreviewClosed', { id: closed.id });
            if (closed.tier) reportJobs();
        }

        /** The preview's three fields and the two buttons the app presses, or null when any is missing. */
        function controls(dialog) {
            const found = {
                title: dialog.querySelector(P.title),
                content: dialog.querySelector(P.content),
                keywords: dialog.querySelector(P.keywords),
                save: dialog.querySelector(P.save),
                cancel: dialog.querySelector(P.cancel),
            };
            return Object.keys(found).every(function (key) { return !!found[key]; }) ? found : null;
        }

        /** What a memory's fields hold: title, text and keywords. */
        function memoryFields(fields) {
            return { title: fields.title.value, content: fields.content.value, keywords: splitKeywords(fields.keywords.value) };
        }

        /** The pop-up still holds what the app last read from it or wrote to it: a save replaces no edit made there. */
        function untouched(now, lastRead) {
            return JSON.stringify(now) === JSON.stringify(lastRead);
        }

        function isLocked(title) {
            return title.readOnly === true || title.disabled === true;
        }

        /** Memory Books' own split: commas, trimmed, empty ones dropped. */
        function splitKeywords(text) {
            return String(text || '').split(',').map(function (k) { return k.trim(); }).filter(function (k) { return k.length > 0; });
        }

        /** A tracker's name from its locked title: Memory Books' side prompt suffix dropped. */
        function trackerName(title) {
            const text = String(title || '');
            const suffix = MB.entry.trackerSuffix;
            return text.endsWith(suffix) ? text.slice(0, -suffix.length).trim() : text;
        }

        /**
         * The scene box's message range and profile; a part that doesn't read as expected is left out. Memory Books'
         * template shows a 0 in the range as "?". A side prompt (tracker) preview, [locked], shows a fixed
         * placeholder as its profile, so none is given for it.
         */
        function sceneInfo(dialog, locked) {
            const lines = dialog.querySelectorAll(P.sceneLines);
            const info = {};
            const range = lines[0] ? /(\d+|\?)\s*-\s*(\d+|\?)\s*\((\d+|\?)/.exec(lines[0].textContent || '') : null;
            if (range) {
                info.start = sceneNumber(range[1]);
                info.end = sceneNumber(range[2]);
                info.count = sceneNumber(range[3]);
            }
            const profile = lines[1] ? /:\s*(.+)$/.exec((lines[1].textContent || '').trim()) : null;
            if (!locked && profile && profile[1].trim()) info.profile = profile[1].trim();
            return info;
        }

        function sceneNumber(text) {
            return text === '?' ? 0 : Number(text);
        }

        function setValue(field, value) {
            field.value = value;
            field.dispatchEvent(new Event('input', { bubbles: true }));
        }

        /**
         * Answers preview [id] the way the user's tap in the pop-up would: `save` writes [title] (unless
         * locked), [content] and [keywords] (joined with ", ") into its fields and presses Edit & Save;
         * `discard` presses Cancel. Answers `memoryPreviewResult`
         * tagged [requestId]: ok, `gone` when that preview isn't open any more, or `mismatch` when a
         * save finds its fields edited in the pop-up since the app read them; nothing is written then.
         * A save is `loading` while the chat is being read: Memory Books hides the memory's messages and
         * saves the chat after it.
         */
        function answerMemoryPreview(requestId, id, action, title, content, keywords) {
            const current = shown && shown.id === id && !shown.tier && shown.dialog.open ? shown : null;
            const fields = current && controls(current.dialog);
            if (!fields) {
                kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: 'gone' });
                return;
            }
            if (action === 'save' && kit.chatIncomplete()) {
                kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: 'loading' });
                return;
            }
            try {
                if (action === 'save') {
                    if (!untouched(memoryFields(fields), current.fields)) {
                        kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: 'mismatch' });
                        return;
                    }
                    if (!current.locked) setValue(fields.title, String(title));
                    setValue(fields.content, String(content));
                    setValue(fields.keywords, (Array.isArray(keywords) ? keywords : []).map(String).join(', '));
                    current.fields = memoryFields(fields);
                    kit.noteChatWrite();
                    reviewSavedAt = Date.now();
                    fields.save.click();
                } else if (action === 'discard') {
                    fields.cancel.click();
                } else {
                    throw new Error('Unknown action ' + action);
                }
                kit.post('memoryPreviewResult', { requestId: requestId, ok: true });
            } catch (e) {
                kit.postError('answerMemoryPreview failed: ' + e, 'answerMemoryPreview');
                kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: 'failed' });
            }
        }

        // ---- Summary preview

        const SV = P.summaries;

        /**
         * The consolidation pop-up as `{ tier, choices, saved, leftOver, cards }` ([cards]: each card's
         * index, heading and controls), or null when any part isn't as expected.
         */
        function readSummaries(dialog) {
            const buttons = [P.save, SV.retry, P.cancel].every(function (selector) { return !!dialog.querySelector(selector); });
            const cards = Array.from(dialog.querySelectorAll(SV.card)).map(readCard);
            if (!buttons || !cards.length || !cards.every(function (card) { return !!card; })) return null;
            const list = dialog.querySelector(SV.list);
            const saved = countIn(list.previousElementSibling);
            const leftOver = countIn(list.nextElementSibling);
            const unclear = !!dialog.querySelector(SV.unclear);
            const choices = cards.every(function (card) { return !!card.accept && !!card.reject; });
            const noChoices = cards.every(function (card) { return !card.accept && !card.reject; });
            const tier = cards[0].heading.replace(/\s*\d+$/, '');
            // The radios and the warning must agree: which one is there decides what Save can do.
            if (!tier || saved === null || leftOver === null || !(unclear ? noChoices : choices)) return null;
            return { tier: tier, choices: choices, saved: saved, leftOver: leftOver, cards: cards };
        }

        /** One card's index, heading and controls (the radios null when it has none), or null when a field is missing. */
        function readCard(card) {
            const index = card.getAttribute(SV.indexData);
            const found = {
                index: /^\d+$/.test(index || '') ? Number(index) : NaN,
                heading: textOf(card.querySelector(SV.heading)),
                title: card.querySelector(SV.title),
                content: card.querySelector(SV.content),
                keywords: card.querySelector(SV.keywords),
                accept: card.querySelector(SV.accept),
                reject: card.querySelector(SV.reject),
                sources: Array.from(card.querySelectorAll(SV.source)),
            };
            const complete = !isNaN(found.index) && found.heading && found.title && found.content && found.keywords;
            return complete ? found : null;
        }

        function cardInfos(found) {
            return found.cards.map(function (card) { return cardInfo(card, found.choices); });
        }

        function cardInfo(card, choices) {
            return {
                index: card.index,
                heading: card.heading,
                title: card.title.value,
                content: card.content.value,
                keywords: splitKeywords(card.keywords.value),
                keep: !choices || card.accept.checked === true,
                sources: card.sources.map(function (source) {
                    return { title: textOf(source.querySelector(SV.sourceTitle)) };
                }),
            };
        }

        /** The number a count block next to the list ends in; 0 when there is no such block, null when it doesn't read as one. */
        function countIn(block) {
            if (!block || !block.matches(SV.count) || block.matches(SV.unclear)) return 0;
            const number = /(\d+)$/.exec(textOf(block));
            return number ? Number(number[1]) : null;
        }

        /**
         * The chat the round [found] is for. With its Jobs drawer, Memory Books shows a first round only
         * while its chat is open, but a later one whichever chat is open: that one keeps the round
         * before's chat, unless the open chat is making such a summary itself. A round of another tier,
         * or one that counts nothing saved after a round that saved some, is a new consolidation (the
         * expected round never came).
         */
        function summariesChat(found) {
            const makingHere = currentJobs.some(function (job) { return job.title === found.tier && (job.state === 'making' || job.state === 'review'); });
            const follows = !!nextRound && nextRound.tier === found.tier && (found.saved > 0 || !nextRound.saved);
            return follows && !makingHere ? nextRound.chat : kit.openChat();
        }

        /** Remembers [review]'s chat when a tap, the app's or in the pop-up itself, makes Memory Books write another round. */
        function watchAnswer(review) {
            review.dialog.querySelector(SV.retry).addEventListener('click', function () {
                nextRound = { chat: review.chat, tier: review.tier, saved: review.saved > 0 };
            });
            review.dialog.querySelector(P.save).addEventListener('click', function () {
                const cards = Array.from(review.dialog.querySelectorAll(SV.card));
                const again = cards.filter(function (card) {
                    const reject = card.querySelector(SV.reject);
                    return !!reject && reject.checked === true;
                }).length;
                const saved = review.saved > 0 || again < cards.length;
                nextRound = again > 0 || review.leftOver > 0 ? { chat: review.chat, tier: review.tier, saved: saved } : null;
            });
        }

        /**
         * Answers summary preview [id] as the user's taps in the pop-up would. `save` copies [cards]
         * (`{ index, title, content, keywords, keep }`) into its fields and radios and presses Save;
         * `retry` presses Regenerate Batch and `discard` Cancel. Answers `memoryPreviewResult` tagged
         * [requestId]: ok, `gone` when that preview isn't open any more, or `mismatch` when the
         * pop-up's cards aren't the ones in [cards], or were edited in the pop-up since the app read
         * them (`save` and `retry` would lose those edits); nothing is written or pressed then.
         */
        function answerSummaryPreview(requestId, id, action, cards) {
            const current = shown && shown.id === id && shown.tier && shown.dialog.open ? shown : null;
            const refuse = function (error) { kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: error }); };
            if (!current) return refuse('gone');
            if (action === 'save' && kit.chatIncomplete()) return refuse('loading');
            try {
                const found = readSummaries(current.dialog);
                if (!found) return refuse('mismatch');
                if (action === 'save') {
                    if (!sameCards(found, current.cards.length, cards) || !untouched(cardInfos(found), current.cards)) return refuse('mismatch');
                    if (!cards.every(function (card) { return String(card.title).trim() && String(card.content).trim(); })) {
                        // Memory Books would drop the whole review.
                        throw new Error('A title or summary is empty');
                    }
                    cards.forEach(function (card, i) { fillCard(found.cards[i], card, found.choices); });
                    current.cards = cardInfos(found);
                    kit.noteChatWrite();
                    reviewSavedAt = Date.now();
                    current.dialog.querySelector(P.save).click();
                } else if (action === 'retry') {
                    if (!untouched(texts(cardInfos(found)), texts(current.cards))) return refuse('mismatch');
                    current.dialog.querySelector(SV.retry).click();
                } else if (action === 'discard') {
                    current.dialog.querySelector(P.cancel).click();
                } else {
                    throw new Error('Unknown action ' + action);
                }
                kit.post('memoryPreviewResult', { requestId: requestId, ok: true });
            } catch (e) {
                kit.postError('answerSummaryPreview failed: ' + e, 'answerSummaryPreview');
                refuse('failed');
            }
        }

        /** [cards] are [found]'s by count and index, as many as were posted, and ask for no choice the pop-up doesn't offer. */
        function sameCards(found, posted, cards) {
            return Array.isArray(cards) && cards.length === posted && found.cards.length === posted &&
                cards.every(function (card, i) { return card.index === found.cards[i].index && (found.choices || card.keep === true); });
        }

        /** The cards' titles, texts and keywords: Keep or Write again is a choice, not an edit a retry would lose. */
        function texts(cards) {
            return cards.map(function (card) { return [card.title, card.content, card.keywords]; });
        }

        function fillCard(fields, card, choices) {
            setValue(fields.title, String(card.title));
            setValue(fields.content, String(card.content));
            setValue(fields.keywords, (Array.isArray(card.keywords) ? card.keywords : []).map(String).join(', '));
            if (!choices) return;
            const radio = card.keep === true ? fields.accept : fields.reject;
            radio.checked = true;
            radio.dispatchEvent(new Event('change', { bubbles: true }));
        }

        // ---- Memory jobs

        const J = MB.jobs;
        let jobsRows = null;
        let jobsObserver = null;
        let drawerFinder = null;
        let jobsHooked = false;
        let jobLabels = null;
        let lastJobs = null;
        /** The open chat's jobs as last read from the drawer. */
        let currentJobs = [];
        /** Callbacks waiting for Memory Books' next jobs or lorebook change (a page reload waits on them). */
        let busyWaiters = [];

        function wakeBusyWaiters() {
            const waiting = busyWaiters;
            busyWaiters = [];
            waiting.forEach(function (fn) {
                try {
                    fn();
                } catch (e) {
                    kit.postError('Busy check failed: ' + e);
                }
            });
        }

        /**
         * True while Memory Books is making a memory: a job of the open chat making, waiting or in
         * review, or its own `isMemoryProcessing()` (its direct path, without jobs).
         */
        async function memoryBusy() {
            const active = currentJobs.some(function (job) { return ACTIVE_JOB_STATES.indexOf(job.state) >= 0; });
            return active || await isProcessing();
        }

        /** When the user last saved a review, in ms since 1970. */
        let reviewSavedAt = -Infinity;
        /** How long a saved review counts as being written while Memory Books still says it is busy. */
        const REVIEW_SAVE_LIMIT = 60000;

        /**
         * Memory Books is making or saving a memory, at whose end it hides messages and saves the chat:
         * no re-read may empty it then. Not while one only waits for the user's review, nor for those
         * queued behind it.
         */
        async function writesChat() {
            const hasJob = function (state) { return currentJobs.some(function (job) { return job.state === state; }); };
            if (hasJob('making')) return true;
            const isReview = (shown && shown.dialog.open) || hasJob('review');
            if (isReview && Date.now() - reviewSavedAt >= REVIEW_SAVE_LIMIT) return false;
            return hasJob('waiting') || isProcessing();
        }

        /** Follows the Jobs drawer while Memory Books is on and a checked version; again after each chat change. */
        function startJobs(ctx) {
            Promise.all([kit.memoryBooksOn(), checkedVersion(J.versions)]).then(async function (results) {
                if (!results[0] || !results[1] || typeof MutationObserver !== 'function') return;
                if (!jobLabels) jobLabels = await loadJobLabels();
                const events = ctx ? ctx[S.context.eventSource] : null;
                if (!jobsHooked && events && typeof events.on === 'function') {
                    jobsHooked = true;
                    loadedChatId = currentChatId();
                    // Memory Books redraws its drawer on the same event; read it once that has run.
                    events.on(ctx[S.context.eventTypes][S.events.chatChanged], function () {
                        const chatId = currentChatId();
                        setTimeout(function () {
                            loadedChatId = chatId;
                            attachJobs();
                        }, 0);
                    });
                }
                attachJobs();
            }).catch(function (e) {
                kit.postError('Memory jobs check failed: ' + e);
            });
        }

        /** Memory Books' own labels in the page's language, through SillyTavern's `translate`. */
        async function loadJobLabels() {
            const t = function (pair) { return kit.translate(pair[0], pair[1]); };
            const L = J.labels;
            const found = await Promise.all([t(L.queued), t(L.canceled), t(L.memory), t(L.range), t(L.blocked)]);
            return { queued: found[0], canceled: found[1], memory: found[2], range: rangePattern(found[3]), blocked: found[4] };
        }

        /** The range line as a pattern: the template with its `{{start}}` and `{{end}}` as numbers. */
        function rangePattern(template) {
            const escaped = template.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
            return new RegExp('^' + escaped.replace('\\{\\{start\\}\\}', '(\\d+)').replace('\\{\\{end\\}\\}', '(\\d+)') + '$');
        }

        /**
         * Watches the drawer's rows. Memory Books makes the drawer during its own start, after
         * SillyTavern reports ready, so while it is missing the page is watched until it appears.
         */
        function attachJobs() {
            const rows = document.querySelector(J.rows);
            if (rows !== jobsRows) {
                if (jobsObserver) jobsObserver.disconnect();
                jobsObserver = null;
                jobsRows = rows;
                if (rows) {
                    jobsObserver = new MutationObserver(reportJobs);
                    jobsObserver.observe(rows, { childList: true, subtree: true });
                }
            }
            watchForDrawer(!rows);
            reportJobs();
        }

        /** While [missing], waits for the drawer to appear anywhere in the page; stops once it has. */
        function watchForDrawer(missing) {
            if (!missing) {
                if (drawerFinder) drawerFinder.disconnect();
                drawerFinder = null;
                return;
            }
            if (drawerFinder || !document.body) return;
            drawerFinder = new MutationObserver(function () {
                if (document.querySelector(J.rows)) attachJobs();
            });
            drawerFinder.observe(document.body, { childList: true, subtree: true });
        }

        /** Posts `memoryJobs` when the list changed in anything but the elapsed times. */
        function reportJobs() {
            if (jobsRows && !jobsRows.isConnected) {
                attachJobs();
                return;
            }
            const chat = kit.openChat();
            const jobs = jobsRows && chat ? readJobs(jobsRows).map(function (job) { return inReview(job, chat); }) : [];
            settleScene(jobs).catch(function (e) { kit.postError('Scene clear failed: ' + e, 'clearScene'); });
            const shownChat = jobs.length ? chat : null;
            const key = JSON.stringify({
                chat: shownChat,
                jobs: jobs.map(function (job) { return Object.assign({}, job, { elapsed: undefined }); }),
            });
            if (key === lastJobs) return;
            lastJobs = key;
            currentJobs = jobs;
            kit.post('memoryJobs', { chat: shownChat, jobs: jobs });
            wakeBusyWaiters();
        }

        /**
         * [job] of the open [chat], as in review while its summary review is open: from the second round
         * on Memory Books keeps calling it "Generating", and canceling it then would leave a pop-up
         * whose Save saves nothing.
         */
        function inReview(job, chat) {
            const own = shown && shown.tier && shown.tier === job.title && job.state === 'making' &&
                shown.chat.characterId === chat.characterId && shown.chat.chatFile === chat.chatFile;
            return own ? Object.assign({}, job, { state: 'review' }) : job;
        }

        function readJobs(rows) {
            const jobs = [];
            rows.querySelectorAll(J.row).forEach(function (row) {
                const job = readJob(row);
                if (job) jobs.push(job);
            });
            return jobs;
        }

        /**
         * One row as `{ id, state, kind, title, start?, end?, elapsed?, error?, changed? }`, or null for a
         * completed or canceled job (also one stopped with Cancel, which Memory Books shows as failed),
         * or a row without a job id. State: making, waiting, review, failed.
         * `changed`: a summary Memory Books won't save, because its memories changed meanwhile.
         */
        function readJob(row) {
            const state = jobState(row);
            const holder = row.matches(J.jobId) ? row : row.querySelector(J.jobId);
            if (!state || !holder) return null;
            const title = textOf(row.querySelector(J.title));
            const job = { id: holder.getAttribute(J.jobIdAttr), state: state, kind: title === jobLabels.memory ? 'memory' : 'other', title: title };
            const tier = J.summaryTitles.indexOf(title) + 1;
            if (job.kind === 'other' && tier > 0) job.tier = tier;
            row.querySelectorAll(J.meta).forEach(function (meta) {
                const line = textOf(meta);
                const range = jobLabels.range.exec(line);
                const elapsed = J.elapsed.exec(line);
                if (range) {
                    job.start = Number(range[1]);
                    job.end = Number(range[2]);
                } else if (elapsed) {
                    job.elapsed = Number(elapsed[1] || 0) * 60 + Number(elapsed[2]);
                }
            });
            const error = textOf(row.querySelector(J.error));
            if (error) job.error = error;
            if (job.kind === 'other' && textOf(row.querySelector(J.status)) === jobLabels.blocked) job.changed = true;
            return job;
        }

        function jobState(row) {
            const status = textOf(row.querySelector(J.status));
            if (row.classList.contains(J.toneRunning)) return status === jobLabels.queued ? 'waiting' : 'making';
            if (row.classList.contains(J.toneAwaiting)) return 'review';
            if (row.classList.contains(J.toneFailed)) {
                const canceled = status === jobLabels.canceled || textOf(row.querySelector(J.error)).indexOf(J.cancelReason) >= 0;
                return canceled ? null : 'failed';
            }
            return null;
        }

        function textOf(element) {
            return element ? String(element.textContent || '').trim() : '';
        }

        /**
         * Presses the drawer's first button among [actions] for job [jobId], as a tap there would.
         * Answers `memoryJobResult` tagged [requestId]: ok, or `gone` when that job has no such button
         * any more (it finished, or its chat isn't open).
         */
        function pressJobButton(name, requestId, jobId, actions) {
            const rows = document.querySelector(J.rows);
            let button = null;
            actions.some(function (action) {
                const buttons = rows ? rows.querySelectorAll('[' + J.actionAttr + '="' + action + '"]') : [];
                for (let i = 0; i < buttons.length && !button; i++) {
                    if (buttons[i].getAttribute(J.jobIdAttr) === String(jobId)) button = buttons[i];
                }
                return !!button;
            });
            if (!button) {
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'gone' });
                return;
            }
            try {
                button.click();
                kit.post('memoryJobResult', { requestId: requestId, ok: true });
            } catch (e) {
                kit.postError(name + ' failed: ' + e, name);
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'failed' });
            }
        }

        /** Memory Books' Cancel for job [jobId]: it stops the job and saves nothing. */
        function cancelMemoryJob(requestId, jobId) {
            pressJobButton('cancelMemoryJob', requestId, jobId, [J.cancel]);
        }

        /** Memory Books' Retry for failed job [jobId]: Retry All for a memory job, Retry for other kinds. */
        function retryMemoryJob(requestId, jobId) {
            // The job reads the chat's messages, and may be done and saved before they are back.
            if (kit.chatIncomplete()) {
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'loading' });
                return;
            }
            pressJobButton('retryMemoryJob', requestId, jobId, [J.retryAll, J.retry]);
        }

        // ---- Memory Book

        const E = MB.entry;
        const W = S.worldInfo;
        let bookHooked = false;

        /** Tells the app whether Memory Books is on, and from then on which books change. */
        function reportState(ctx) {
            kit.memoryBooksOn().then(function (on) {
                kit.post('memoryBooksState', { on: on === true });
                if (on === true) hookBookChanges(ctx);
            }, function () {
                kit.post('memoryBooksState', { on: false });
            });
        }

        /** Posts `memoryBookChanged` for each lorebook saved, once a second's worth of saves has settled. */
        function hookBookChanges(ctx) {
            const events = ctx ? ctx[S.context.eventSource] : null;
            if (bookHooked || !events || typeof events.on !== 'function') return;
            bookHooked = true;
            const changed = new Set();
            let timer = null;
            events.on(ctx[S.context.eventTypes][MB.bookChanged], function (name) {
                if (typeof name === 'string' && name) changed.add(name);
                clearTimeout(timer);
                // Memory Books moves the chat's boundary just after its save; wait for that too.
                timer = setTimeout(function () {
                    changed.forEach(function (book) { kit.post('memoryBookChanged', { name: book }); });
                    changed.clear();
                    wakeBusyWaiters();
                }, 1000);
            });
        }

        /** Runs [read] and posts its result as `memoryBook` tagged [requestId]; `failed` when it throws. */
        function answerBook(requestId, name, read) {
            read().then(function (result) {
                kit.post('memoryBook', Object.assign({ requestId: requestId }, result));
            }, function (e) {
                kit.postError(name + ' failed: ' + e, name);
                kit.post('memoryBook', { requestId: requestId, ok: false, error: 'failed' });
            });
        }

        /**
         * The Memory Book of character [characterId]'s chat [chatFile], which must be the open chat
         * (`notOpen` otherwise): its name (null when none), the chat's own lorebook (in Manual mode it can
         * be another one), the mode, the boundary, the chat's length,
         * whether Memory Books is making a memory, its previews and overlap settings, the name
         * of the profile the chat's memories use, whether the app can start a summary in this version,
         * and the book's Memory Books entries.
         */
        function requestMemoryBook(requestId, characterId, chatFile) {
            answerBook(requestId, 'requestMemoryBook', async function () {
                const chat = kit.openChat();
                if (!chat || chat.characterId !== characterId || chat.chatFile !== chatFile) return { ok: false, error: 'notOpen' };
                const ctx = kit.context();
                const own = (ctx[S.context.extensionSettings] || {})[MB.settingsKey] || {};
                const settings = own[MB.moduleSettings] || {};
                const metadata = ctx[S.context.chatMetadata] || {};
                const mine = metadata[MB.chatMetadataKey] || {};
                const manual = settings[MB.manualMode] === true;
                const chatLorebook = metadata[W.chatMetadataKey] || null;
                const name = manual ? manualBook(own, mine, characterId) : chatLorebook;
                const data = typeof name === 'string' && name ? await kit.readLorebook(name) : null;
                const profile = chatProfile(own, mine);
                return {
                    ok: true,
                    book: data ? name : null,
                    chatLorebook: typeof chatLorebook === 'string' ? chatLorebook : null,
                    manual: manual,
                    boundary: Number.isInteger(mine[MB.boundary]) ? mine[MB.boundary] : null,
                    messageCount: await kit.messageCount(),
                    processing: await isProcessing(),
                    previews: settings[MB.previews] === true,
                    overlapAllowed: settings[MB.allowOverlap] === true,
                    profile: profile && typeof profile.name === 'string' ? profile.name : null,
                    summaries: await checkedVersion(U.versions),
                    entries: data ? memoryEntries(data) : [],
                };
            });
        }

        /**
         * The profile the open chat's memories use, as Memory Books resolves it: the chat's own pick
         * ([mine]'s profile key) when that profile still exists, else the default, else the first.
         */
        function chatProfile(own, mine) {
            const profiles = Array.isArray(own[MB.profiles]) ? own[MB.profiles] : [];
            const key = mine[MB.chatProfileKey];
            const picked = typeof key === 'string' && key.trim()
                ? profiles.find(function (p) { return p && p[MB.profileKey] === key; })
                : null;
            if (picked) return picked;
            const index = own[MB.defaultProfile];
            return Number.isInteger(index) && index >= 0 && index < profiles.length ? profiles[index] : profiles[0];
        }

        /** Lorebook [name]'s Memory Books entries (`notFound` when it is gone). */
        function requestMemories(requestId, name) {
            answerBook(requestId, 'requestMemories', async function () {
                const data = await kit.readLorebook(name);
                return data ? { ok: true, book: name, entries: memoryEntries(data) } : { ok: false, error: 'notFound' };
            });
        }

        /** Manual mode's book: the character's lock wins over the chat's own pick. */
        function manualBook(own, mine, characterId) {
            const lock = (own[MB.locks] || {})[characterId];
            const locked = lock && typeof lock[MB.lockLorebook] === 'string' ? lock[MB.lockLorebook] : '';
            return locked || (typeof mine[MB.manualLorebook] === 'string' ? mine[MB.manualLorebook] : null);
        }

        /** Memory Books' own `isMemoryProcessing()`, from its running bundle; false when that can't be read. */
        async function isProcessing() {
            const script = document.querySelector(MB.bundleScript);
            if (!script || !script.src) return false;
            try {
                const module = await import(script.src);
                return typeof module[MB.processing] === 'function' && module[MB.processing]() === true;
            } catch (e) {
                return false;
            }
        }

        /**
         * Memory Books' entries in lorebook [data]: `{ uid, title, keys, content, disabled, kind,
         * start?, end?, chatId?, tier? }`, kind memory, summary, tracker or clip. Other entries are left out.
         */
        function memoryEntries(data) {
            const F = W.entry;
            return Object.values(data[W.entries] || {}).map(function (entry) {
                const title = String(entry[F.title] || '');
                const kind = entryKind(entry, title);
                if (!kind) return null;
                const item = {
                    uid: Number(entry[F.uid]),
                    title: title,
                    keys: Array.isArray(entry[F.keys]) ? entry[F.keys].map(String) : [],
                    content: String(entry[F.content] || ''),
                    disabled: entry[F.disabled] === true,
                    kind: kind,
                };
                if (Number.isInteger(entry[E.start])) item.start = entry[E.start];
                if (Number.isInteger(entry[E.end])) item.end = entry[E.end];
                if (typeof entry[E.chatId] === 'string' && entry[E.chatId]) item.chatId = entry[E.chatId];
                if (Number.isInteger(entry[E.tier])) item.tier = entry[E.tier];
                return item;
            }).filter(function (item) { return item !== null && Number.isInteger(item.uid); });
        }

        function entryKind(entry, title) {
            if (entry[E.summary] === true) return 'summary';
            if (entry[E.memory] === true) return 'memory';
            if (title.endsWith(E.trackerSuffix)) return 'tracker';
            if (title.endsWith(E.clipSuffix)) return 'clip';
            return null;
        }

        /**
         * Memory Books' `/scenememory start-end` when [start] and [end] are both message ids, else
         * `/nextmemory`. Answers `memoryJobResult` tagged [requestId] once the command has started:
         * Memory Books may still show its own pop-up in the page (no book, a long scene) before its
         * job starts. `loading` while the chat is being read again; `failed` when the command isn't there
         * or throws at once. After an ok, `memoryCommandOver` follows (see [commandOver]).
         */
        function makeMemory(requestId, start, end) {
            // Memory Books saves the range in the chat; the app gives up before a slow chat is there again. After a reload none may be open.
            if (kit.chatIncomplete() || !kit.openChat()) {
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'loading' });
                return;
            }
            const asking = { start: start, end: end };
            try {
                kit.noteChatWrite();
                const parser = kit.context()[S.context.slashCommandParser];
                const scene = Number.isInteger(start) && Number.isInteger(end);
                const name = scene ? MB.commands.scene : MB.commands.next;
                const command = parser && parser.commands ? parser.commands[name] : null;
                if (!command || typeof command.callback !== 'function') throw new Error('No /' + name + ' command');
                const before = scene ? sceneRange() : null;
                const chatId = scene ? currentChatId() : null;
                askedFor = asking;
                Promise.resolve(command.callback({}, scene ? start + '-' + end : '')).then(function () {
                    if (scene) return sceneMade(start, end, before, chatId);
                }).catch(function (e) {
                    kit.postError('makeMemory failed: ' + e, 'makeMemory');
                }).then(function () {
                    if (askedFor === asking) askedFor = null;
                    return commandOver(requestId);
                });
                kit.post('memoryJobResult', { requestId: requestId, ok: true });
            } catch (e) {
                if (askedFor === asking) askedFor = null;
                kit.postError('makeMemory failed: ' + e, 'makeMemory');
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'failed' });
            }
        }

        /** The memory the user asked for in the app, while Memory Books' command for it runs: `{ start, end }`, both unset for the next one; else null. */
        let askedFor = null;

        /** How long [commandOver] waits for a queued memory's row: the drawer is redrawn at least once a second. */
        const ROW_LIMIT = 5000;

        /**
         * Posts `memoryCommandOver` tagged [requestId]: Memory Books is done with the command. With its Jobs
         * drawer that is once the queued memory's row shows there; without it, once the memory is saved,
         * failed or refused.
         */
        async function commandOver(requestId) {
            const shown = currentJobs.some(function (job) { return ACTIVE_JOB_STATES.indexOf(job.state) >= 0; });
            if (!shown && await isProcessing()) {
                await new Promise(function (resolve) {
                    busyWaiters.push(resolve);
                    setTimeout(resolve, ROW_LIMIT);
                });
            }
            kit.post('memoryCommandOver', { requestId: requestId });
        }

        /** The open chat's scene range as Memory Books keeps it: `{ start, end }`, null parts when unset. */
        function sceneRange() {
            const ctx = kit.context();
            const meta = ctx && ctx[S.context.chatMetadata] ? ctx[S.context.chatMetadata][MB.chatMetadataKey] : null;
            const value = function (v) { return Number.isInteger(v) ? v : null; };
            return { start: value(meta && meta[MB.scene.start]), end: value(meta && meta[MB.scene.end]) };
        }

        function currentChatId() {
            const ctx = kit.context();
            return ctx && typeof ctx[S.context.getCurrentChatId] === 'function' ? ctx[S.context.getCurrentChatId]() : null;
        }

        /** The scene ranges Choose messages set, by chat, each kept until its chat's jobs end or the page reloads: `{ start, end, chatId }`. */
        const pendingScenes = new Map();

        /** The chat SillyTavern last finished opening; its id is current before its messages and markers are there. */
        let loadedChatId = null;

        /** Job states (as `readJob` names them) of a memory that isn't over yet. */
        const ACTIVE_JOB_STATES = ['making', 'waiting', 'review'];

        /**
         * After a memory made with `/scenememory start-end` (Choose messages). Memory Books keeps the
         * range, and its automatic memories refuse to run while it overlaps. With nothing queued or
         * running the memory is over (made directly, or refused), so it is cleared now; else it is
         * cleared once its chat is open and the Jobs drawer shows no making, waiting or review job (a job
         * keeps its own copy of the range). Never a range that was already set before the command
         * ([before]).
         */
        async function sceneMade(start, end, before, chatId) {
            if (before && before.start === start && before.end === end) return;
            const scene = { start: start, end: end, chatId: chatId };
            const busy = await isProcessing();
            const away = currentChatId() !== chatId || (loadedChatId !== null && loadedChatId !== chatId);
            if (busy || away || !clearOwnScene(scene)) pendingScenes.set(chatId, scene);
        }

        /**
         * On each drawer change and chat change, from the jobs watcher: clears the open chat's pending
         * range once none of its jobs is making, waiting or in review. Ranges of other chats wait until
         * their chat is open again. Memory Books redraws the drawer a moment after it queues a job, so
         * its own `isMemoryProcessing()` confirms first.
         */
        async function settleScene(jobs) {
            const chatId = currentChatId();
            const scene = pendingScenes.get(chatId);
            if (!scene || loadedChatId !== chatId) return;
            const active = jobs.some(function (job) { return ACTIVE_JOB_STATES.indexOf(job.state) >= 0; });
            if (active || await isProcessing()) return;
            if (currentChatId() !== chatId || pendingScenes.get(chatId) !== scene) return;
            if (clearOwnScene(scene)) pendingScenes.delete(chatId);
        }

        /**
         * Clears [scene] with Memory Books' own marker buttons, as its "Clear scene after memory"
         * would: only in the same chat and while the range is still the one the app set. A message
         * that isn't shown is left. False while the chat's messages are being read, or before Memory
         * Books has marked its buttons (just after a chat opens): try again on the next drawer change.
         */
        function clearOwnScene(scene) {
            if (kit.chatIncomplete()) return false;
            const G = MB.scene;
            const now = sceneRange();
            if (currentChatId() !== scene.chatId || now.start !== scene.start || now.end !== scene.end) return true;
            const startMessage = shownMessage(scene.start);
            const endMessage = shownMessage(scene.end);
            if (!startMessage && !endMessage && !document.querySelector(MB.picking.chat + ' ' + S.chatScreen.message)) return false;
            if (!startMessage || !endMessage) {
                kit.postError('Scene ' + scene.start + '-' + scene.end + ' not cleared: its messages are not shown', 'clearScene');
                return true;
            }
            const startButton = markerButton(startMessage, G.startButton);
            // For a one-message range Memory Books marks only the start button until that is off.
            if (!startButton || (scene.start !== scene.end && !markerButton(endMessage, G.endButton))) return false;
            kit.noteChatWrite();
            startButton.click();
            const endButton = markerButton(endMessage, G.endButton);
            if (endButton) endButton.click();
            return true;
        }

        function shownMessage(id) {
            const C = S.chatScreen;
            return document.querySelector(MB.picking.chat + ' ' + C.message + '[' + C.messageIdAttr + '="' + id + '"]');
        }

        /** Memory Books' marker [button] on [message] while it is on; null otherwise. */
        function markerButton(message, button) {
            const found = message.querySelector(button);
            return found && found.classList.contains(MB.scene.markerOn) ? found : null;
        }

        // ---- Chat display

        function moduleSettings(ctx) {
            const all = ctx && ctx[S.context.extensionSettings] ? ctx[S.context.extensionSettings][MB.settingsKey] : null;
            return all ? all[MB.moduleSettings] : null;
        }

        /** Memory Books' display settings as the app shows them: line, jump button, Clip button. */
        function displayOf(module) {
            const modes = MB.boundaryModes;
            const raw = module[MB.boundaryMode];
            const known = Object.keys(modes).some(function (k) { return modes[k] === raw; });
            const mode = known ? raw : modes.both;
            return {
                line: mode === modes.divider || mode === modes.both,
                jumpButton: mode === modes.button || mode === modes.both,
                clipButton: module[MB.clipButton] !== false,
            };
        }

        function postDisplay(requestId, module) {
            kit.post('chatDisplay', Object.assign({ requestId: requestId, ok: true }, displayOf(module)));
        }

        /** Answers `chatDisplay` tagged [requestId]: Memory Books' display settings, `ok` false without them. */
        function requestChatDisplay(requestId) {
            const module = moduleSettings(kit.context());
            if (module) postDisplay(requestId, module);
            else kit.post('chatDisplay', { requestId: requestId, ok: false });
        }

        /**
         * Saves the display settings the way Memory Books' panel does: [line] and [jumpButton] as its
         * boundary mode, [clipButton] as is, then SillyTavern's settings save. Its line and button
         * redraw at the next chat change; the Clip button turns on at the next reload. Answers like
         * `requestChatDisplay`.
         */
        function setChatDisplay(requestId, line, jumpButton, clipButton) {
            try {
                const ctx = kit.context();
                const module = moduleSettings(ctx);
                if (!module) throw new Error('No Memory Books settings');
                const modes = MB.boundaryModes;
                module[MB.boundaryMode] = line && jumpButton ? modes.both : line ? modes.divider : jumpButton ? modes.button : modes.off;
                module[MB.clipButton] = !!clipButton;
                ctx[S.context.saveSettingsDebounced]();
                postDisplay(requestId, module);
            } catch (e) {
                kit.postError('setChatDisplay failed: ' + e, 'setChatDisplay');
                kit.post('chatDisplay', { requestId: requestId, ok: false });
            }
        }

        // ---- Making a summary

        const U = MB.summary;
        /**
         * How long a pop-up may take to close. Opening gets until the request's deadline: Memory Books
         * may load its prompt files first, once per page load.
         */
        const CLOSE_LIMIT = 2000;
        /** How long an error toast is still taken for the summary started last: a slow local model takes minutes per request. */
        const FAILURE_LIMIT = 30 * 60 * 1000;
        /** True while `makeSummary` is opening and filling Memory Books' pop-ups. */
        let starting = false;
        /** True once the user opened full SillyTavern during a start: a pop-up there may be theirs. */
        let userTookOver = false;
        /** Ends the wait for a pop-up that `makeSummary` is in, if any. */
        let endWait = null;
        /** How long a pop-up `makeSummary` gave up on is still closed when it opens. */
        const LATE_LIMIT = 60 * 1000;
        /**
         * That pop-up: its `mark`, the `opened` ones it isn't, the `timer` that ends the watch, whether
         * it is `closing` and whether an `other` pop-up was seen meanwhile; null when none.
         */
        let late = null;
        let stopFailureWatch = null;

        /** The kind an entry is: 0 a memory, 1 an Arc … 6 an Epic, as Memory Books reads it. */
        function levelOf(entry) {
            if (entry[E.summary] === true) {
                const tier = Math.trunc(Number(entry[E.tier]));
                return tier > 0 ? Math.min(tier, U.tiers) : 1;
            }
            return entry[E.oldArc] === true || String(entry[E.oldType] || '').toLowerCase() === E.oldTypeArc ? 1 : 0;
        }

        /** The number Memory Books sorts by. */
        function titleNumber(title) {
            const found = U.numbered.exec(title) || U.leading.exec(title);
            return found ? parseInt(found[1], 10) : 0;
        }

        /**
         * The entries of lorebook [data] a summary can be made from, in Memory Books' order: `{ uid,
         * title, level, start?, end?, chatId?, madeFrom? }`. A [level] 0 goes into an Arc, 1 into a
         * Chapter, and so on. `madeFrom`: how many entries a summary was made from.
         */
        function summarySources(data) {
            const F = W.entry;
            const sources = Object.values(data[W.entries] || {}).filter(function (entry) {
                return entry && entry[E.memory] === true && !entry[F.disabled] && Number.isInteger(Number(entry[F.uid]));
            }).map(function (entry) {
                const item = { uid: Number(entry[F.uid]), title: String(entry[F.title] || ''), level: levelOf(entry) };
                if (item.level === 0) {
                    if (Number.isInteger(entry[E.start])) item.start = entry[E.start];
                    if (Number.isInteger(entry[E.end])) item.end = entry[E.end];
                    if (typeof entry[E.chatId] === 'string' && entry[E.chatId]) item.chatId = entry[E.chatId];
                } else if (Array.isArray(entry[E.sources]) && entry[E.sources].length) {
                    item.madeFrom = entry[E.sources].length;
                }
                return item;
            });
            return sources.sort(function (a, b) { return titleNumber(a.title) - titleNumber(b.title); });
        }

        /** The minimum of available entries for each kind, Arc first. */
        function summaryMinimums(module) {
            const saved = module[U.minimums] || {};
            return Array.from({ length: U.tiers }, function (_, index) {
                const value = saved[index + 1] === null || saved[index + 1] === undefined ? NaN : Number(saved[index + 1]);
                return Number.isFinite(value) ? Math.max(1, Math.trunc(value)) : U.defaultMinimum;
            });
        }

        function isOpenChat(characterId, chatFile) {
            const chat = kit.openChat();
            return !!chat && chat.characterId === characterId && chat.chatFile === chatFile;
        }

        /** The open chat's Memory Book, by name; null when it has none. */
        function openChatBook(ctx, own, characterId) {
            const metadata = ctx[S.context.chatMetadata] || {};
            const manual = own[MB.moduleSettings][MB.manualMode] === true;
            return (manual ? manualBook(own, metadata[MB.chatMetadataKey] || {}, characterId) : metadata[W.chatMetadataKey]) || null;
        }

        /**
         * Answers `summarySources` for character [characterId]'s chat [chatFile], which must be the open
         * chat (`notOpen` otherwise): its book (null when none), what is available in it, whether the
         * book also holds memories of other chats, the minimums, the review setting and whether
         * Memory Books is busy. Opens and changes nothing. [checked]: a version the app can start one in.
         */
        function requestSummarySources(requestId, characterId, chatFile) {
            readSummarySources(characterId, chatFile).then(function (result) {
                kit.post('summarySources', Object.assign({ requestId: requestId }, result));
            }, function (e) {
                kit.postError('requestSummarySources failed: ' + e, 'requestSummarySources');
                kit.post('summarySources', { requestId: requestId, ok: false, error: 'failed' });
            });
        }

        async function readSummarySources(characterId, chatFile) {
            if (!isOpenChat(characterId, chatFile)) return { ok: false, error: 'notOpen' };
            const ctx = kit.context();
            const own = ownSettings(ctx);
            if (!own) return { ok: false, error: 'failed' };
            const module = own[MB.moduleSettings];
            const name = openChatBook(ctx, own, characterId);
            const checked = await checkedVersion(U.versions);
            const data = typeof name === 'string' ? await kit.readLorebook(name) : null;
            const busy = await memoryBusy();
            return {
                ok: true,
                checked: checked,
                book: data ? name : null,
                manual: module[MB.manualMode] === true,
                sources: data ? summarySources(data) : [],
                otherChats: !!data && Object.values(data[W.entries] || {}).some(function (entry) {
                    return entry[E.memory] === true && !!entry[E.chatId] && entry[E.chatId] !== chatFile;
                }),
                minimums: summaryMinimums(module),
                review: module[G.keys.reviewSummaries] === true,
                busy: busy,
            };
        }

        /** Saves how many available entries Memory Books wants before it makes a summary of kind [tier]. */
        function setSummaryMinimum(requestId, tier, minimum) {
            writeSettings(requestId, 'setSummaryMinimum', function (own, module) {
                const valid = Number.isInteger(tier) && tier >= 1 && tier <= U.tiers && Number.isInteger(minimum) && minimum >= 1;
                if (!valid) return 'invalid';
                if (!isPlainObject(module[U.minimums])) module[U.minimums] = {};
                module[U.minimums][tier] = minimum;
                return null;
            });
        }

        /**
         * Starts one summary in Memory Books, as [request] says: `{ characterId, chatFile, book, tier,
         * entries: [{ uid, title }], originalsOff, review, deadline }` (the deadline in ms since 1970:
         * past it nothing is started any more). Answers `summaryStarted` tagged [requestId]: ok once Run
         * was pressed, with `jobs` (Memory Books has its Jobs drawer, so the rest shows there); else
         * nothing was started, with the reason: `notOpen`, `unchecked`, `waiting` (a pop-up is open),
         * `busy`, `loading` (the chat is being read), `changed` (its dialog doesn't offer what the user saw) or `failed`.
         */
        function makeSummary(requestId, request) {
            if (starting || late) {
                kit.post('summaryStarted', { requestId: requestId, ok: false, error: 'busy' });
                return;
            }
            starting = true;
            userTookOver = false;
            const opened = [];
            startSummary(request, opened).catch(function (e) {
                kit.postError('makeSummary failed: ' + e, 'makeSummary');
                return 'failed';
            }).then(async function (error) {
                const jobs = !!document.querySelector(J.rows);
                if (!error && !jobs) watchFailure(requestId);
                await closeOpened(opened);
                starting = false;
                wakeBusyWaiters();
                kit.post('summaryStarted', error ? { requestId: requestId, ok: false, error: error } : { requestId: requestId, ok: true, jobs: jobs });
                reportWaiting();
            }).catch(function (e) {
                starting = false;
                kit.postError('makeSummary failed: ' + e, 'makeSummary');
            });
        }

        /** Why a summary may not be started right now, or null. */
        function startBlock(request) {
            if (!isOpenChat(request.characterId, request.chatFile)) return 'notOpen';
            if (kit.chatIncomplete()) return 'loading';
            return kit.appInForeground() && !userTookOver && Date.now() < request.deadline ? null : 'failed';
        }

        /** The steps of `makeSummary`: null after Run, else why it wasn't pressed. Its pop-ups go into [opened]. */
        async function startSummary(request, opened) {
            if (!(await checkedVersion(U.versions))) return 'unchecked';
            if (await memoryBusy()) return 'busy';
            const blocked = startBlock(request);
            if (blocked) return blocked;
            if (liveDialogs().length) return 'waiting';
            const menuItem = document.querySelector(U.menuItem);
            if (!menuItem) return 'failed';
            menuItem.click();
            const main = await nextDialog(opened, U.mainMark, request.deadline);
            if (typeof main === 'string') return main;
            const consolidate = consolidateButton(main);
            if (!consolidate) return 'failed';
            consolidate.click();
            const dialog = await nextDialog(opened, U.list, request.deadline);
            if (typeof dialog === 'string') return dialog;
            if (!(await closeOpenedDialog(main)) || !isLive(dialog)) return 'failed';
            fillSummary(dialog, request);
            if (!offers(dialog, request)) return 'changed';
            // The user may have left the app or the chat, and SillyTavern may have asked something, meanwhile.
            const changed = startBlock(request) || (liveDialogs().length === 1 ? null : 'waiting');
            if (changed) return changed;
            dialog.querySelector(U.run).click();
            return null;
        }

        /**
         * Waits until [deadline] for the pop-up with [mark] in it, hides it before it is drawn and adds
         * it to [opened]. `waiting` when another pop-up opens instead (left alone), `failed` when none
         * does; the one asked for may still come then, and is closed.
         */
        async function nextDialog(opened, mark, deadline) {
            const found = await Promise.race([
                whenPage(function () {
                    return liveDialogs().find(function (dialog) { return opened.indexOf(dialog) < 0; });
                }, Math.max(0, deadline - Date.now())),
                new Promise(function (resolve) { endWait = function () { resolve(null); }; }),
            ]);
            endWait = null;
            if (userTookOver) return 'failed';
            if (!found || !found.querySelector(mark)) {
                watchLate(opened, mark);
                return found ? 'waiting' : 'failed';
            }
            found.classList.add(U.driven);
            opened.push(found);
            return found;
        }

        /** From now on closes the pop-up with [mark] once, if it opens within [LATE_LIMIT]; it is never run. */
        function watchLate(opened, mark) {
            late = { mark: mark, opened: opened.slice(), timer: setTimeout(stopLate, LATE_LIMIT), closing: false, other: false };
            closeLate();
        }

        function stopLate() {
            if (late) clearTimeout(late.timer);
            late = null;
        }

        /**
         * Closes the late pop-up unseen if it is open now, and ends the watch once it is gone. The
         * consolidation dialog can also come from a button in Memory Books' suggestion pop-up, so once
         * another pop-up was answered it may be the user's: the watch ends and it is left alone.
         */
        function closeLate() {
            if (!late || late.closing) return;
            const dialogs = liveDialogs().filter(function (dialog) { return late.opened.indexOf(dialog) < 0; });
            const found = dialogs.find(function (dialog) { return !!dialog.querySelector(late.mark); });
            const others = dialogs.some(function (dialog) { return !dialog.querySelector(late.mark); });
            if (late.mark === U.list && late.other && !others) {
                stopLate();
                return;
            }
            late.other = late.other || others;
            if (!found) return;
            late.closing = true;
            found.classList.add(U.driven);
            closeOpened([found]).then(function () {
                stopLate();
                reportWaiting();
            });
        }

        /**
         * The user opened full SillyTavern: every pop-up that opens from now on may be theirs. A start
         * under way stops; only pop-ups it already opened itself, or was closing, are still closed.
         */
        function onFullSillyTavern() {
            if (starting) userTookOver = true;
            if (endWait) endWait();
            if (late && !late.closing) stopLate();
        }

        /** What [test] finds, now or after a pop-up is added to or removed from the page; null after [limit] ms. */
        function whenPage(test, limit) {
            const now = test();
            if (now) return Promise.resolve(now);
            return new Promise(function (resolve) {
                const watcher = new MutationObserver(function () {
                    const found = test();
                    if (found) finish(found);
                });
                const timer = setTimeout(function () { finish(null); }, limit);
                function finish(found) {
                    watcher.disconnect();
                    clearTimeout(timer);
                    resolve(found);
                }
                watcher.observe(document.body, { childList: true });
            });
        }

        /** The main pop-up's button for the consolidation dialog; null when its buttons aren't the ones expected. */
        function consolidateButton(main) {
            const buttons = Array.from(main.querySelectorAll(U.customButtons));
            const plain = buttons.filter(function (button) { return button.getAttribute(U.resultAttr) === U.consolidateResult; });
            const expected = buttons.length === 3 && plain.length === 1 && buttons[1] === plain[0] &&
                textOf(plain[0]).indexOf(U.consolidateIcon) === 0;
            return expected ? plain[0] : null;
        }

        function fillSummary(dialog, request) {
            const tier = dialog.querySelector(U.tier);
            const originals = dialog.querySelector(U.originals);
            if (!tier || !originals) return;
            tier.value = String(request.tier);
            tier.dispatchEvent(new Event('change', { bubbles: true }));
            const wanted = request.entries.map(function (entry) { return String(entry.uid); });
            dialog.querySelectorAll(U.item).forEach(function (item) { item.checked = wanted.indexOf(item.value) >= 0; });
            originals.checked = request.originalsOff;
        }

        /** Whether [dialog] now holds exactly what [request] asks for, titles included, and can be run. */
        function offers(dialog, request) {
            const book = dialog.querySelector(U.book);
            const tier = dialog.querySelector(U.tier);
            const originals = dialog.querySelector(U.originals);
            const run = dialog.querySelector(U.run);
            if (!book || !tier || !originals || !run || run.disabled) return false;
            const own = ownSettings(kit.context());
            const review = !!own && own[MB.moduleSettings][G.keys.reviewSummaries] === true;
            const key = function (uid, title) { return uid + ' ' + (oneLine(title) || U.untitled); };
            const ticked = Array.from(dialog.querySelectorAll(U.item)).filter(function (item) { return item.checked; })
                .map(function (item) { return key(item.value, textOf(item.parentElement)); });
            const wanted = request.entries.map(function (entry) { return key(entry.uid, entry.title); });
            return book.value === request.book && tier.value === String(request.tier) &&
                originals.checked === request.originalsOff && review === request.review &&
                ticked.length > 0 && JSON.stringify(ticked.sort()) === JSON.stringify(wanted.sort());
        }

        function oneLine(text) {
            return String(text).replace(/\s+/g, ' ').trim();
        }

        /** Closes [dialog] with its own Cancel, unless it is closing already; false when it is still there after a moment. */
        async function closeOpenedDialog(dialog) {
            const cancel = isLive(dialog) ? dialog.querySelector(U.cancel) : null;
            if (cancel) cancel.click();
            return !!(await whenPage(function () { return !dialog.isConnected; }, CLOSE_LIMIT));
        }

        /** Closes what is left of the app's own pop-ups, newest first. One that won't close is shown again: never an unseen pop-up over the page. */
        async function closeOpened(opened) {
            for (const dialog of opened.slice().reverse()) {
                if (!(await closeOpenedDialog(dialog))) dialog.classList.remove(U.driven);
            }
        }

        /**
         * After a summary started without the Jobs drawer: posts `summaryFailed` at the first error
         * toast of Memory Books that appears from now on. By its title only: its text is translated.
         * Toasts already there don't count: SillyTavern moves them all whenever a pop-up opens or closes.
         */
        function watchFailure(requestId) {
            if (stopFailureWatch) stopFailureWatch();
            const T = S.toasts;
            const old = new WeakSet(document.querySelectorAll(T.error));
            const watcher = new MutationObserver(function (changes) {
                const failed = changes.some(function (change) {
                    return Array.from(change.addedNodes).some(function (node) {
                        if (typeof node.matches !== 'function') return false;
                        const toasts = Array.from(node.querySelectorAll(T.error)).concat(node.matches(T.error) ? [node] : []);
                        return toasts.some(function (toast) { return !old.has(toast) && textOf(toast.querySelector(T.title)) === U.toastTitle; });
                    });
                });
                if (!failed) return;
                stop();
                kit.post('summaryFailed', { requestId: requestId });
            });
            const timer = setTimeout(stop, FAILURE_LIMIT);
            function stop() {
                watcher.disconnect();
                clearTimeout(timer);
                stopFailureWatch = null;
            }
            stopFailureWatch = stop;
            watcher.observe(document.body, { childList: true, subtree: true });
        }

        // ---- Settings and profiles

        const G = MB.settings;
        const F = MB.profile;
        const PROFILE_FIELDS = ['name', 'api', 'model', 'temperature', 'prompt'];

        function hasOwn(object, name) {
            return Object.prototype.hasOwnProperty.call(object, name);
        }

        function ownSettings(ctx) {
            const all = ctx ? ctx[S.context.extensionSettings] : null;
            const own = all ? all[MB.settingsKey] : null;
            return own && typeof own === 'object' && own[MB.moduleSettings] && typeof own[MB.moduleSettings] === 'object' ? own : null;
        }

        function profileList(own) {
            if (!Array.isArray(own[MB.profiles])) own[MB.profiles] = [];
            return own[MB.profiles];
        }

        function connectionOf(profile) {
            const c = profile[F.connection];
            return c && typeof c === 'object' ? c : {};
        }

        /**
         * The phone settings by the app's names, as stored: the app checks each value's type and
         * limits itself. `hide` without its own value reads the old switches, as Memory Books does.
         */
        function phoneSettings(module) {
            const out = {};
            Object.keys(G.keys).forEach(function (name) {
                if (module[G.keys[name]] !== undefined) out[name] = module[G.keys[name]];
            });
            if (!module[G.keys.hide]) {
                out.hide = module[G.hideLegacyAll] ? G.hideModes.all : module[G.hideLegacyLast] ? G.hideModes.last : G.hideModes.none;
            }
            return out;
        }

        function knownApi(api) {
            return api === F.sameAsSillyTavern || api === F.custom || MB.providers.some(function (p) { return p[0] === api; });
        }

        /**
         * Why the app may not edit [profile]: `ownKey` (its own endpoint and API key), `boundConnection`
         * (a Custom connection bound to a SillyTavern connection profile), `unknown` (no key or name,
         * or a connection the app doesn't know), or null.
         */
        function readOnlyReason(profile) {
            const c = connectionOf(profile);
            if (typeof profile[MB.profileKey] !== 'string' || !profile[MB.profileKey] || typeof profile[F.name] !== 'string') return 'unknown';
            if (c[F.api] === F.ownKey) return 'ownKey';
            if (c[F.api] === F.custom && typeof c[F.boundProfile] === 'string' && c[F.boundProfile].trim()) return 'boundConnection';
            return knownApi(c[F.api]) ? null : 'unknown';
        }

        /** The profiles as the app shows them, with their index: never an endpoint or API key. */
        async function profilesView(own) {
            const builtinName = await kit.translate(F.builtinName[0], F.builtinName[1]);
            const out = [];
            profileList(own).forEach(function (p, index) {
                if (!p || typeof p !== 'object') return;
                const c = connectionOf(p);
                const item = {
                    index: index,
                    key: typeof p[MB.profileKey] === 'string' ? p[MB.profileKey] : '',
                    name: p[F.builtin] === true ? builtinName : String(p[F.name] || ''),
                    api: typeof c[F.api] === 'string' ? c[F.api] : '',
                    builtin: p[F.builtin] === true,
                    legacyPrompt: typeof p[F.legacyPrompt] === 'string' && p[F.legacyPrompt].trim() !== '',
                    readOnly: readOnlyReason(p),
                };
                if (typeof c[F.model] === 'string') item.model = c[F.model];
                if (typeof c[F.temperature] === 'number') item.temperature = c[F.temperature];
                if (typeof p[F.prompt] === 'string') item.prompt = p[F.prompt];
                out.push(item);
            });
            return out;
        }

        /** Everything the Memory Books screens show, plus [extra]; `notFound` without Memory Books' settings. */
        async function settingsState(extra) {
            const own = ownSettings(kit.context());
            if (!own) return { ok: false, error: 'notFound' };
            return Object.assign({
                ok: true,
                checked: await checkedVersion(G.versions),
                settings: phoneSettings(own[MB.moduleSettings]),
                profiles: await profilesView(own),
                defaultProfile: Number.isInteger(own[MB.defaultProfile]) ? own[MB.defaultProfile] : 0,
                providers: MB.providers.map(function (p) { return { api: p[0], name: p[1] }; }),
            }, extra || {});
        }

        /** Runs [read] and posts its result as `memoryBooksSettings` tagged [requestId]; `failed` when it throws. */
        function answerSettings(requestId, name, read) {
            Promise.resolve().then(read).then(function (result) {
                kit.post('memoryBooksSettings', Object.assign({ requestId: requestId }, result));
            }, function (e) {
                kit.postError(name + ' failed: ' + e, name);
                kit.post('memoryBooksSettings', { requestId: requestId, ok: false, error: 'failed' });
            });
        }

        /** Answers `memoryBooksSettings`: the phone settings, the profiles, the default and the provider list. */
        function requestMemoryBooksSettings(requestId) {
            answerSettings(requestId, 'requestMemoryBooksSettings', function () { return settingsState(); });
        }

        /**
         * Changes Memory Books' settings with [change] (on its settings object, the one its panel
         * changes), then SillyTavern's settings save, as its panel saves. [change] answers an error
         * name, or an object added to the answer. Refused (`unchecked`) on a version the app wasn't
         * checked with. Answers `memoryBooksSettings` with everything read again.
         */
        function writeSettings(requestId, name, change) {
            answerSettings(requestId, name, async function () {
                const ctx = kit.context();
                if (!ownSettings(ctx)) return { ok: false, error: 'notFound' };
                if (!(await checkedVersion(G.versions))) return { ok: false, error: 'unchecked' };
                const own = ownSettings(ctx);
                const result = own ? change(own, own[MB.moduleSettings]) : 'notFound';
                if (typeof result === 'string') return { ok: false, error: result };
                ctx[S.context.saveSettingsDebounced]();
                return settingsState(result);
            });
        }

        function validSetting(name, value) {
            if (G.switches.indexOf(name) >= 0) return typeof value === 'boolean';
            if (hasOwn(G.numbers, name)) return Number.isInteger(value) && value >= G.numbers[name][0] && value <= G.numbers[name][1];
            if (name === 'autoCount') return Object.values(G.autoCounts).indexOf(value) >= 0;
            if (name === 'hide') return Object.values(G.hideModes).indexOf(value) >= 0;
            return false;
        }

        /** Saves phone setting [name] (the app's name) as [value]; `invalid` for an unknown name or a value out of its limits. */
        function setMemoryBooksSetting(requestId, name, value) {
            writeSettings(requestId, 'setMemoryBooksSetting', function (own, module) {
                if (!hasOwn(G.keys, name) || !validSetting(name, value)) return 'invalid';
                module[G.keys[name]] = value;
                if (name === 'hide') {
                    delete module[G.hideLegacyAll];
                    delete module[G.hideLegacyLast];
                }
                return null;
            });
        }

        /** Profile [index] while it still has key [key] (the app's copy may be stale), else null. */
        function profileAt(own, index, key) {
            const p = Number.isInteger(index) ? profileList(own)[index] : null;
            return p && typeof p === 'object' && typeof key === 'string' && key !== '' && p[MB.profileKey] === key ? p : null;
        }

        /** The fields the app may change on [profile]: none when read-only, only the prompt on the built-in one. */
        function editableFields(profile) {
            if (readOnlyReason(profile)) return [];
            const fields = profile[F.builtin] === true ? ['prompt'] : PROFILE_FIELDS.slice();
            const legacy = typeof profile[F.legacyPrompt] === 'string' && profile[F.legacyPrompt].trim() !== '';
            return legacy ? fields.filter(function (f) { return f !== 'prompt'; }) : fields;
        }

        function validField(name, value) {
            switch (name) {
                case 'name': return typeof value === 'string' && value.trim() !== '';
                case 'api': return typeof value === 'string' && value !== F.ownKey && knownApi(value);
                case 'model': return typeof value === 'string';
                case 'temperature': return typeof value === 'number' && value >= F.temperatureRange[0] && value <= F.temperatureRange[1];
                case 'prompt': return typeof value === 'string';
                default: return false;
            }
        }

        /**
         * Puts the shown [fields] (any of name, api, model, temperature, prompt) into [profile];
         * every other field stays exactly as it was. `readOnly` when one isn't in [allowed],
         * `invalid` when one can't be saved; nothing changes then.
         */
        function applyFields(profile, fields, allowed) {
            const f = fields && typeof fields === 'object' ? fields : {};
            const given = PROFILE_FIELDS.filter(function (name) { return f[name] !== undefined; });
            if (Object.keys(f).some(function (name) { return PROFILE_FIELDS.indexOf(name) < 0; })) return 'invalid';
            if (given.some(function (name) { return allowed.indexOf(name) < 0; })) return 'readOnly';
            if (!given.every(function (name) { return validField(name, f[name]); })) return 'invalid';
            if (!profile[F.connection] || typeof profile[F.connection] !== 'object') profile[F.connection] = {};
            const c = profile[F.connection];
            if (f.name !== undefined) profile[F.name] = f.name.trim();
            if (f.api !== undefined) {
                c[F.api] = f.api;
                if (f.api !== F.custom) delete c[F.boundProfile];
            }
            if (f.model !== undefined) {
                const model = f.model.replace(F.modelForbidden, '').trim();
                if (model) c[F.model] = model;
                else delete c[F.model];
            }
            if (f.temperature !== undefined) c[F.temperature] = f.temperature;
            if (f.prompt !== undefined) profile[F.prompt] = f.prompt;
            return null;
        }

        /** A key like the ones Memory Books makes, not used by any profile in [list]. */
        function newProfileKey(list) {
            let key;
            do {
                key = F.keyPrefix + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 10);
            } while (list.some(function (p) { return p && p[MB.profileKey] === key; }));
            return key;
        }

        /** [name] as Memory Books makes a new profile's name: forbidden characters dropped, " (1)" … when taken. */
        function safeProfileName(name, list) {
            const taken = list.map(function (p) { return p ? p[F.name] : null; });
            const base = String(name || '').replace(F.nameForbidden, '').trim() || 'New Profile';
            let final = base;
            for (let n = 1; taken.indexOf(final) >= 0; n++) final = base + ' (' + n + ')';
            return final;
        }

        /**
         * Saves the shown [fields] of profile [index] (key [key]): every field the app doesn't show
         * stays. [makeDefault] also makes it the default. `gone` when the profile moved or went.
         */
        function saveMemoryBooksProfile(requestId, index, key, fields, makeDefault) {
            writeSettings(requestId, 'saveMemoryBooksProfile', function (own) {
                const profile = profileAt(own, index, key);
                if (!profile) return 'gone';
                const error = applyFields(profile, fields, editableFields(profile));
                if (error) return error;
                if (makeDefault === true) own[MB.defaultProfile] = index;
                return null;
            });
        }

        /**
         * A new profile copied from profile [index] (key [key]) with every field, a new key and
         * without the built-in mark, then the shown [fields] (only the name when the source is
         * read-only). Its name is made unique as Memory Books makes one. Answers with `created`, its index.
         */
        function createMemoryBooksProfile(requestId, index, key, fields, makeDefault) {
            writeSettings(requestId, 'createMemoryBooksProfile', function (own) {
                const source = profileAt(own, index, key);
                if (!source) return 'gone';
                const list = profileList(own);
                const copy = JSON.parse(JSON.stringify(source));
                delete copy[F.builtin];
                copy[MB.profileKey] = newProfileKey(list);
                const allowed = readOnlyReason(source) ? ['name'] : editableFields(copy);
                const error = applyFields(copy, fields, allowed);
                if (error) return error;
                copy[F.name] = safeProfileName(copy[F.name], list);
                list.push(copy);
                if (makeDefault === true) own[MB.defaultProfile] = list.length - 1;
                return { created: list.length - 1 };
            });
        }

        /** Makes profile [index] (key [key]) the default, as Memory Books' Set as Default does. */
        function setDefaultMemoryBooksProfile(requestId, index, key) {
            writeSettings(requestId, 'setDefaultMemoryBooksProfile', function (own) {
                if (!profileAt(own, index, key)) return 'gone';
                own[MB.defaultProfile] = index;
                return null;
            });
        }

        /**
         * Deletes profile [index] (key [key]) by Memory Books' rules: never the last profile or the
         * built-in one (`notAllowed`); the default moves to the first profile when it was this one,
         * and down one when it came after it. A chat that picked it falls back to the default.
         */
        function deleteMemoryBooksProfile(requestId, index, key) {
            writeSettings(requestId, 'deleteMemoryBooksProfile', function (own) {
                const profile = profileAt(own, index, key);
                if (!profile) return 'gone';
                const list = profileList(own);
                if (list.length <= 1 || profile[F.builtin] === true) return 'notAllowed';
                list.splice(index, 1);
                if (own[MB.defaultProfile] === index) own[MB.defaultProfile] = 0;
                else if (own[MB.defaultProfile] > index) own[MB.defaultProfile] -= 1;
                return null;
            });
        }

        // ---- Prompt files (summary prompts, side prompts)

        function isPlainObject(value) {
            return !!value && typeof value === 'object' && !Array.isArray(value);
        }

        /** [value] trimmed when it is a string with more than spaces, else null. */
        function filled(value) {
            return typeof value === 'string' && value.trim() !== '' ? value.trim() : null;
        }

        /**
         * One of Memory Books' prompt files. [spec]: `path` (read), `fileName` and `uploadPath`
         * (write), `valid(doc)` (Memory Books' shape), `versions` (the Memory Books versions the app
         * may write it on), `type` (the message every answer is posted as) and `view(doc)` (async:
         * the answer's fields for a file). Writes run one at a time, each on its own fresh read.
         */
        function promptFile(spec) {
            let writes = Promise.resolve();
            // True once this page has uploaded the file: Memory Books' cached copy is then older than
            // the file until the page reloads (a reload starts this script again).
            let uploadedThisLoad = false;

            /** The file read fresh from the server, or null when it can't be read or isn't Memory Books' shape. */
            async function read() {
                let response;
                try {
                    response = await fetch(spec.path, { method: 'GET', cache: 'no-store', headers: kit.context()[S.context.getRequestHeaders]() });
                } catch (e) {
                    return null;
                }
                if (!response.ok) return null;
                let doc;
                try {
                    doc = JSON.parse(await response.text());
                } catch (e) {
                    return null;
                }
                return spec.valid(doc) ? doc : null;
            }

            /** Saves [doc] whole as Memory Books does (indented JSON, base64, SillyTavern's file upload); true when the server took it. */
            async function upload(doc) {
                const bytes = new TextEncoder().encode(JSON.stringify(doc, null, 2));
                let binary = '';
                bytes.forEach(function (b) { binary += String.fromCharCode(b); });
                const response = await fetch(spec.uploadPath, {
                    method: 'POST',
                    headers: kit.context()[S.context.getRequestHeaders](),
                    body: JSON.stringify({ name: spec.fileName, data: btoa(binary) }),
                });
                return response.ok;
            }

            /** Runs [work] and posts its result tagged [requestId]; `failed` when it throws. */
            function answer(requestId, name, work) {
                Promise.resolve().then(work).then(function (result) {
                    kit.post(spec.type, Object.assign({ requestId: requestId }, result));
                }, function (e) {
                    kit.postError(name + ' failed: ' + e, name);
                    kit.post(spec.type, { requestId: requestId, ok: false, error: 'failed' });
                });
            }

            /**
             * Answers with the file read fresh (`file`, the app's copy on the phone) and its view;
             * `unreadable` when it can't be read or isn't Memory Books' shape.
             */
            function request(requestId, name) {
                answer(requestId, name, async function () {
                    const doc = await read();
                    if (!doc) return { ok: false, error: 'unreadable' };
                    return Object.assign({ ok: true, checked: await checkedVersion(spec.versions), file: doc }, await spec.view(doc));
                });
            }

            /**
             * Changes the file with [change] (async allowed), on the file read fresh just before, and
             * writes it back whole: everything else stays exactly as read. Nothing is written when
             * the version wasn't checked (`unchecked`), the file can't be read or isn't Memory Books'
             * shape (`unreadable`: a failed read never becomes a fresh file), or [change] refuses.
             * [change] gets the file, the time now and a copy of the file as read, and answers:
             * an error name; an object with `error` (refused, its other fields posted too); `{
             * unchanged: true }` (nothing to write); `{ file }` (it wrote the file another way and
             * read it back); else null or fields added to the answer, and the file is uploaded. A
             * written file answers `written` (Memory Books' copy in this page is now old). Every
             * answer that went through has the file as it is now (`file`) and as read before the
             * change (`before`).
             */
            function write(requestId, name, change) {
                answer(requestId, name, function () {
                    const run = writes.then(async function () {
                        if (!(await checkedVersion(spec.versions))) return { ok: false, error: 'unchecked' };
                        const doc = await read();
                        if (!doc) return { ok: false, error: 'unreadable' };
                        // The file as read, before the change: the app checks it for a reset.
                        const before = JSON.parse(JSON.stringify(doc));
                        const result = await change(doc, new Date().toISOString(), JSON.parse(JSON.stringify(doc)));
                        if (typeof result === 'string') return { ok: false, error: result };
                        if (result && result.error) return Object.assign({ ok: false }, result);
                        let file = doc;
                        let written = false;
                        if (result && result.file) {
                            file = result.file;
                        } else if (!(result && result.unchanged)) {
                            // Marked before the upload: a failed answer may still have stored the file.
                            uploadedThisLoad = true;
                            if (!(await upload(doc))) return { ok: false, error: 'failed' };
                            written = true;
                        }
                        const added = result && !result.file && !result.unchanged ? result : {};
                        return Object.assign({ ok: true, checked: true, written: written, file: file, before: before }, await spec.view(file), added);
                    });
                    writes = run.catch(function () {});
                    return run;
                });
            }

            return { read: read, request: request, write: write, uploadedThisLoad: function () { return uploadedThisLoad; } };
        }

        // ---- Summary prompts

        const PR = MB.prompts;

        /**
         * True when [doc] is the shape Memory Books keeps. Anything else Memory Books itself would
         * replace with its built-ins, so the app never writes it back.
         */
        function validPromptFile(doc) {
            if (!isPlainObject(doc) || doc.version !== PR.version || !isPlainObject(doc[PR.overrides])) return false;
            const entries = doc[PR.overrides];
            return Object.keys(entries).every(function (key) {
                const item = entries[key];
                return isPlainObject(item) && typeof item[PR.text] === 'string' && item[PR.text].trim() !== ''
                    && (item[PR.name] === undefined || typeof item[PR.name] === 'string');
            });
        }

        /** Profile names per prompt key: a profile uses its `preset`, unless an old custom prompt of its own wins. */
        async function promptUsers() {
            const own = ownSettings(kit.context());
            const users = {};
            if (!own) return users;
            const builtinName = await kit.translate(F.builtinName[0], F.builtinName[1]);
            profileList(own).forEach(function (p) {
                if (!p || typeof p !== 'object') return;
                const legacy = typeof p[F.legacyPrompt] === 'string' && p[F.legacyPrompt].trim() !== '';
                const key = p[F.prompt];
                if (legacy || typeof key !== 'string' || key === '') return;
                (users[key] = users[key] || []).push(p[F.builtin] === true ? builtinName : String(p[F.name] || ''));
            });
            return users;
        }

        /**
         * The prompts as Memory Books lists them: the file's entries, newest first, each with its
         * `text`, then every built-in without an entry (no `text`: the page can't read it). Each
         * says whether it is a `builtin` and which profiles use it (`usedBy`).
         */
        async function promptsView(doc) {
            const users = await promptUsers();
            const entries = doc[PR.overrides];
            const out = Object.keys(entries).map(function (key) {
                const item = entries[key];
                const named = typeof item[PR.name] === 'string' && item[PR.name].trim() !== '';
                return { key: key, item: item, named: named, created: Date.parse(item[PR.created]) || 0 };
            }).sort(function (a, b) {
                return b.created - a.created;
            });
            const view = [];
            for (const p of out) {
                const builtin = hasOwn(PR.builtins, p.key);
                const name = p.named ? p.item[PR.name] : builtin ? await kit.translate(PR.builtins[p.key][0], PR.builtins[p.key][1]) : p.key;
                view.push({ key: p.key, name: name, text: p.item[PR.text], builtin: builtin, usedBy: users[p.key] || [] });
            }
            for (const key of Object.keys(PR.builtins)) {
                if (hasOwn(entries, key)) continue;
                const name = await kit.translate(PR.builtins[key][0], PR.builtins[key][1]);
                view.push({ key: key, name: name, builtin: true, usedBy: users[key] || [] });
            }
            return view;
        }

        /** Memory Books' summary prompt file; every answer is `memoryPrompts`. */
        const summaryFile = promptFile({
            path: MB.promptsFile,
            fileName: PR.fileName,
            uploadPath: PR.uploadPath,
            versions: PR.versions,
            valid: validPromptFile,
            type: 'memoryPrompts',
            view: async function (doc) { return { prompts: await promptsView(doc) }; },
        });

        /**
         * Answers `memoryPrompts` tagged [requestId]: every prompt with its text and users, read
         * fresh, and the whole file as read (`file`, the app's copy on the phone); `unreadable` when
         * the file can't be read or isn't Memory Books' shape.
         */
        function requestMemoryPrompts(requestId) {
            summaryFile.request(requestId, 'requestMemoryPrompts');
        }

        /** A summary prompt write: [change] gets the file's entries and the time now (see `promptFile`). */
        function writePrompts(requestId, name, change) {
            summaryFile.write(requestId, name, function (doc, now) { return change(doc[PR.overrides], now); });
        }

        /** A key for [name] as Memory Books makes one, not used by an entry or a built-in. */
        function newPromptKey(name, entries) {
            const base = name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').substring(0, PR.slugMax) || 'prompt';
            let key = base;
            for (let n = 2; hasOwn(entries, key) || hasOwn(PR.builtins, key); n++) key = base + '-' + n;
            return key;
        }

        /**
         * Saves prompt [key]'s [name] and [text] (both trimmed, neither empty: `invalid`); `gone` when
         * it has no entry. With [loadedText] (the text the editor opened with, and [loadedName] its
         * name), `changed` when the file's entry no longer has them: saved elsewhere since.
         */
        function saveMemoryPrompt(requestId, key, name, text, loadedText, loadedName) {
            writePrompts(requestId, 'saveMemoryPrompt', function (entries, now) {
                const newName = filled(name);
                const newText = filled(text);
                if (!newName || !newText) return 'invalid';
                if (typeof key !== 'string' || !hasOwn(entries, key)) return 'gone';
                const entry = entries[key];
                if (typeof loadedText === 'string' && (entry[PR.text] !== loadedText
                    || (filled(entry[PR.name]) && typeof loadedName === 'string' && entry[PR.name] !== loadedName))) {
                    return 'changed';
                }
                entries[key][PR.text] = newText;
                entries[key][PR.name] = newName;
                entries[key][PR.updated] = now;
                return null;
            });
        }

        /**
         * A new prompt with the text of prompt [key] (or [text], when filled), named [name] (Memory
         * Books' copy name when [name] is empty), under a new key; answers with `created`, its key.
         */
        function copyMemoryPrompt(requestId, key, name, text) {
            writePrompts(requestId, 'copyMemoryPrompt', function (entries, now) {
                if (typeof key !== 'string' || !hasOwn(entries, key)) return 'gone';
                const source = entries[key];
                const sourceName = typeof source[PR.name] === 'string' && source[PR.name].trim() ? source[PR.name] : key;
                const newName = filled(name) || sourceName + PR.copySuffix;
                const newKey = newPromptKey(newName, entries);
                const copy = {};
                copy[PR.name] = newName;
                copy[PR.text] = filled(text) || source[PR.text];
                copy[PR.created] = now;
                entries[newKey] = copy;
                return { created: newKey };
            });
        }

        /** Removes prompt [key]'s entry (a built-in then has its original text again); `gone` when it has none. */
        function deleteMemoryPrompt(requestId, key) {
            writePrompts(requestId, 'deleteMemoryPrompt', function (entries) {
                if (typeof key !== 'string' || !hasOwn(entries, key)) return 'gone';
                delete entries[key];
                return null;
            });
        }

        /**
         * Replaces every prompt in the file with those of [file] (the app's copy, a whole prompt
         * file), on the file read fresh, through the same checks and upload as every write;
         * `invalid` when [file] isn't Memory Books' shape.
         */
        function restoreMemoryPrompts(requestId, file) {
            writePrompts(requestId, 'restoreMemoryPrompts', function (entries) {
                if (!validPromptFile(file)) return 'invalid';
                const saved = file[PR.overrides];
                Object.keys(entries).forEach(function (key) { delete entries[key]; });
                Object.keys(saved).forEach(function (key) { entries[key] = saved[key]; });
                return null;
            });
        }

        // ---- Side prompts

        const SP = MB.sidePrompts;
        const MACRO = new RegExp(SP.macro, 'g');

        function nonEmptyString(value) {
            return typeof value === 'string' && value.trim() !== '';
        }

        /**
         * True when [doc] passes Memory Books' own check of its side prompts file, and the app's
         * stricter one (`version` exactly 2, objects never arrays, strings where it reads text).
         * Anything else Memory Books itself would replace with its built-ins, so the app never
         * writes it back.
         */
        function validSideFile(doc) {
            if (!isPlainObject(doc) || doc.version !== SP.version || !isPlainObject(doc[SP.prompts])) return false;
            const prompts = doc[SP.prompts];
            if (!Object.keys(prompts).every(function (key) { return validSidePrompt(key, prompts[key]); })) return false;
            const sets = doc[SP.sets];
            if (sets === undefined) return true;
            return isPlainObject(sets) && Object.keys(sets).every(function (key) { return validSet(key, sets[key]); });
        }

        function validSidePrompt(key, p) {
            if (!isPlainObject(p) || p[SP.key] !== key || !nonEmptyString(p[SP.name])) return false;
            if (typeof p[SP.enabled] !== 'boolean' || typeof p[SP.text] !== 'string') return false;
            if (p[SP.format] !== undefined && typeof p[SP.format] !== 'string') return false;
            if (p[SP.special] != null && typeof p[SP.special] !== 'string') return false;
            if ([SP.created, SP.updated].some(function (f) { return p[f] !== undefined && typeof p[f] !== 'string'; })) return false;
            if (!isPlainObject(p[SP.settings]) || !isPlainObject(p[SP.triggers])) return false;
            const t = p[SP.triggers];
            if (t[SP.interval] != null && !(isPlainObject(t[SP.interval]) && Number(t[SP.interval][SP.visibleMessages]) >= 1)) return false;
            if (t[SP.afterMemory] != null && !(isPlainObject(t[SP.afterMemory]) && typeof t[SP.afterMemory][SP.enabled] === 'boolean')) return false;
            return t[SP.commands] == null || (Array.isArray(t[SP.commands]) && t[SP.commands].every(nonEmptyString));
        }

        function validSet(key, set) {
            if (!isPlainObject(set) || set[SP.key] !== key || !nonEmptyString(set[SP.name]) || !Array.isArray(set[SP.setItems])) return false;
            return set[SP.setItems].every(function (item) {
                if (!isPlainObject(item) || !nonEmptyString(item[SP.itemId]) || !nonEmptyString(item[SP.itemPrompt])) return false;
                if (item[SP.itemLabel] != null && typeof item[SP.itemLabel] !== 'string') return false;
                const macros = item[SP.itemMacros];
                if (macros == null) return true;
                return isPlainObject(macros) && Object.keys(macros).every(function (token) {
                    return token.startsWith('{{') && token.endsWith('}}') && typeof macros[token] === 'string';
                });
            });
        }

        /** Memory Assistance: Memory Books keeps it off and sets it up itself; the app never writes it. */
        function isSpecial(p) {
            return p[SP.key] === SP.specialKey || p[SP.special] != null;
        }

        function lorebookOf(p) {
            const lorebook = p[SP.settings][SP.lorebook];
            return isPlainObject(lorebook) ? lorebook : {};
        }

        function formatOf(p) {
            return typeof p[SP.format] === 'string' ? p[SP.format] : '';
        }

        /**
         * The custom macros (each `{{…}}` SillyTavern doesn't replace) left in [texts], found as
         * Memory Books finds them; null when SillyTavern's macro replacement isn't there.
         */
        function customMacros(texts) {
            const ctx = kit.context();
            const substitute = ctx && ctx[S.context.substituteParamsExtended];
            if (typeof substitute !== 'function') return null;
            const found = [];
            texts.forEach(function (text) {
                (String(substitute(String(text || ''), {})).match(MACRO) || []).forEach(function (token) {
                    if (found.indexOf(token) < 0) found.push(token);
                });
            });
            return found;
        }

        /** What Memory Books checks for custom macros: the Prompt, the Response format and the lorebook title override. */
        function macroTexts(p, text, format) {
            return [text, format, lorebookOf(p)[SP.titleOverride]];
        }

        /** The triggers that make [p] run by itself, as its file has them (before the custom macro rule). */
        function automaticTriggers(p) {
            const t = p[SP.triggers];
            const after = t[SP.afterMemory];
            const every = t[SP.interval];
            return {
                afterMemory: isPlainObject(after) && after[SP.enabled] === true,
                interval: isPlainObject(every) && Number(every[SP.visibleMessages]) >= 1 ? Math.floor(Number(every[SP.visibleMessages])) : null,
            };
        }

        /**
         * One side prompt for the app. `runs`: when Memory Books runs it: `afterMemory` and
         * `interval` (every N messages) only when no custom macro stops them, `manual` when it can
         * be run by hand. Memory Assistance is `special` and has no `runs`. `builtin`: one of Memory
         * Books' own side prompts.
         */
        function sidePromptView(p) {
            const view = {
                key: p[SP.key], name: p[SP.name], enabled: p[SP.enabled], prompt: p[SP.text], responseFormat: formatOf(p),
                builtin: SP.builtins.indexOf(p[SP.key]) >= 0,
            };
            if (isSpecial(p)) return Object.assign(view, { special: true });
            const auto = automaticTriggers(p);
            // SillyTavern's macro pass runs only where it decides something (a prompt that could run by
            // itself), since variable macros in it change the chat's variables.
            const macros = auto.afterMemory || auto.interval !== null ? customMacros(macroTexts(p, p[SP.text], formatOf(p))) || [] : [];
            const commands = p[SP.triggers][SP.commands];
            const manual = Array.isArray(commands) && commands.some(function (c) { return String(c).toLowerCase() === SP.manual; });
            const blocked = macros.length > 0;
            view.runs = { afterMemory: auto.afterMemory && !blocked, interval: blocked ? null : auto.interval, manual: manual };
            return view;
        }

        /** The side prompts in the file's order, and whether it has any side prompt set. */
        function sideView(doc) {
            const prompts = doc[SP.prompts];
            const sets = doc[SP.sets];
            return {
                prompts: Object.keys(prompts).map(function (key) { return sidePromptView(prompts[key]); }),
                hasSets: isPlainObject(sets) && Object.keys(sets).length > 0,
            };
        }

        /** Memory Books' side prompt file; every answer is `sidePrompts`. */
        const sideFile = promptFile({
            path: SP.file,
            fileName: SP.fileName,
            uploadPath: SP.uploadPath,
            versions: SP.versions,
            valid: validSideFile,
            type: 'sidePrompts',
            view: async function (doc) { return sideView(doc); },
        });

        /**
         * Answers `sidePrompts` tagged [requestId]: every side prompt (name, texts, on or off, when
         * it runs), whether the file has sets, and the whole file as read (`file`, the app's copy on
         * the phone); `unreadable` when it can't be read or isn't Memory Books' shape.
         */
        function requestSidePrompts(requestId) {
            sideFile.request(requestId, 'requestSidePrompts');
        }

        /**
         * Custom macros in the lorebook entry keywords that neither [text] nor [format] has: Memory
         * Books' editor refuses those. Null when SillyTavern's macro replacement isn't there.
         */
        function strayKeywordMacros(p, text, format) {
            const keywords = String(lorebookOf(p)[SP.keywords] || '').trim();
            const tokens = keywords.match(MACRO) || [];
            const own = (text.match(MACRO) || []).concat(format.match(MACRO) || []);
            const stray = [];
            for (const token of tokens) {
                if (own.indexOf(token) >= 0 || stray.indexOf(token) >= 0) continue;
                const left = customMacros([token]);
                if (left === null) return null;
                if (left.indexOf(token) >= 0) stray.push(token);
            }
            return stray;
        }

        /**
         * Saves side prompt [key]'s [name], [text] (both trimmed, neither empty: `invalid`) and
         * [format] (trimmed, may be empty), and its `updated` time; every other field, prompt and set
         * stays as read. `gone` when it has no entry; `notAllowed` for Memory Assistance. With
         * [loadedText] (and [loadedName], [loadedFormat]: the prompt as the editor opened it),
         * `changed` when the entry no longer has them. Refused as `macro` (with `macros`) when the
         * prompt runs by itself and a custom macro would be left, and as `keywordMacro` when its
         * lorebook entry keywords use a custom macro the new texts no longer have.
         */
        function saveSidePrompt(requestId, key, name, text, format, loadedName, loadedText, loadedFormat) {
            sideFile.write(requestId, 'saveSidePrompt', function (doc, now) {
                const prompts = doc[SP.prompts];
                const newName = filled(name);
                const newText = filled(text);
                if (!newName || !newText || typeof format !== 'string') return 'invalid';
                if (typeof key !== 'string' || !hasOwn(prompts, key)) return 'gone';
                const entry = prompts[key];
                if (isSpecial(entry)) return 'notAllowed';
                if (typeof loadedText === 'string'
                    && (entry[SP.name] !== loadedName || entry[SP.text] !== loadedText || formatOf(entry) !== loadedFormat)) {
                    return 'changed';
                }
                const newFormat = format.trim();
                const macros = customMacros(macroTexts(entry, newText, newFormat));
                const stray = strayKeywordMacros(entry, newText, newFormat);
                if (macros === null || stray === null) return 'failed';
                const auto = automaticTriggers(entry);
                if (macros.length > 0 && (auto.afterMemory || auto.interval !== null)) return { error: 'macro', macros: macros };
                if (stray.length > 0) return { error: 'keywordMacro', macros: stray };
                entry[SP.name] = newName;
                entry[SP.text] = newText;
                entry[SP.format] = newFormat;
                entry[SP.updated] = now;
                return null;
            });
        }

        /** Memory Books' slug of a name (its `safeSlug`). */
        function sideSlug(text) {
            return String(text || '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').substring(0, SP.slugMax) || SP.slugFallback;
        }

        /**
         * True when Memory Books' on / off command, given [key], finds exactly that prompt: its first
         * pass matches a prompt whose name or key equals the text, or whose name has its slug.
         */
        function onlyMatch(prompts, key) {
            const target = key.toLowerCase();
            if (key !== key.trim() || target === SP.all) return false;
            const slug = sideSlug(key);
            const matches = Object.keys(prompts).filter(function (k) {
                const name = String(prompts[k][SP.name] || '');
                return name.toLowerCase() === target || String(prompts[k][SP.key] || '').toLowerCase() === target || sideSlug(name) === slug;
            });
            return matches.length === 1 && matches[0] === key;
        }

        /** [value] as JSON with every object's keys sorted, so two files compare by content, not key order. */
        function canonical(value) {
            if (Array.isArray(value)) return '[' + value.map(canonical).join(',') + ']';
            if (isPlainObject(value)) {
                return '{' + Object.keys(value).sort().map(function (k) { return JSON.stringify(k) + ':' + canonical(value[k]); }).join(',') + '}';
            }
            return JSON.stringify(value);
        }

        /** True when [after] differs from [before] only in prompt [key]'s `enabled` (now [enabled]) and `updated` time. */
        function onlySwitchChanged(before, after, key, enabled) {
            const was = JSON.parse(JSON.stringify(before));
            const now = after[SP.prompts] && after[SP.prompts][key];
            if (!now || now[SP.enabled] !== enabled || typeof now[SP.updated] !== 'string') return false;
            was[SP.prompts][key][SP.enabled] = enabled;
            was[SP.prompts][key][SP.updated] = now[SP.updated];
            return canonical(was) === canonical(after);
        }

        /**
         * Turns prompt [key] on or off with Memory Books' own command, which also updates its copy
         * in the page (no reload needed), then reads the file back. Null when the command isn't
         * there (the caller writes the file instead); `failed` when the file then differs from
         * [before] by more than that switch (Memory Books saved from an older copy).
         */
        async function switchWithCommand(before, key, enabled) {
            const parser = kit.context()[S.context.slashCommandParser];
            const command = parser && parser.commands ? parser.commands[enabled ? SP.on : SP.off] : null;
            if (!command || typeof command.callback !== 'function') return null;
            await command.callback({}, key);
            const after = await sideFile.read();
            if (!after || !onlySwitchChanged(before, after, key, enabled)) {
                kit.postError('setSidePromptEnabled: the file changed beyond the switch', 'setSidePromptEnabled');
                return 'failed';
            }
            return { file: after };
        }

        /**
         * Turns side prompt [key] on or off, only one that runs by itself (`notAllowed` for others
         * and Memory Assistance). With [useCommand] (no prompt reload pending), when this page hasn't
         * written the file since it loaded (Memory Books' command saves from its cached copy) and the
         * command finds exactly this prompt by its key, through that command; else by writing
         * `enabled` and the `updated` time on the file read fresh, like every write.
         */
        function setSidePromptEnabled(requestId, key, enabled, useCommand) {
            sideFile.write(requestId, 'setSidePromptEnabled', async function (doc, now, before) {
                const prompts = doc[SP.prompts];
                if (typeof enabled !== 'boolean') return 'invalid';
                if (typeof key !== 'string' || !hasOwn(prompts, key)) return 'gone';
                const entry = prompts[key];
                const view = sidePromptView(entry);
                if (view.special || !(view.runs.afterMemory || view.runs.interval !== null)) return 'notAllowed';
                if (entry[SP.enabled] === enabled) return { unchanged: true };
                if (useCommand === true && !sideFile.uploadedThisLoad() && onlyMatch(prompts, key)) {
                    const done = await switchWithCommand(before, key, enabled);
                    if (done) return done;
                }
                entry[SP.enabled] = enabled;
                entry[SP.updated] = now;
                return null;
            });
        }

        /**
         * Replaces every side prompt and set with those of [file] (the app's copy, a whole side
         * prompt file), on the file read fresh, through the same checks and upload as every write;
         * Memory Assistance stays as the file has it now. `invalid` when [file] isn't Memory Books' shape.
         */
        function restoreSidePrompts(requestId, file) {
            sideFile.write(requestId, 'restoreSidePrompts', function (doc) {
                if (!validSideFile(file)) return 'invalid';
                const current = doc[SP.prompts];
                const copy = JSON.parse(JSON.stringify(file[SP.prompts]));
                const prompts = {};
                // The copy's order; Memory Assistance keeps the file's current entry, in the copy's place for it.
                Object.keys(copy).forEach(function (k) {
                    if (!isSpecial(copy[k])) prompts[k] = copy[k];
                    else if (hasOwn(current, k) && isSpecial(current[k])) prompts[k] = current[k];
                });
                Object.keys(current).forEach(function (k) { if (isSpecial(current[k]) && !hasOwn(prompts, k)) prompts[k] = current[k]; });
                doc[SP.prompts] = prompts;
                if (file[SP.sets] === undefined) delete doc[SP.sets];
                else doc[SP.sets] = JSON.parse(JSON.stringify(file[SP.sets]));
                return null;
            });
        }

        // ---- Choosing messages

        const K = MB.picking;
        let picking = null;

        /** Takes taps on the chat's messages for the app; [firstLabel] / [lastLabel] tag the range's ends. */
        function startPicking(firstLabel, lastLabel) {
            stopPicking();
            const onTap = function (event) {
                const target = event.target;
                const message = target && typeof target.closest === 'function' ? target.closest(S.chatScreen.message) : null;
                if (!message || !message.closest(K.chat)) return;
                event.preventDefault();
                event.stopImmediatePropagation();
                const id = Number(message.getAttribute(S.chatScreen.messageIdAttr));
                if (Number.isInteger(id)) kit.post('messagePicked', { id: id });
            };
            picking = { onTap: onTap, labels: [String(firstLabel), String(lastLabel)], shown: null, observer: null };
            document.addEventListener('click', onTap, true);
            document.body.classList.add(K.mode);
            // Messages SillyTavern draws while picking (more loaded, a new one) get their marks too.
            const chat = document.querySelector(K.chat);
            if (chat && typeof MutationObserver === 'function') {
                picking.observer = new MutationObserver(function () { if (picking && picking.shown) mark(picking.shown); });
                picking.observer.observe(chat, { childList: true });
            }
        }

        /**
         * Marks messages [first]–[last] (either may be null): the ends with their tag, those between
         * highlighted, and every message inside one of [faded] (`[start, end]` pairs) faded.
         */
        function showPicked(first, last, faded) {
            if (!picking) return;
            picking.shown = { first: first, last: last, faded: Array.isArray(faded) ? faded : [] };
            mark(picking.shown);
        }

        function mark(shown) {
            document.querySelectorAll(K.chat + ' ' + S.chatScreen.message).forEach(function (element) {
                const id = Number(element.getAttribute(S.chatScreen.messageIdAttr));
                const isFirst = id === shown.first;
                const isLast = id === shown.last && shown.last !== shown.first;
                element.classList.toggle(K.first, isFirst);
                element.classList.toggle(K.last, isLast);
                element.classList.toggle(K.between, shown.first !== null && shown.last !== null && id > shown.first && id < shown.last);
                element.classList.toggle(K.faded, shown.faded.some(function (range) { return id >= range[0] && id <= range[1]; }));
                const card = element.querySelector(K.card);
                if (!card) return;
                if (isFirst || isLast) card.setAttribute(K.label, picking.labels[isFirst ? 0 : 1]);
                else card.removeAttribute(K.label);
            });
        }

        /** Ends picking: SillyTavern's own taps come back and every mark goes. */
        function stopPicking() {
            if (picking) {
                document.removeEventListener('click', picking.onTap, true);
                if (picking.observer) picking.observer.disconnect();
                picking = null;
            }
            document.body.classList.remove(K.mode);
            [K.first, K.last, K.between, K.faded].forEach(function (name) {
                document.querySelectorAll('.' + name).forEach(function (element) { element.classList.remove(name); });
            });
            document.querySelectorAll('[' + K.label + ']').forEach(function (element) { element.removeAttribute(K.label); });
        }

        return {
            actions: {
                requestChatDisplay: requestChatDisplay,
                setChatDisplay: setChatDisplay,
                requestMemoryBooksSettings: requestMemoryBooksSettings,
                setMemoryBooksSetting: setMemoryBooksSetting,
                saveMemoryBooksProfile: saveMemoryBooksProfile,
                createMemoryBooksProfile: createMemoryBooksProfile,
                setDefaultMemoryBooksProfile: setDefaultMemoryBooksProfile,
                deleteMemoryBooksProfile: deleteMemoryBooksProfile,
                requestMemoryPrompts: requestMemoryPrompts,
                saveMemoryPrompt: saveMemoryPrompt,
                copyMemoryPrompt: copyMemoryPrompt,
                deleteMemoryPrompt: deleteMemoryPrompt,
                restoreMemoryPrompts: restoreMemoryPrompts,
                requestSidePrompts: requestSidePrompts,
                saveSidePrompt: saveSidePrompt,
                setSidePromptEnabled: setSidePromptEnabled,
                restoreSidePrompts: restoreSidePrompts,
                startPicking: startPicking,
                showPicked: showPicked,
                stopPicking: stopPicking,
                makeMemory: makeMemory,
                requestSummarySources: requestSummarySources,
                setSummaryMinimum: setSummaryMinimum,
                makeSummary: makeSummary,
                answerMemoryPreview: answerMemoryPreview,
                answerSummaryPreview: answerSummaryPreview,
                cancelMemoryJob: cancelMemoryJob,
                retryMemoryJob: retryMemoryJob,
                requestMemoryBook: requestMemoryBook,
                requestMemories: requestMemories,
            },
            onReady: onReady,
            onFullSillyTavern: onFullSillyTavern,
            /** For the other parts (kit.memoryBook()). */
            memoryBook: {
                manualBook: manualBook,
                entryKind: entryKind,
                /** The app shows [dialog] itself (memory-questions.js included), or fills it in. */
                ownsPopup: function (dialog) { return isPreview(dialog) || dialog.classList.contains(U.driven) || dialog.classList.contains(MB.questions.asked); },
                /** For memory-questions.js. */
                asked: function () { return askedFor; },
                sceneRange: sceneRange, isProcessing: isProcessing, checkedVersion: checkedVersion,
                /** Reads the open pop-ups again after some were put aside or brought back. */
                checkPopups: function () { if (observer) check(); },
            },
            busy: async function () { return starting || await memoryBusy(); },
            isWorking: async function () { return starting || await writesChat(); },
            writesChat: writesChat,
            /** Calls [fn] once, at Memory Books' next jobs change or lorebook save. */
            onChange: function (fn) { busyWaiters.push(fn); },
        };
    });
})();
