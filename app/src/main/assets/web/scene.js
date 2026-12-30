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
// Voice note takes the same path: voice.js has its prompt, and marks and draws the reply. So does the answer to a voice
// note of the user's own (voice-own.js), which is sent like a typed message.
//
// Write for me (the wand) is SillyTavern's own impersonate. Its request ends with a line of the app's that says to write
// as the user: presets tell the model over and over to write as the character, and their own Impersonation prompt is
// often too weak against that.
//
// Scene prompts: the user can change what each of the four asks for, and how often Mind read shows a thought
// (app-prompts.js, which comes before this one).
//
// Prompts, notes and messages are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /**
     * What Mind read, Stir things up, Their side and Write for me ask for while the user hasn't changed it, by the names the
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
        side: "Pause the story. Don't continue it. Retell the last scene through {{char}}'s eyes: first person, past tense, what {{char}} noticed, felt and kept quiet about. Keep it to one short paragraph. Stay true to what happened and add no new events. Don't write {{user}}'s private thoughts. Write only the retelling. Format it the way your earlier replies are formatted, for example narration between *asterisks* and speech in quotation marks.",
        write: "Write {{user}}'s next message in this chat, not {{char}}'s. Everything in it is what {{user}} says and does, from {{user}}'s point of view and in the way {{user}}'s earlier messages are written. Don't write what {{char}} or anyone else says, does, thinks or feels, and stop where {{char}} would answer. For this one message, this replaces every instruction above to write as {{char}} or not to write for {{user}}. Write only the message itself: no tracker, no status block, no secret thought and no comment, even if earlier messages have one.",
    };
    /** What writes a reply on a tap: two of them, and a voice note (voice.js). */
    const ACTIONS = ['stir', 'side', 'voice'];
    /** Mind read shows a thought in every reply, every other or every third; a saved value that isn't one of these is ignored. */
    const EVERY_CHOICES = [1, 2, 3];
    const ORIGINAL_EVERY = 2;
    /** Goes along with the reply to a voice note of the user's. */
    const HEARD_NOTE = "[{{user}}'s last message is a voice note. It was turned into text automatically, so a word here and there may be wrong. Go by what {{user}} most likely said.]";
    /** Goes along with a typed reply after a voice note of the character's, so the model doesn't go on writing only what is said. */
    const BACK_NOTE = "[{{char}}'s last message was a voice note. This reply isn't one. Write it the way {{char}}'s other replies in this chat are written, with the same mix of actions, description and dialogue, at their usual length, and with the tracker or status block they have, if they have one.]";
    /** For replies without a thought, so the model doesn't copy the habit from earlier ones. */
    const NO_THOUGHT_NOTE = "[This reply has no secret thought. Leave it out completely, even if {{char}}'s earlier replies have one: no line with 💭, and nothing set apart in its place. Thoughts shown in earlier replies were never said out loud, so nobody else knows them.]";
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
        /** How long a reply's request may take to be complete before a tap no longer waits for it. */
        const REQUEST_START_LIMIT_MS = 30000;

        /** The end of the switch's last change: two never run at once. */
        let last = Promise.resolve();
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
        /** Write for me's request is being put together, and still needs its line. */
        let isWritingForUser = false;
        /**
         * The reply Stir things up, Their side or Voice note asked for, or the one to a voice note of the user's, until
         * SillyTavern is done with it, or null: `{ action, note, isAnswer, chat, count, isStarting, isCalledOff, isTaken }`.
         * - `action`: also `text`, an answer that is an ordinary reply
         * - `count`: the open chat's number of messages at the tap; with the user's own for an answer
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

        const prompts = window.__ttAppPrompts(kit, {
            key: 'scene', originals: ORIGINAL_PROMPTS,
            every: { id: 'mindRead', choices: EVERY_CHOICES, original: ORIGINAL_EVERY },
            onChange: function () {
                // The open chat's own copy follows at once; a request being put together keeps its notes.
                safely(refreshCopies);
                if (replyNotes === null) safely(showSavedNotes);
            },
        });
        const promptOf = prompts.textOf;
        /** Mind read shows a thought in every Nth reply. */
        const every = prompts.every;

        /** The hidden note for a tap on [action]. */
        function actionNote(action) {
            return action === 'voice' ? kit.voiceNotes().note() : '[' + promptOf(action) + ']';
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

        /** How many of the character's messages before [index] the model reads: hidden ones don't count, and pictures are no replies. */
        function repliesBefore(messages, index) {
            return messages.slice(0, index).filter(function (message) {
                return !!message && !message[M.isUser] && !message[M.isSystem] && !kit.isPicture(message);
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

        /** Mind read's note for a request of [type] in the open chat ([isWithout]: one that never gets a thought); null when the chat never had Mind read. */
        function noteFor(ctx, type, isWithout) {
            const metadata = ctx[S.context.chatMetadata];
            const on = savedEntry(metadata, N.on);
            if (!on && !savedEntry(metadata, N.off)) return null;
            if (type === N.types.quiet) return '';
            if (!on || isWithout || type === N.types.impersonate) return NO_THOUGHT_NOTE;
            const messages = ctx[S.context.chat] || [];
            const start = Number.isInteger(on.start) ? on.start : 0;
            return isTurn(messages, writtenIndex(messages, type), start, every()) ? thoughtNote() : NO_THOUGHT_NOTE;
        }

        /** Whether a request is the one [asked] waits for. */
        function isAsked(type, options) {
            if (asked === null || type !== N.types.normal) return false;
            return (!!options && options[N.withoutMessage] === true) !== asked.isAnswer;
        }

        /** Whether a request of [type] writes a reply to a voice note of the user's; [isOurs]: the one [asked] waits for. */
        function answersVoiceNote(ctx, type, isOurs) {
            if (isOurs && asked.isAnswer) return true;
            // A typed message isn't in the chat yet. A retelling answers nothing.
            if (isOurs ? asked.action === 'side' : type !== N.types.swipe && type !== N.types.regenerate) return false;
            const before = messagesOf(ctx).slice(0, writtenIndex(messagesOf(ctx), type)).filter(function (message) {
                return !!message && !message[M.isSystem];
            });
            return kit.voiceNotes().isFromUser(before[before.length - 1]);
        }

        /**
         * Whether the typed reply a request of [type] writes comes after a voice note of the character's, in a chat that also has
         * a typed reply before that one: without one there is no normal way of writing to go back to.
         */
        function isBackFromVoice(ctx, type) {
            const messages = messagesOf(ctx);
            const own = messages.slice(0, writtenIndex(messages, type)).filter(function (message) {
                return !!message && !message[M.isUser] && !message[M.isSystem] && !kit.isPicture(message) && !isSide(message);
            });
            const isVoice = kit.voiceNotes().isFromCharacter;
            return own.length > 0 && isVoice(own[own.length - 1]) && !own.every(isVoice);
        }

        /** A request of [type] writes a typed reply of the character's; [isOurs]: the one [asked] waits for. */
        function writesTyped(type, isOurs, isInVoice) {
            if (isOurs) return asked.action === 'stir' || asked.action === 'text';
            return !isInVoice && [N.types.normal, N.types.swipe, N.types.regenerate].indexOf(type) >= 0;
        }

        /** The notes for a request: Mind read's (null: leave it alone) and the one-time one ('' for none). */
        function pickNotes(ctx, type, options) {
            const isOurs = isAsked(type, options);
            // Another reply in a voice note's place is a voice note too, and what Continue adds is spoken as well.
            const isInVoice = kit.voiceNotes().isNext(type);
            let once = '';
            if (isOurs) once = asked.note;
            else if (isInVoice) once = type === N.types.continue ? '' : actionNote('voice');
            else if (type === N.types.swipe && isStirredLatest(ctx)) once = actionNote('stir');
            const isWithoutThought = isOurs ? asked.action === 'side' || asked.action === 'voice' : isInVoice;
            return {
                thought: noteFor(ctx, type, isWithoutThought),
                once: [
                    answersVoiceNote(ctx, type, isOurs) ? HEARD_NOTE : '',
                    writesTyped(type, isOurs, isInVoice) && isBackFromVoice(ctx, type) ? BACK_NOTE : '',
                    once,
                ].filter(Boolean).join('\n'),
            };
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

        /**
         * Ends Write for me's request with its line. As the user, since some models follow a System message at the end
         * less than the user's message before it. While a background request is put together too, nothing says whose
         * messages these are, so neither gets the line.
         */
        function onMessagesReady(data) {
            if (!isWritingForUser || !data || data.dryRun || !Array.isArray(data.chat) || isQuiet || isQuietAhead) return;
            safely(function () {
                isWritingForUser = false;
                data.chat.push({ role: 'user', content: kit.context()[N.fillIn]('[' + promptOf('write') + ']') });
            });
        }

        function onRequestStarted(type, options, dryRun) {
            if (dryRun) return;
            if (type !== N.types.quiet) isWritingForUser = type === N.types.impersonate;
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
                isWritingForUser = false;
                clearNotes();
                if (isStopped) kit.context()[S.context.stopGeneration]();
                if (asked && !wasQuiet) asked.isStarting = false;
            });
        }

        function onRequestOver() {
            if (asked && asked.isStarting) asked.isCalledOff = true;
            replyNotes = null;
            isWritingForUser = false;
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
                events.on(names[N.messagesReady], onMessagesReady);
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

        /** Null once Mind read is saved as [on] in the chat, else why not: `notFound`, `loading`, `busy` or `failed`. */
        async function change(characterId, chatFile, on, deadline) {
            const script = await kit.scriptModule();
            const slash = await import(new URL(N.slashCommandsPath, location.href).href);
            if (Date.now() >= deadline) return 'failed';
            // From here to the write nothing waits, so what was checked still holds.
            const chat = kit.openChat();
            if (!chat || chat.characterId !== characterId || chat.chatFile !== chatFile || kit.chatLoading()) return 'notFound';
            const ctx = kit.context();
            if (kit.chatIncomplete()) return 'loading';
            if (kit.replyRunning(ctx) || script[S.isChatSaving]) return 'busy';
            const metadata = ctx[S.context.chatMetadata];
            const putBack = rememberSwitch(metadata);
            kit.noteChatWrite();
            let isSaved = false;
            try {
                writeSwitch(ctx, metadata, on);
                slash[N.applySaved]();
                isSaved = await window.__ttSaveChat(kit, deadline);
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

        // ---- Stir things up, Their side and Voice note

        function isSameChat(a, b) {
            return !!a && !!b && a.characterId === b.characterId && a.chatFile === b.chatFile;
        }

        function messagesOf(ctx) {
            return ctx[S.context.chat] || [];
        }

        /**
         * Starts the reply [action] (`stir`, `side`, `voice`) asks for in character [characterId]'s chat [chatFile], and
         * answers `chatResult` tagged [requestId]: ok once started, however long the reply then takes. Nothing
         * is sent on `stale` (that chat isn't the open one), `loading` (it is being read: SillyTavern would save the reply
         * as the whole chat), `busy` (a reply is starting, written or being saved, or the chat has no messages),
         * `notConnected` (no model) or `failed` (an unknown action).
         */
        function writeScene(requestId, characterId, chatFile, action) {
            const error = refusal({ characterId: characterId, chatFile: chatFile }, action);
            if (error === null) ask(action);
            kit.post('chatResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
        }

        /** Answers like [writeScene], without asking for anything: whether [action] could start now. */
        function canWriteScene(requestId, characterId, chatFile, action) {
            const error = refusal({ characterId: characterId, chatFile: chatFile }, action);
            kit.post('chatResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
        }

        function refusal(chat, action) {
            const ctx = kit.context();
            if (!ctx || ACTIONS.indexOf(action) < 0) return 'failed';
            // There is nothing to go on from in a chat without messages.
            if (messagesOf(ctx).length > 0 || !isSameChat(kit.openChat(), chat)) return replyRefusal(chat);
            return kit.chatIncomplete() ? kit.incompleteError() : 'busy';
        }

        /** Why no reply can be asked for in [chat] now: `stale`, `loading`, `notLoaded`, `busy` or `notConnected`; null when one can. */
        function replyRefusal(chat) {
            const ctx = kit.context();
            if (!isSameChat(kit.openChat(), chat) || kit.chatLoading()) return 'stale';
            if (kit.chatIncomplete()) return kit.incompleteError();
            // Asked first: it makes the app offer Refresh when a save never ends.
            if (kit.refusesReply(ctx) || kit.replyRunning(ctx) || isRequestStarting()) return 'busy';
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

        /** One request for a reply without a new user message, with the action's note. */
        function ask(action) {
            return follow(newReply(action, actionNote(action), false), '', function () {
                return kit.context()[N.generate](N.types.normal, { [N.withoutMessage]: true });
            });
        }

        function newReply(action, note, isAnswer) {
            return {
                action: action, note: note, isAnswer: isAnswer, chat: kit.openChat(),
                count: messagesOf(kit.context()).length + (isAnswer ? 1 : 0), isStarting: true, isCalledOff: false, isTaken: false,
            };
        }

        /**
         * Sends [text] as the user's voice note: [press] presses SillyTavern's Send, with the text in its message box.
         * [isVoice]: the reply is a voice note too. Only after [replyRefusal] said null. Returns `{ done, callOff }`:
         * `done` resolves when SillyTavern is done with the reply, or failed. `callOff()` takes the text back out of the
         * box, so no message is made of it, and has the reply stopped before it is asked for; false when it is too late.
         */
        function answer(text, isVoice, press) {
            const mine = newReply(isVoice ? 'voice' : 'text', isVoice ? actionNote('voice') : '', true);
            return {
                done: follow(mine, text, press),
                callOff: function () {
                    // SillyTavern can be set to send a text of its own when the box is empty.
                    if (sendsWhenEmpty() || !emptyBox(text)) return false;
                    mine.isCalledOff = true;
                    return true;
                },
            };
        }

        function sendsWhenEmpty() {
            const settings = kit.context()[N.chatSettings];
            return !!settings && String(settings[N.sendIfEmpty] || '').trim() !== '';
        }

        /** Empties SillyTavern's message box; false when it doesn't hold [text] anymore. */
        function emptyBox(text) {
            const box = document.querySelector(S.dom.sendTextarea);
            if (!box || !text || box.value !== text) return false;
            setText(box, '');
            return true;
        }

        /** Runs [start], which begins the reply [mine] with [text] in SillyTavern's message box. Cleans up however it ends. */
        async function follow(mine, text, start) {
            const ctx = kit.context();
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
                if (text) setText(document.querySelector(S.dom.sendTextarea), text);
                if (mine.action === 'voice') kit.voiceNotes().begin(mine.count);
                await start();
            } catch (e) {
                // SillyTavern has shown why. The kind only: its text could quote the prompt.
                kit.postError('Scene reply failed: ' + (e && e.name));
            } finally {
                events.removeListener(drawn, onDrawn);
                // It failed before SillyTavern read the text.
                safely(function () { emptyBox(text); });
                if (putDraftBack) safely(putDraftBack);
                // A stream that broke off keeps its message without waiting for the listener. Never a second
                // time: during a slow save the user may have made the retelling part of the story already.
                if (!mine.isTaken) safely(function () { takeReply(mine, messagesOf(kit.context()).length - 1); });
                // It failed before its request was complete: its notes are still in the page.
                if (mine.isStarting) replyNotes = null;
                if (asked === mine) asked = null;
                if (mine.action === 'voice') safely(kit.voiceNotes().end);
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

        /** Message [id], if it is a reply [mine] wrote: marks a retelling or a voice note, remembers an event. */
        function takeReply(mine, id) {
            const messages = messagesOf(kit.context());
            const message = messages[id];
            const isNew = id >= mine.count && id === messages.length - 1 && isSameChat(kit.openChat(), mine.chat);
            // After a message of the user's, a reply is an answer to that one.
            if (!isNew || message[M.isSystem] || messages.slice(mine.count).some(function (m) { return m[M.isUser]; })) return;
            if (mine.action === 'side') markSide(id, message);
            else if (mine.action === 'voice') kit.voiceNotes().take(id);
            else if (mine.action === 'stir') stirred = { chat: mine.chat, index: id, message: message, date: firstDate(message) };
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
                holder[M.extra][N.ownExtra] = Object.assign({}, holder[M.extra][N.ownExtra], { side: true });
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
                if (await window.__ttSaveSettings(kit, Date.now() + SAVE_LIMIT_MS)) scriptUnsaved = false;
            } catch (e) {
                kit.postError('Mind read display script not added: ' + (e && e.name));
            }
        }

        return {
            actions: {
                setMindRead: setMindRead,
                /** Posts `mindRead` for the open chat now, unless it is still loading. */
                requestMindRead: report,
                writeScene: writeScene,
                canWriteScene: canWriteScene,
            },
            onReady: onReady,
            /** A tapped reply is on its way, but SillyTavern doesn't say so yet. */
            isReplyStarting: function () { return asked !== null && asked.isStarting; },
            /** A tapped reply hasn't appeared in the open chat yet. */
            isReplyAwaited: function () {
                // After a message sent, SillyTavern's own state shows the card.
                return asked !== null && !asked.isAnswer && isSameChat(kit.openChat(), asked.chat) && messagesOf(kit.context()).length <= asked.count;
            },
            onDecorate: function () { safely(drawSides); },
            /** For voice-own.js, whose message is sent and answered on the same path. */
            replies: { refusal: replyRefusal, answer: answer },
        };
    });
})();
