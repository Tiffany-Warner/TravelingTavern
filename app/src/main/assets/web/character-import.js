// TravelingTavern bridge part for importing a character card (Characters → +). Injected by the app before
// bridge.js, which calls the factory below once with its kit and adds the returned actions to
// window.__ttBridge. SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// The app hands over the file in pieces (`startImport`, `importPiece`), then `sendImport` posts it once to
// SillyTavern's own import route, which always adds a character under a free file name. It never repeats a
// request. After a lost answer the app compares `requestCharacterIds` from before and after, and calls
// `finishImport` for what turned out to be new.
//
// Presets (presets.js), lorebooks (lorebook-import.js) and expression pictures (expressions.js) take a file that was
// handed over the same way through `handedFile`.
//
// Nothing about the file is ever logged or posted: not its name, its content or SillyTavern's error text.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const I = S.characterImport;
        /** The import has landed by then: a list that takes longer arrives by itself. */
        const LIST_LIMIT_MS = 10000;

        /** The one import: `{ id, type, pieces, size, controller }`, or null. A new one replaces it. */
        let current = null;

        function isCurrent(requestId) {
            return current !== null && current.id === requestId;
        }

        /** Stops import [requestId]'s request, if it was sent, and frees its pieces. */
        function cancelImport(requestId) {
            if (!isCurrent(requestId)) return;
            const file = current;
            current = null;
            file.pieces = [];
            file.controller.abort();
        }

        /** Makes room for a file of [type] (`png`, `json`, …). */
        function startImport(requestId, type) {
            if (current) cancelImport(current.id);
            current = { id: requestId, type: String(type), pieces: [], size: 0, controller: new AbortController() };
        }

        /**
         * Adds piece number [index] (from 0), Base64-encoded. True once it is kept; anything else (another
         * import, a piece out of order or damaged) ends this import and answers false.
         */
        function importPiece(requestId, index, base64) {
            if (!isCurrent(requestId)) return false;
            try {
                if (index !== current.pieces.length) throw new Error('Out of order');
                const piece = Uint8Array.from(atob(base64), function (c) { return c.charCodeAt(0); });
                current.pieces.push(piece);
                current.size += piece.length;
                return true;
            } catch (e) {
                cancelImport(requestId);
                return false;
            }
        }

        /**
         * Sends the file, [size] bytes long, once. Answers `importResult` tagged [requestId], with the new
         * character's `avatar`, or an error: `incomplete` (nothing sent: pieces are missing), `busy` (nothing
         * sent: a reply is being written), `noCharacter` (SillyTavern found none in the file) or `noAnswer`
         * (sent, and it isn't known what became of it).
         */
        function sendImport(requestId, size) {
            Promise.resolve()
                .then(function () { return send(requestId, size); })
                .catch(function () { return { ok: false, error: 'noAnswer' }; })
                .then(function (result) {
                    if (isCurrent(requestId)) current = null;
                    kit.post('importResult', Object.assign({ requestId: requestId }, result));
                });
        }

        async function send(requestId, size) {
            const ctx = kit.context();
            const complete = isCurrent(requestId) && current.size === size && !!ctx;
            if (!complete || kit.replyRunning(ctx)) {
                cancelImport(requestId);
                return { ok: false, error: complete ? 'busy' : 'incomplete' };
            }
            const file = current;
            const form = new FormData();
            form.append(I.file, new File(file.pieces, I.fileName + file.type));
            form.append(I.type, file.type);
            form.append(I.userName, String(ctx[I.userNameFrom] || ''));
            file.pieces = [];
            const response = await fetch(I.path, {
                method: 'POST', body: form, cache: 'no-cache', signal: file.controller.signal,
                headers: ctx[S.context.getRequestHeaders]({ [I.withoutContentType]: true }),
            });
            if (response.status === 400) return { ok: false, error: 'noCharacter' };
            if (!response.ok) return { ok: false, error: 'noAnswer' };
            const answer = await response.json();
            const name = answer[I.answerName];
            if (typeof name !== 'string' || !name) return { ok: false, error: answer[I.answerError] ? 'noCharacter' : 'noAnswer' };
            const avatar = name + I.avatarEnd;
            await finish(ctx, [avatar]);
            return { ok: true, avatar: avatar };
        }

        /**
         * Makes [avatars], cards that were just imported, safe to open in a page nobody sees, then reads
         * SillyTavern's character list again. Never throws: the characters exist either way. [late]: long after
         * the import, so the user may have opened them elsewhere and allowed their scripts.
         */
        async function finish(ctx, avatars, late) {
            const attempt = function (action, what) {
                try { action(); } catch (e) { kit.postError('Import: ' + what + ' failed'); }
            };
            // Late, only for a character whose scripts nobody was asked about yet. Else only when it is surely the imported one.
            const unanswered = late ? avatars.filter(function (avatar) { return !wasAskedAboutScripts(ctx, avatar); }) : avatars;
            if (late || avatars.length === 1) attempt(function () { unanswered.forEach(function (avatar) { disallowScripts(ctx, avatar); }); }, 'keeping scripts off');
            attempt(function () { avatars.forEach(function (avatar) { silencePopups(ctx, avatar); }); }, 'turning off the questions');
            await Promise.race([
                kit.refreshCharacters().catch(function () { /* the app reads the list again later */ }),
                new Promise(function (resolve) { setTimeout(resolve, LIST_LIMIT_MS); }),
            ]);
        }

        /** SillyTavern then counts its questions about the card's lorebook and scripts as asked. */
        function silencePopups(ctx, avatar) {
            I.askedKeys.forEach(function (key) { ctx[I.accountStorage].setItem(key + avatar, 'true'); });
        }

        /** Whether SillyTavern has asked about [avatar]'s scripts. A key that can't be read counts as asked. */
        function wasAskedAboutScripts(ctx, avatar) {
            try { return !!ctx[I.accountStorage].getItem(I.scriptsAskedKey + avatar); } catch (e) { return true; }
        }

        /** Takes [avatar] off SillyTavern's list of characters whose scripts may run: a deleted one can have left its file name there. */
        function disallowScripts(ctx, avatar) {
            const allowed = (ctx[S.context.extensionSettings] || {})[I.allowedScripts];
            const index = Array.isArray(allowed) ? allowed.indexOf(avatar) : -1;
            if (index < 0) return;
            allowed.splice(index, 1);
            ctx[S.context.saveSettingsDebounced]();
        }

        /**
         * Answers `characterIds` tagged [requestId]: the characters on the server now. Not from the page's
         * own list, which stays as it was when a read fails.
         */
        function requestCharacterIds(requestId) {
            Promise.resolve()
                .then(async function () {
                    const response = await kit.postJson(kit.context(), I.listPath, {});
                    const list = response.ok ? await response.json() : null;
                    if (!Array.isArray(list)) throw new Error('No list');
                    const ids = list.map(function (c) { return c && c[S.character.id]; }).filter(Boolean);
                    kit.post('characterIds', { requestId: requestId, ok: true, ids: ids });
                })
                .catch(function () { kit.post('characterIds', { requestId: requestId, ok: false }); });
        }

        /** For [avatars] whose import answer got lost: what [sendImport] does after a success. [late] as in [finish]. Answers `importResult` too. */
        function finishImport(requestId, avatars, late) {
            Promise.resolve()
                .then(function () { return finish(kit.context(), avatars, late === true); })
                .catch(function () { /* finish reports its own errors */ })
                .then(function () { kit.post('importResult', { requestId: requestId, ok: true }); });
        }

        /**
         * File [requestId] for another part, once all its [size] bytes are here: `{ text, signal }`, the signal
         * for its request, which [cancelImport] stops. Null, and the file is gone, when pieces are missing.
         */
        async function takeText(requestId, size) {
            if (!isCurrent(requestId) || current.size !== size) {
                cancelImport(requestId);
                return null;
            }
            const file = current;
            const pieces = new Blob(file.pieces);
            file.pieces = [];
            return { text: (await pieces.text()).replace(/^\uFEFF/, ''), signal: file.controller.signal };
        }

        /** Like [takeText], as it is: `{ content, type, controller }`, the controller of its request. */
        function takeFile(requestId, size) {
            if (!isCurrent(requestId) || current.size !== size) {
                cancelImport(requestId);
                return null;
            }
            const file = current;
            const content = new Blob(file.pieces);
            file.pieces = [];
            return { content: content, type: file.type, controller: file.controller };
        }

        return {
            handedFile: { takeText: takeText, takeFile: takeFile, free: cancelImport },
            actions: {
                startImport: startImport, importPiece: importPiece, sendImport: sendImport, cancelImport: cancelImport,
                requestCharacterIds: requestCharacterIds, finishImport: finishImport,
            },
        };
    });
})();
