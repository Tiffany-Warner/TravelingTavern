// TravelingTavern bridge part for the Scene sheet (Chat → Scene). Injected by the app before bridge.js,
// which calls the factory below once with its kit and adds the returned actions to window.__ttBridge.
// SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// Mind read: while it is on in a chat, every other reply also shows what the character is secretly
// thinking. The model writes the thought because a hidden note, placed after the newest message, asks for
// it. The chat's data holds a copy of that note, so SillyTavern on a computer sends it too. In this page the
// note is picked anew at the start of every request, and the chat's own copy is put back after it.
//
// Stir things up and Their side: one tap is one reply. What to write goes along as a hidden note with that one
// request and is only ever in this page's memory. Their side's reply is hidden from the model and marked before
// SillyTavern saves it, and the mark gives it its own look. Nothing starts by itself or is tried again.
//
// Scene prompts: the user can change what each of the three asks for, and how often Mind read shows a thought. The
// changes are in SillyTavern's settings, for all chats, and only what differs from the texts here is saved.
//
// Prompts, notes and messages are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /**
     * What Mind read, Stir things up and Their side ask for while the user hasn't changed it, by the names the
     * app uses. Only here, so a better text in a later version reaches everyone who kept it. SillyTavern fills
     * in the `{{char}}` and `{{user}}` macros.
     */
    const ORIGINAL_PROMPTS = {
        mindRead: [
            "In {{char}}'s reply, show what {{char}} is secretly thinking: the thing they would never say out loud. Put it wherever in the reply it fits best. Write one thought, in first person, in {{char}}'s own voice and the language of the chat. Keep it to a sentence or two, never more than one short paragraph. Don't repeat what the reply already shows.",
            '',
            'Write the thought on its own line, with an empty line before and after it, like this:',
            '> 💭 the thought',
            '',
            'Lines like that are thoughts, not speech. {{char}} knows their own thoughts, but nobody else heard them.',
        ].join('\n'),
        stir: "Something unexpected happens now. In your next reply, bring in one new event that fits this story, its place and its mood: a person, a problem, a discovery, a piece of news or a change around {{user}} and {{char}}. Make it matter, show it happening, and let {{char}} react in character. Don't decide what {{user}} does, thinks or says, and stop where {{user}} can respond. Don't mention this note.",
        side: "Pause the story. Don't continue it. Retell the last scene through {{char}}'s eyes: first person, past tense, what {{char}} noticed, felt and kept quiet about. Keep it to one short paragraph. Stay true to what happened and add no new events. Don't write {{user}}'s private thoughts. Write only the retelling.",
    };
    /** The two of them that write a reply on a tap. */
    const ACTIONS = ['stir', 'side'];
    /** Mind read shows a thought in every reply, every other or every third; a saved value that isn't one of these is ignored. */
    const EVERY_CHOICES = [1, 2, 3];
    const ORIGINAL_EVERY = 2;
    /** The shape of the saved prompts. One with a higher number comes from a newer app and is never written over. */
    const PROMPTS_VERSION = 1;
    /** For replies without a thought, so the model doesn't copy the habit from earlier ones. */
    const NO_THOUGHT_NOTE = "[Some earlier replies may show {{char}}'s secret thoughts. They were never said out loud, so nobody else knows them. Don't write any in this reply.]";
    /** By how often: the line only the copy saved in the chat has, since on a computer nothing counts the replies. */
    const TURN_LINES = {
        2: "Only do this in every other reply: if {{char}}'s last reply has a thought, leave it out this time.",
        3: "Only do this in every third reply: if either of {{char}}'s last two replies has a thought, leave it out this time.",
    };

    /** On the element of a message with Their side's mark; the CSS gives it its look while it is also hidden. */
    const SIDE_CLASS = 'tt-side';
    /** On that message's card: the character's name, for the title the CSS writes. */
    const SIDE_NAME_ATTR = 'data-tt-side-name';

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const N = S.scene;
        const M = S.message;
        const E = N.entry;

        /** Counted from the request, for the whole change. Shorter than the app's own wait. */
        const SAVE_LIMIT_MS = 55000;
        /** The same for a changed prompt. */
        const PROMPT_SAVE_LIMIT_MS = 30000;
        /** How long a reply's request may take to be complete before a tap no longer waits for it. */
        const REQUEST_START_LIMIT_MS = 30000;

        /** The end of the switch's last change: two never run at once. */
        let last = Promise.resolve();
        /** The same for changed prompts. */
        let lastPrompt = Promise.resolve();
        /** The notes picked for the reply whose request is being put together ([pickNotes]), or null. */
        let replyNotes = null;
        /** A background request is being put together, maybe in the middle of a reply's. */
        let isQuiet = false;
        let isListening = false;
        /** The display script is in the page, but its save failed: the next turn-on saves again. */
        let scriptUnsaved = false;
        /** When the latest reply's request started, by the clock. */
        let replyStartedAt = 0;
        /** A background request had started before the reply's, and isn't complete yet. */
        let isQuietAhead = false;
        /**
         * The reply Stir things up or Their side asked for, until SillyTavern is done with it, or null:
         * `{ isSide, note, chat, count, isStarting, isCalledOff, isTaken }`, with the open chat and its number
         * of messages at the tap.
         * - `isStarting` until its request is complete: before that SillyTavern would still take another send
         * - `isCalledOff` once Stop or a chat that opened (also this one, read again) came before that
         * - `isTaken` once SillyTavern has told of its message ([takeReply])
         */
        let asked = null;
        /** The last reply of Stir things up while it is the chat's latest message, or null: `{ chat, index, message, date }`. */
        let stirred = null;

        function isObject(value) {
            return !!value && typeof value === 'object' && !Array.isArray(value);
        }

        function hasOwn(object, key) {
            return Object.prototype.hasOwnProperty.call(object, key);
        }

        // ---- The prompts, as saved or as they are here

        /** What the user saved, in any version of the app; {} when that is nothing, or can't be read. */
        function savedScene() {
            const own = kit.context()[S.context.extensionSettings][N.ownSettings];
            return isObject(own) && isObject(own.scene) ? own.scene : {};
        }

        function isNewer(scene) {
            return Number(scene.v) > PROMPTS_VERSION;
        }

        /** What is saved for prompt [id]. */
        function savedPart(id) {
            const scene = savedScene();
            return !isNewer(scene) && isObject(scene[id]) ? scene[id] : {};
        }

        function isPrompt(text) {
            return typeof text === 'string' && text.trim() !== '';
        }

        function isEvery(value) {
            return EVERY_CHOICES.indexOf(value) >= 0;
        }

        /** The text of prompt [id] now. */
        function promptOf(id) {
            const text = savedPart(id).prompt;
            return isPrompt(text) ? text : ORIGINAL_PROMPTS[id];
        }

        /** Mind read shows a thought in every Nth reply. */
        function every() {
            const saved = savedPart('mindRead').every;
            return isEvery(saved) ? saved : ORIGINAL_EVERY;
        }

        /** Something of the user's is saved for prompt [id]. */
        function isEdited(id) {
            const part = savedPart(id);
            return isPrompt(part.prompt) || (id === 'mindRead' && isEvery(part.every));
        }

        /** The hidden note for a tap on [action]. */
        function actionNote(action) {
            return '[' + promptOf(action) + ']';
        }

        // ---- The notes

        /** The note for a reply with a thought, as this page sends it. */
        function thoughtNote() {
            return '[' + promptOf('mindRead') + ']';
        }

        /** The copy of it for the chat's data. */
        function savedThoughtNote() {
            const line = TURN_LINES[every()];
            return '[' + promptOf('mindRead') + (line ? '\n' + line : '') + ']';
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

        /** Mind read's note for a request of [type] in the open chat; null when the chat never had Mind read. */
        function noteFor(ctx, type, isSide) {
            const metadata = ctx[S.context.chatMetadata];
            const on = savedEntry(metadata, N.on);
            if (!on && !savedEntry(metadata, N.off)) return null;
            if (type === N.types.quiet) return '';
            if (!on || isSide || type === N.types.impersonate) return NO_THOUGHT_NOTE;
            const messages = ctx[S.context.chat] || [];
            const start = Number.isInteger(on.start) ? on.start : 0;
            return isTurn(messages, writtenIndex(messages, type), start, every()) ? thoughtNote() : NO_THOUGHT_NOTE;
        }

        /** Whether a request is the one a tap on Stir things up or Their side asked for. */
        function isAsked(type, options) {
            return asked !== null && type === N.types.normal && !!options && options[N.withoutMessage] === true;
        }

        /** The notes for a request: Mind read's (null: leave it alone) and the one-time one ('' for none). */
        function pickNotes(ctx, type, options) {
            const isOurs = isAsked(type, options);
            let once = '';
            if (isOurs) once = asked.note;
            else if (type === N.types.swipe && isStirredLatest(ctx)) once = actionNote('stir');
            return { thought: noteFor(ctx, type, isOurs && asked.isSide), once: once };
        }

        function showNotes(ctx, notes) {
            showOnce(ctx, notes.once);
            if (notes.thought !== null) showNote(ctx, notes.thought);
        }

        /** Puts [text] in the page as the one-time note; '' takes it away. */
        function showOnce(ctx, text) {
            if (text) ctx[N.setPrompt](N.once, text, N.inChat, 0, false, N.system);
            else delete ctx[N.prompts][N.once];
        }

        /** After a request: no one-time note, and the chat's own Mind read notes. */
        function clearNotes() {
            const ctx = kit.context();
            if (ctx) showOnce(ctx, '');
            showSavedNotes();
        }

        /** Runs [step]; a failure is logged by its kind only, so a reply is never held up. */
        function safely(step) {
            try {
                step();
            } catch (e) {
                kit.postError('Scene step failed: ' + (e && e.name));
            }
        }

        function onRequestStarted(type, options, dryRun) {
            if (dryRun) return;
            safely(function () {
                const ctx = kit.context();
                const wasQuiet = isQuiet;
                isQuiet = type === N.types.quiet;
                if (!isQuiet) {
                    isQuietAhead = wasQuiet;
                    replyStartedAt = Date.now();
                    replyNotes = null;
                }
                const notes = pickNotes(ctx, type, options);
                showNotes(ctx, notes);
                if (!isQuiet) replyNotes = notes;
            });
            if (type === N.types.swipe) safely(unmarkShownSide);
        }

        /**
         * The request is complete, so what happens to it later (an answer, Stop, a failure) no longer matters.
         * After a background request that ran while a reply's was being put together, the reply's note returns.
         * SillyTavern sends the request right after this, so here a tapped reply can still be stopped: its own
         * Stop is lost when it counts tokens in between. That is checked for a background request too: when
         * one failed before it was complete, the reply's request is taken for it here.
         */
        function onRequestBuilt(data, dryRun) {
            if (dryRun) return;
            safely(function () {
                const wasQuiet = isQuiet || isQuietAhead;
                isQuiet = false;
                isQuietAhead = false;
                const isStopped = asked !== null && asked.isStarting && (asked.isCalledOff || !isChatIntact(asked));
                if (wasQuiet && replyNotes !== null && !isStopped) {
                    showNotes(kit.context(), replyNotes);
                    return;
                }
                replyNotes = null;
                clearNotes();
                if (isStopped) kit.context()[S.context.stopGeneration]();
                if (asked && !wasQuiet) asked.isStarting = false;
            });
        }

        function onRequestOver() {
            if (asked && asked.isStarting) asked.isCalledOff = true;
            replyNotes = null;
            isQuiet = false;
            isQuietAhead = false;
            safely(clearNotes);
        }

        // ---- The open chat

        /**
         * Brings the open chat's copies up to date with the notes as they are now, in the page only: SillyTavern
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
            safely(leaveChat);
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
                events.on(names[S.events.characterMessageRendered], onMessageDrawn);
                events.on(names[S.events.userMessageRendered], onMessageDrawn);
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
            if (kit.replyRunning(ctx) || kit.chatIncomplete() || script[S.isChatSaving]) return 'busy';
            const metadata = ctx[S.context.chatMetadata];
            const putBack = rememberSwitch(metadata);
            kit.noteChatWrite();
            let isSaved = false;
            try {
                writeSwitch(ctx, metadata, on);
                slash[N.applySaved]();
                isSaved = await saveOpenChat(ctx, deadline);
            } finally {
                // Back to what the file still has, unless another chat is open by now.
                if (!isSaved && kit.context()[S.context.chatMetadata] === metadata) {
                    putBack();
                    // The prompt may have been changed since.
                    refreshCopies();
                    if (replyNotes === null) showSavedNotes();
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

        // ---- Stir things up and Their side

        function isSameChat(a, b) {
            return !!a && !!b && a.characterId === b.characterId && a.chatFile === b.chatFile;
        }

        function messagesOf(ctx) {
            return ctx[S.context.chat] || [];
        }

        /**
         * Starts the reply [action] (`stir`, `side`) asks for in character [characterId]'s chat [chatFile], and
         * answers `chatResult` tagged [requestId]: ok once started, however long the reply then takes. Nothing
         * is sent on `stale` (that chat isn't the open one), `busy` (a reply is starting, written or being saved, or the
         * chat has no messages, as while it is read again: SillyTavern would save the reply as the whole chat),
         * `notConnected` (no model) or `failed` (an unknown action).
         */
        function writeScene(requestId, characterId, chatFile, action) {
            const error = refusal({ characterId: characterId, chatFile: chatFile }, action);
            if (error === null) ask(action);
            kit.post('chatResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
        }

        function refusal(chat, action) {
            const ctx = kit.context();
            if (!ctx || ACTIONS.indexOf(action) < 0) return 'failed';
            if (!isSameChat(kit.openChat(), chat) || kit.chatLoading()) return 'stale';
            if (kit.replyRunning(ctx) || isRequestStarting() || kit.chatIncomplete() || messagesOf(ctx).length === 0) return 'busy';
            return kit.modelConnected(ctx) ? null : 'notConnected';
        }

        /**
         * Another reply's request, such as a Send's, isn't complete yet. SillyTavern may still have to read the
         * sent message from its box, and would send both. One that failed there says nothing, hence the limit.
         */
        function isRequestStarting() {
            return replyNotes !== null && Date.now() - replyStartedAt < REQUEST_START_LIMIT_MS;
        }

        /** The chat [mine] was asked for in is still the open one, with every message it had. */
        function isChatIntact(mine) {
            return isSameChat(kit.openChat(), mine.chat) && !kit.chatLoading() && !kit.chatIncomplete() &&
                messagesOf(kit.context()).length >= mine.count;
        }

        /** One request for a reply without a new user message, with the action's note. Cleans up however it ends. */
        async function ask(action) {
            const ctx = kit.context();
            const mine = {
                isSide: action === 'side', note: actionNote(action), chat: kit.openChat(),
                count: messagesOf(ctx).length, isStarting: true, isCalledOff: false, isTaken: false,
            };
            const events = ctx[S.context.eventSource];
            const drawn = ctx[S.context.eventTypes][S.events.characterMessageRendered];
            const onDrawn = function (id, type) {
                if (type !== N.types.normal) return;
                mine.isTaken = true;
                safely(function () { takeReply(mine, Number(id)); });
            };
            let putDraftBack = null;
            asked = mine;
            try {
                events.on(drawn, onDrawn);
                putDraftBack = takeDraft();
                await ctx[N.generate](N.types.normal, { [N.withoutMessage]: true });
            } catch (e) {
                // SillyTavern has shown why. The kind only: its text could quote the prompt.
                kit.postError('Scene reply failed: ' + (e && e.name));
            } finally {
                events.removeListener(drawn, onDrawn);
                if (putDraftBack) safely(putDraftBack);
                // A stream that broke off keeps its message without waiting for the listener. Never a second
                // time: during a slow save the user may have made the retelling part of the story already.
                if (!mine.isTaken) safely(function () { takeReply(mine, messagesOf(kit.context()).length - 1); });
                // It failed before its request was complete: its notes are still in the page.
                if (mine.isStarting) replyNotes = null;
                if (asked === mine) asked = null;
                if (replyNotes === null) safely(clearNotes);
                kit.replyOver();
            }
        }

        /** Empties SillyTavern's own message box, which a request reads and clears; the answer puts its text back. */
        function takeDraft() {
            const box = document.querySelector(S.dom.sendTextarea);
            const text = box ? box.value : '';
            if (text) setText(box, '');
            return function () {
                if (text && !box.value) setText(box, text);
            };
        }

        function setText(box, text) {
            box.value = text;
            box.dispatchEvent(new Event(S.inputEvent, { bubbles: true }));
        }

        /** Message [id], if it is a reply [mine] wrote: marks a retelling, remembers an event. */
        function takeReply(mine, id) {
            const messages = messagesOf(kit.context());
            const message = messages[id];
            const isNew = id >= mine.count && id === messages.length - 1 && isSameChat(kit.openChat(), mine.chat);
            // After a message of the user's, a reply is an answer to that one.
            if (!isNew || message[M.isSystem] || messages.slice(mine.count).some(function (m) { return m[M.isUser]; })) return;
            if (mine.isSide) markSide(id, message);
            else stirred = { chat: mine.chat, index: id, message: message, date: firstDate(message) };
        }

        /** The date of [message]'s first reply, which stays when it gets more of them. */
        function firstDate(message) {
            const info = message[M.swipeInfo];
            return (Array.isArray(info) && info[0] ? info[0] : message)[M.sendDate];
        }

        /** The latest message is the event Stir things up wrote, or that message read from the server again. */
        function isStirredLatest(ctx) {
            const messages = messagesOf(ctx);
            const latest = messages[messages.length - 1];
            return stirred !== null && !!latest && messages.length - 1 === stirred.index && !latest[M.isUser] &&
                isSameChat(kit.openChat(), stirred.chat) && (latest === stirred.message || firstDate(latest) === stirred.date);
        }

        /** Another message is the latest now, so the event is part of the story like the rest. */
        function onMessageDrawn(id) {
            if (stirred && Number(id) > stirred.index) stirred = null;
        }

        /** Another chat is open: the event is forgotten. */
        function leaveChat() {
            if (stirred && !isSameChat(kit.openChat(), stirred.chat)) stirred = null;
        }

        // -- A retelling's mark

        /** Hides message [id] from the model and marks it as a retelling, in the page: SillyTavern saves it next. */
        function markSide(id, message) {
            message[M.isSystem] = true;
            // Its swipes keep a copy each, some made before this.
            [message].concat(message[M.swipeInfo] || []).forEach(function (holder) {
                if (!isObject(holder[M.extra])) holder[M.extra] = {};
                holder[M.extra][N.ownExtra] = { side: true };
            });
            const element = document.querySelector(S.dom.chat + ' ' + S.chatScreen.message + '[' + S.chatScreen.messageIdAttr + '="' + id + '"]');
            if (element) element.setAttribute(S.chatScreen.isSystemAttr, 'true');
            drawSides();
            // As SillyTavern's own Hide does: a hidden message has no arrow for another reply.
            kit.context()[S.context.swipe][N.refreshSwipes]();
        }

        function isSide(message) {
            const own = message && isObject(message[M.extra]) ? message[M.extra][N.ownExtra] : null;
            return isObject(own) && own.side === true;
        }

        /** Regenerate on a retelling made part of the story writes an ordinary reply; the swipe before it keeps its mark. */
        function unmarkShownSide() {
            const latest = messagesOf(kit.context()).slice(-1)[0];
            if (isSide(latest) && !latest[M.isSystem]) delete latest[M.extra][N.ownExtra];
        }

        /** Sets the class and the name on every message drawn with the mark, and takes them off the others. */
        function drawSides() {
            const messages = messagesOf(kit.context());
            document.querySelectorAll(S.dom.chat + ' ' + S.chatScreen.message).forEach(function (element) {
                const message = messages[Number(element.getAttribute(S.chatScreen.messageIdAttr))];
                const isMarked = isSide(message);
                element.classList.toggle(SIDE_CLASS, isMarked);
                const card = isMarked ? element.querySelector(S.chatScreen.messageCard) : null;
                if (card) card.setAttribute(SIDE_NAME_ATTR, String(message[M.name] || ''));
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
                if (await saveSettings(await kit.scriptModule(), Date.now() + SAVE_LIMIT_MS)) scriptUnsaved = false;
            } catch (e) {
                kit.postError('Mind read display script not added: ' + (e && e.name));
            }
        }

        // ---- SillyTavern's settings

        /**
         * SillyTavern's own settings save; true once the server has what is in the page now. It swallows its
         * errors and only sends its event when it worked. That event could be an earlier save's, so the request
         * must have worked too; where that can't be seen, the save still runs but never counts. Gives up at [deadline]; when the save gets there after all, the page's settings
         * are saved again, since the caller has taken its change back by then.
         */
        async function saveSettings(script, deadline) {
            const ctx = kit.context();
            const events = ctx[S.context.eventSource];
            const name = ctx[S.context.eventTypes][N.settingsSaved];
            const left = deadline - Date.now();
            const watch = kit.watchUpload(S.api.settingsSave, left);
            let isTold = false;
            let isOver = false;
            let isGivenUp = false;
            let timer = null;
            const onTold = function () { isTold = true; };
            events.on(name, onTold);
            const end = function () {
                isOver = true;
                events.removeListener(name, onTold);
                if (isGivenUp && isTold) ctx[S.context.saveSettingsDebounced]();
            };
            try {
                const limit = new Promise(function (resolve) { timer = setTimeout(resolve, left); });
                await Promise.race([script[N.saveSettings]().then(end, end), limit]);
                isGivenUp = !isOver;
                return isOver && isTold && !!watch && await watch.uploaded();
            } finally {
                clearTimeout(timer);
                if (watch) watch.stop();
            }
        }

        // ---- Scene prompts

        /** Answers `scenePrompts` tagged [requestId]: each prompt's text, its original and whether it is edited. */
        function requestScenePrompts(requestId) {
            const answer = { requestId: requestId, ok: false };
            safely(function () {
                Object.assign(answer, {
                    isNewer: isNewer(savedScene()), every: every(),
                    prompts: Object.keys(ORIGINAL_PROMPTS).map(function (id) {
                        return { id: id, text: promptOf(id), original: ORIGINAL_PROMPTS[id], isEdited: isEdited(id) };
                    }),
                });
                answer.ok = true;
            });
            kit.post('scenePrompts', answer);
        }

        /**
         * Saves [text] as prompt [id], and for Mind read [n] as how often. What is the same as the original is left
         * out. Answers `scenePromptResult` tagged [requestId]: ok, or `newer` or `failed` with nothing changed.
         */
        function saveScenePrompt(requestId, id, text, n) {
            answerPromptChange(requestId, id, function () {
                if (!isPrompt(text) || (id === 'mindRead' && !isEvery(n))) return null;
                const part = Object.assign({}, savedPart(id));
                delete part.prompt;
                delete part.every;
                if (text !== ORIGINAL_PROMPTS[id]) part.prompt = text;
                if (id === 'mindRead' && n !== ORIGINAL_EVERY) part.every = n;
                return part;
            });
        }

        /** Takes away everything saved for prompt [id]; answered like [saveScenePrompt]. */
        function resetScenePrompt(requestId, id) {
            answerPromptChange(requestId, id, function () { return {}; });
        }

        function answerPromptChange(requestId, id, newPart) {
            const deadline = Date.now() + PROMPT_SAVE_LIMIT_MS;
            lastPrompt = lastPrompt
                .then(function () { return changePrompt(id, newPart, deadline); })
                .catch(function (e) {
                    kit.postError('Scene prompt not saved: ' + (e && e.name));
                    return 'failed';
                })
                .then(function (error) {
                    // The open chat's own copy follows at once; a request being put together keeps its notes.
                    safely(refreshCopies);
                    if (replyNotes === null) safely(showSavedNotes);
                    kit.post('scenePromptResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
                });
        }

        /** Null once what [newPart] returns is saved for prompt [id], else why not, with the old settings back in the page. */
        async function changePrompt(id, newPart, deadline) {
            const script = await kit.scriptModule();
            if (Date.now() >= deadline || !hasOwn(ORIGINAL_PROMPTS, id)) return 'failed';
            if (isNewer(savedScene())) return 'newer';
            const part = newPart();
            if (part === null) return 'failed';
            const putBack = writePart(id, part);
            let isSaved = false;
            try {
                isSaved = await saveSettings(script, deadline);
            } finally {
                if (!isSaved) {
                    putBack();
                    // The server may have the change although its answer was lost: this makes it match the page again.
                    kit.context()[S.context.saveSettingsDebounced]();
                }
            }
            return isSaved ? null : 'failed';
        }

        /** Puts [part] in the page's settings for prompt [id] (nothing when it is empty); the returned function takes it back. */
        function writePart(id, part) {
            const all = kit.context()[S.context.extensionSettings];
            const had = hasOwn(all, N.ownSettings);
            const before = all[N.ownSettings];
            const own = isObject(before) ? before : {};
            const hadScene = hasOwn(own, 'scene');
            const oldScene = own.scene;
            const scene = Object.assign({}, isObject(oldScene) ? oldScene : {}, { v: PROMPTS_VERSION });
            if (Object.keys(part).length > 0) scene[id] = part;
            else delete scene[id];
            own.scene = scene;
            all[N.ownSettings] = own;
            return function () {
                if (hadScene) own.scene = oldScene;
                else delete own.scene;
                if (own === before || Object.keys(own).length > 0) return;
                if (had) all[N.ownSettings] = before;
                else delete all[N.ownSettings];
            };
        }

        return {
            actions: {
                setMindRead: setMindRead,
                /** Posts `mindRead` for the open chat now, unless it is still loading. */
                requestMindRead: report,
                writeScene: writeScene,
                requestScenePrompts: requestScenePrompts,
                saveScenePrompt: saveScenePrompt,
                resetScenePrompt: resetScenePrompt,
            },
            onReady: onReady,
            /** A tapped reply is on its way, but SillyTavern doesn't say so yet. */
            isReplyStarting: function () { return asked !== null && asked.isStarting; },
            /** A tapped reply hasn't appeared in the open chat yet. */
            isReplyAwaited: function () {
                return asked !== null && isSameChat(kit.openChat(), asked.chat) && messagesOf(kit.context()).length <= asked.count;
            },
            onDecorate: function () { safely(drawSides); },
        };
    });
})();
