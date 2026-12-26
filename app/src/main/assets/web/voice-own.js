// TravelingTavern bridge part for the user's own voice notes, used by voice.js, which comes after it and hands it what
// they share. SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// The app records and turns the recording into text. Then the recording is saved as a file in SillyTavern, the text is
// sent the way SillyTavern's own Send button does it, and the new message gets the mark that makes it a voice note. The
// reply goes through scene.js's path, for its hidden notes. The model only ever gets the text.
//
// Texts and paths are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /**
     * SillyTavern would run words that start with a slash as a command. This sign, which nobody sees, keeps them words:
     * it is in front of them in SillyTavern's message box, and taken off the message before it is drawn or asked about.
     */
    const NO_COMMAND = '\u200b';

    /** How long a note waits for something else to end, such as a memory being saved: once before its upload, once after. */
    const FREE_LIMIT_MS = 15000;
    const UPLOAD_LIMIT_MS = 60000;
    /** How long SillyTavern may take to make a message of the text: it asks its server for a sign of life first. */
    const SEND_LIMIT_MS = 30000;
    const POLL_MS = 300;
    /** SillyTavern puts the message in the chat and saves it 100 ms later: often enough to mark it in between. */
    const TAKE_POLL_MS = 25;
    /** SillyTavern saves a second after a message was deleted. */
    const DELETE_SAVE_START_MS = 1500;
    const DELETE_SAVE_LIMIT_MS = 60000;

    /**
     * [shared], from voice.js: `{ upload, deleteFile, onSent, onReplyOver, isSetUp, isFree, marksOf, bytesOf, isAbout, isSameChat }`.
     */
    window.__ttOwnVoiceNotes = function (kit, shared) {
        const S = window.__ttSelectors;
        const V = S.voice;
        const M = S.message;

        /** The recording the app is handing over: `{ requestId, pieces }`, or null. */
        let recording = null;
        /**
         * The note being sent, until its message is in the chat, or null: `{ requestId, chat, text, blob, about, path,
         * count, reply, isCancelled, isTaken, isSent, onSent, stop }`. From the press on it has its `reply` (scene.js), the
         * chat's number of messages then, `count`, and `onSent`, called once its message is sent. `isTaken`: the message
         * is in the chat and has its mark.
         */
        let sending = null;

        function messages() {
            const ctx = kit.context();
            return (ctx && ctx[S.context.chat]) || [];
        }

        function pause(ms) {
            return new Promise(function (resolve) { setTimeout(resolve, ms); });
        }

        function answer(requestId, error) {
            kit.post('voiceNoteResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
        }

        /** Adds piece number [index] (from 0) of recording [requestId], Base64-encoded; the first one begins it. True once it is kept. */
        function voiceNotePiece(requestId, index, base64) {
            if (index === 0) recording = { requestId: requestId, pieces: [] };
            if (!recording || recording.requestId !== requestId || recording.pieces.length !== index) return false;
            const bytes = shared.bytesOf(base64);
            if (bytes) recording.pieces.push(bytes);
            else recording = null;
            return bytes !== null;
        }

        /** The pieces of the recording handed over as [requestId], which the page then forgets; none when it isn't there. */
        function takeRecording(requestId) {
            if (!recording || recording.requestId !== requestId) return [];
            const pieces = recording.pieces;
            recording = null;
            return pieces;
        }

        /**
         * Sends [text] with the recording handed over as [requestId] in character [characterId]'s chat [chatFile]; [about]
         * the recording: `{ seconds, wave }`. Answers `voiceNoteResult` tagged [requestId] once the message is in the chat,
         * or with why nothing was sent and nothing is left of it: `stale` (another chat is open), `loading`, `busy`, `notConnected`,
         * `cancelled` or `failed`.
         */
        function sendVoiceNote(requestId, characterId, chatFile, text, about) {
            const pieces = takeRecording(requestId);
            const words = String(text == null ? '' : text).trim();
            if (sending !== null || !words || pieces.length === 0 || !shared.isAbout(about)) {
                answer(requestId, sending !== null ? 'busy' : 'failed');
                return;
            }
            const mine = sending = {
                requestId: requestId, chat: { characterId: characterId, chatFile: chatFile }, text: words,
                blob: new Blob(pieces, { type: V.audioType }), about: { seconds: about.seconds, wave: about.wave.slice() },
                path: null, count: 0, reply: null, isCancelled: false, isTaken: false, isSent: false, onSent: null, stop: new AbortController(),
            };
            send(mine).catch(function (e) {
                if (!mine.isCancelled) kit.postError('Voice note not sent: ' + (e && e.name));
                return 'failed';
            }).then(function (error) {
                if (sending === mine) sending = null;
                if (!mine.isTaken && mine.path) shared.deleteFile(mine.path);
                answer(requestId, mine.isTaken ? null : mine.isCancelled ? 'cancelled' : error);
            });
        }

        /** Null once the message is in the chat, else why it isn't. */
        async function send(mine) {
            const script = await kit.scriptModule();
            // Asked before the upload too, so a note that can't be sent doesn't cost one.
            const early = await refusal(mine, script);
            if (early !== null) return early;
            mine.path = await shared.upload(mine.blob, mine.stop, UPLOAD_LIMIT_MS);
            const late = await refusal(mine, script);
            return late !== null ? late : press(mine, script);
        }

        /**
         * Why nothing can be sent now, or null. Waits a little while something else is at work in the chat.
         * [refusesReply] comes first: it makes the app offer Refresh when a save never ends.
         */
        async function refusal(mine, script) {
            const until = Date.now() + FREE_LIMIT_MS;
            for (;;) {
                if (mine.isCancelled) return 'cancelled';
                if (kit.chatLoadFailed()) return 'notLoaded';
                const error = kit.chatIncomplete() ? 'loading' : kit.refusesReply(kit.context()) || kit.chatLoading() || !shared.isFree(script) ? 'busy' : kit.replies().refusal(mine.chat);
                if ((error !== 'busy' && error !== 'loading') || Date.now() >= until) return error;
                await pause(POLL_MS);
            }
        }

        /**
         * Presses SillyTavern's Send with the text, right after [refusal] said yes: nothing waits in between. Then waits
         * for the message to be in the chat; the reply goes on by itself. Called off when that takes too long, unless
         * SillyTavern is making a message of the text already.
         */
        async function press(mine, script) {
            mine.count = messages().length;
            const sent = new Promise(function (resolve) { mine.onSent = resolve; });
            const text = (mine.text.startsWith('/') ? NO_COMMAND : '') + mine.text;
            mine.reply = kit.replies().answer(text, shared.isSetUp(), function () { return script[V.send](); });
            const over = mine.reply.done.then(function () {
                if (mine.isTaken) shared.onReplyOver(mine.path);
                return true;
            });
            const until = Date.now() + SEND_LIMIT_MS;
            let isOver = false;
            while (!mine.isSent && !isOver && !mine.isCancelled) {
                if (Date.now() >= until && mine.reply.callOff()) return 'failed';
                // Before SillyTavern's save of the message, the mark is in that save already.
                if (!script[S.isChatSaving]) take(mine, messages().length - 1);
                // At once when it is sent: the app has to know before the reply can be refused.
                isOver = await Promise.race([over, sent, pause(mine.isTaken ? POLL_MS : TAKE_POLL_MS).then(function () { return false; })]);
            }
            return mine.isTaken ? null : 'failed';
        }

        /** The user doesn't want note [requestId] sent anymore. It is too late once its message is on its way into the chat. */
        function cancelVoiceNote(requestId) {
            if (recording && recording.requestId === requestId) recording = null;
            const mine = sending;
            if (!mine || mine.requestId !== requestId || mine.isCancelled) return;
            if (mine.reply && !mine.reply.callOff()) return;
            mine.isCancelled = true;
            mine.stop.abort();
        }

        /** Message [id], not drawn yet, becomes a voice note if it is the one of [mine]. True once it is. */
        function take(mine, id) {
            const message = messages()[id];
            if (mine.isTaken) return true;
            if (!mine.reply || mine.isCancelled || !message || !message[M.isUser]) return false;
            if (id < mine.count || id !== messages().length - 1 || !shared.isSameChat(kit.openChat(), mine.chat)) return false;
            message[M.text] = String(message[M.text]).replace(NO_COMMAND, '');
            mine.isTaken = true;
            shared.onSent(message, Object.assign({ blob: mine.blob, path: mine.path }, mine.about));
            return true;
        }

        /** SillyTavern has sent message [id] and tried to save it. */
        function onMessageSent(id) {
            const mine = sending;
            if (!mine || !take(mine, Number(id))) return;
            mine.isSent = true;
            mine.onSent(false);
        }

        // ---- Deleting

        /** Another chat has this message too: this one is a branch or checkpoint, or one was made from here on. */
        function isInAnotherChat(id) {
            const metadata = kit.context()[S.context.chatMetadata];
            return !!(metadata && metadata[V.mainChat]) || messages().slice(id).some(function (message) {
                const extra = (message && message[M.extra]) || {};
                return (Array.isArray(extra[V.branches]) && extra[V.branches].length > 0) || !!extra[V.checkpoint];
            });
        }

        /**
         * Message [id] is about to be deleted. The returned function, called after that, deletes its audio files once
         * the chat was saved without it; null when there is nothing to do. A file that another message or chat uses stays,
         * and so does one whose chat couldn't be saved.
         */
        function beforeDelete(id) {
            const message = messages()[id];
            const paths = Array.from(new Set(shared.marksOf(message).map(function (mark) { return mark.path; }).filter(Boolean)));
            if (paths.length === 0 || isInAnotherChat(id)) return null;
            const watch = kit.watchUpload(S.api.chatSaves[0], DELETE_SAVE_LIMIT_MS);
            return async function () {
                const script = await kit.scriptModule();
                const left = messages();
                if (!watch || left.length === 0 || left.indexOf(message) >= 0) return;
                const used = left.flatMap(shared.marksOf).map(function (mark) { return mark.path; });
                await pause(DELETE_SAVE_START_MS);
                const until = Date.now() + DELETE_SAVE_LIMIT_MS;
                while (!shared.isFree(script) && Date.now() < until) await pause(POLL_MS);
                if (!await watch.uploaded()) {
                    kit.postError('Voice note file kept: the chat was not saved');
                    return;
                }
                paths.filter(function (path) { return used.indexOf(path) < 0; }).forEach(shared.deleteFile);
            };
        }

        return {
            actions: { voiceNotePiece: voiceNotePiece, sendVoiceNote: sendVoiceNote, cancelVoiceNote: cancelVoiceNote },
            takeRecording: takeRecording,
            onMessageSent: onMessageSent,
            beforeDelete: beforeDelete,
        };
    };
})();
