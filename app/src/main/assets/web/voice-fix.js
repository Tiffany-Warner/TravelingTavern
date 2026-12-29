// TravelingTavern bridge part for a voice note of the user's that was misheard, used by voice.js, which comes after it
// and hands it what they share: Fix the text and Record again. SillyTavern's names come only from window.__ttSelectors.
//
// Fix the text changes the message with SillyTavern's own editor, so the recording and the mark stay. A new reply is
// asked for only once SillyTavern has saved the new text, one time, as another version of the reply there is. Record
// again deletes the reply, then the voice note, and only when SillyTavern has saved both does the app record.
//
// Texts are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** How long SillyTavern's save of the change may take before it counts as failed. */
    const SAVE_LIMIT_MS = 55000;
    /** SillyTavern saves a second after a message was deleted. No sign of a save by then: there is none. */
    const SAVE_START_MS = 5000;
    /** How long something else may be at work in the chat before the reply is given up. */
    const FREE_LIMIT_MS = 15000;
    const EDITOR_LIMIT_MS = 3000;
    const POLL_MS = 50;

    /**
     * [shared], from voice.js: `{ isFromUser, isFree, moveNote }`. `moveNote(message, change)` runs [change], which gives
     * [message] another text, and keeps what belongs to its voice note.
     */
    window.__ttFixVoiceNotes = function (kit, shared) {
        const S = window.__ttSelectors;
        const C = S.chatScreen;
        const M = S.message;
        const V = S.voice;

        /** A change is on its way: a second tap must not start another. */
        let isWorking = false;

        function messages() {
            const ctx = kit.context();
            return (ctx && ctx[S.context.chat]) || [];
        }

        function pause(ms) {
            return new Promise(function (resolve) { setTimeout(resolve, ms); });
        }

        /**
         * What stands after voice note [id] of the user's when it is the latest and has at most one reply: that reply's
         * message, or null for none yet. Undefined when there is more, or something other than a reply.
         */
        function replyTo(id) {
            const after = messages().slice(id + 1);
            if (after.length === 0) return null;
            return after.length === 1 && after[0] && !after[0][M.isUser] && !after[0][M.isSystem] && !kit.isPicture(after[0]) ? after[0] : undefined;
        }

        /** Tells the app of a tap on [action], `fix` or `again`, under voice note [message], with what its sheet or dialog needs. */
        function tap(action, message) {
            const chat = kit.openChat();
            const id = messages().indexOf(message);
            if (!chat || id < 0) return;
            const reply = replyTo(id);
            kit.post('voiceNoteTapped', {
                action: action, characterId: chat.characterId, chatFile: chat.chatFile, messageId: id, sendDate: String(message[M.sendDate]),
                text: String(message[M.text]), isLatest: reply !== undefined, replyBy: reply ? String(reply[M.name] || '') : null,
            });
        }

        /** Runs [work] and answers `voiceFixResult` tagged [requestId]: ok, or `error`, the reason [work] returns. */
        function answering(requestId, work) {
            if (isWorking) {
                kit.post('voiceFixResult', { requestId: requestId, ok: false, error: 'busy' });
                return;
            }
            isWorking = true;
            work().catch(function (e) {
                kit.postError('Voice note not changed: ' + (e && e.name));
                return 'failed';
            }).then(function (error) {
                isWorking = false;
                kit.post('voiceFixResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
            });
        }

        /** The user's voice note [id] with [sendDate], or null when it isn't there anymore. */
        function noteAt(id, sendDate) {
            const message = messages()[id];
            return message && String(message[M.sendDate]) === String(sendDate) && shared.isFromUser(message) ? message : null;
        }

        /**
         * Why message [id] in [chat] can't be changed now: `stale`, `loading`, `busy`, or, when a reply is wanted too, `notConnected`.
         * Null when it can.
         */
        function refusal(script, chat, id, sendDate, wantsReply) {
            const error = kit.replies().refusal(chat);
            if (error && (error !== 'notConnected' || wantsReply)) return error;
            if (kit.isEditingMessage() || kit.isChatChanging() || !shared.isFree(script)) return 'busy';
            return noteAt(id, sendDate) && (!wantsReply || replyTo(id) !== undefined) ? null : 'stale';
        }

        /** A [refusal] that ends by itself. */
        function isPassing(error) {
            return error === 'busy' || error === 'loading';
        }

        /** Runs [change], after which SillyTavern saves the chat by itself; true once the server has that save. */
        async function savedAfter(script, change) {
            const watch = kit.watchUpload(S.api.chatSaves[0], SAVE_LIMIT_MS + SAVE_START_MS);
            if (!watch) return false;
            try {
                kit.noteChatWrite();
                await change();
                return await kit.asChatSave(async function () {
                    const startedAt = Date.now();
                    let isSeen = false;
                    while (!watch.isDone() && Date.now() - startedAt < SAVE_LIMIT_MS) {
                        if (script[S.isChatSaving]) isSeen = true;
                        else if (isSeen || Date.now() - startedAt >= SAVE_START_MS) break;
                        await pause(POLL_MS);
                    }
                    return watch.uploaded();
                });
            } finally {
                watch.stop();
            }
        }

        // ---- Fix the text

        /**
         * Gives the user's voice note [messageId] the text [text]; with [wantsReply] and once that is saved, asks for one
         * more version of the reply, or for the first when there is none. Answers `voiceFixResult` tagged [requestId]: ok,
         * or `stale`, `loading`, `busy`, `notConnected` or `failed` with the old text still there, or `noReply`: the text is saved,
         * but no reply could be asked for.
         */
        function fixVoiceNote(requestId, characterId, chatFile, messageId, sendDate, text, wantsReply) {
            answering(requestId, async function () {
                const chat = { characterId: characterId, chatFile: chatFile };
                const words = String(text == null ? '' : text).trim();
                const script = await kit.scriptModule();
                const error = words ? refusal(script, chat, messageId, sendDate, wantsReply) : 'failed';
                if (error) return error;
                const message = noteAt(messageId, sendDate);
                const before = String(message[M.text]);
                let isSaved = false;
                try {
                    isSaved = await savedAfter(script, function () {
                        return shared.moveNote(message, function () {
                            return kit.withOwnEditor(function () { return typeInEditor(messageId, words); });
                        });
                    });
                } finally {
                    if (!isSaved) await putBack(message, before);
                }
                if (!isSaved) return 'failed';
                return wantsReply ? askAgain(script, chat, message) : null;
            });
        }

        /** Types [text] in SillyTavern's own editor of message [id] and taps its check mark. Its text is another one when this returns. */
        async function typeInEditor(id, text) {
            kit.clickMessageButton(id, C.buttons.edit);
            const until = Date.now() + EDITOR_LIMIT_MS;
            let box = document.querySelector(C.editTextarea);
            while (!box && Date.now() < until) {
                await pause(POLL_MS);
                box = document.querySelector(C.editTextarea);
            }
            if (!box) throw new Error('No editor');
            box.value = text;
            kit.clickMessageButton(id, C.buttons.editDone);
        }

        /** The new text wasn't saved: the page shows the old one again, as the chat file has it. */
        async function putBack(message, text) {
            if (String(message[M.text]) === text) return;
            await shared.moveNote(message, function () {
                message[M.text] = text;
                if (Array.isArray(message[M.swipes])) message[M.swipes][Number(message[M.swipeId] || 0)] = text;
            });
            const id = messages().indexOf(message);
            if (id >= 0) kit.context()[S.context.updateMessageBlock](id, message);
        }

        /** Asks once for a reply to [message], as another version of the one there is. Null, or `noReply` when that can't be now. */
        async function askAgain(script, chat, message) {
            const until = Date.now() + FREE_LIMIT_MS;
            for (;;) {
                // Another chat, or something was written after it meanwhile.
                const id = messages().indexOf(message);
                if (id < 0 || replyTo(id) === undefined) return 'noReply';
                const error = refusal(script, chat, id, message[M.sendDate], true);
                if (!error) {
                    kit.regenerate(messages().length - 1);
                    return null;
                }
                if (!isPassing(error) || Date.now() >= until) return 'noReply';
                await pause(POLL_MS);
            }
        }

        // ---- Record again

        /**
         * Deletes the user's latest voice note [messageId] with its files, and the reply to it before that. [hasReply]: what
         * the user was told would go. Answers `voiceFixResult` tagged [requestId]: ok once SillyTavern has saved the chat
         * without them, else as [fixVoiceNote]; what comes after the step that failed is still there.
         */
        function deleteVoiceNote(requestId, characterId, chatFile, messageId, sendDate, hasReply) {
            answering(requestId, async function () {
                const chat = { characterId: characterId, chatFile: chatFile };
                const script = await kit.scriptModule();
                const error = refusal(script, chat, messageId, sendDate, true);
                if (error) return error;
                const reply = replyTo(messageId);
                if ((reply !== null) !== hasReply) return 'stale';
                if (reply !== null && !await isDeleted(script, reply)) return 'failed';
                const next = await refusalOnceFree(script, chat, messageId, sendDate);
                if (next) return next;
                return replyTo(messageId) === null && await isDeleted(script, noteAt(messageId, sendDate)) ? null : 'failed';
            });
        }

        /** [refusal] once the save before this one has settled. */
        async function refusalOnceFree(script, chat, id, sendDate) {
            const until = Date.now() + FREE_LIMIT_MS;
            for (;;) {
                const error = refusal(script, chat, id, sendDate, false);
                if (!isPassing(error) || Date.now() >= until) return error;
                await pause(POLL_MS);
            }
        }

        /** Deletes [message], the last one, the way the app's own Delete does; true once the chat is saved without it. */
        async function isDeleted(script, message) {
            const isSaved = await savedAfter(script, function () { return kit.deleteMessage(messages().indexOf(message)); });
            return isSaved && messages().indexOf(message) < 0;
        }

        return { actions: { fixVoiceNote: fixVoiceNote, deleteVoiceNote: deleteVoiceNote }, replyTo: replyTo, tap: tap };
    };
})();
