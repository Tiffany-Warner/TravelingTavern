// TravelingTavern bridge part for a character's own picture (the character form → Picture → Generate a picture). Injected by
// the app after picture-maker.js, which asks for it, and before pictures.js, which calls the factory below: a picture for a
// character and one in the chat are never made at the same time.
//
// Nothing of the chat goes along, and no portrait. Nothing is saved in SillyTavern: the app takes the picture in pieces,
// tells when it has it, and then it is gone here. Only full SillyTavern's own setup saves its picture itself.
//
// Descriptions, pictures, paths and what a service said are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const MAX_DESCRIPTION = 2000;
    const READ_LIMIT_MS = 60000;
    /** What one answer to the app can carry, in Base64: whole groups of four, so that each piece can be read alone. */
    const PIECE_LENGTH = 256 * 1024;

    /** [host]: `{ onlyOne, changed }` of pictures.js: begins something unless a picture is made, and tells that this changed. */
    window.__ttPictureOwn = function (kit, maker, host) {
        const requests = window.__ttPictureRequest;

        /** The picture that is made: `{ id, profile, shows, style, controller, isAsked }`. */
        let order = null;
        /** The one that the app hasn't taken yet: `{ id, data }`, in Base64. */
        let made = null;
        /** The last one the user stopped, which may not have begun yet. */
        let stoppedId = null;

        /**
         * Makes one picture that shows [wish]`.shows`, in the art style `style`, with picture profile `profileId`. Answers one `ownPicture`
         * tagged [requestId] at its end: ok with the number of `pieces` to take with [ownPicturePiece], or `error`: `making`
         * (another picture is made), `failed` (nothing was sent), or a problem's kind with what belongs to it. None after [stopOwnPicture].
         */
        function makeOwnPicture(requestId, wish) {
            host.onlyOne(function () { return begin(requestId, wish || {}); }).then(function (error) {
                if (error) answer(requestId, { error: error });
            });
        }

        async function begin(requestId, wish) {
            const profiles = kit.pictureProfiles();
            const profile = profiles.find(wish.profileId);
            const shows = typeof wish.shows === 'string' ? wish.shows.trim() : '';
            if (!shows || shows.length > MAX_DESCRIPTION || !profile || !await profiles.isSupported()) return 'failed';
            if (stoppedId === requestId) return null;
            made = null;
            order = {
                id: requestId, shows: shows, style: typeof wish.style === 'string' ? wish.style.trim() : '',
                profile: Object.assign({}, profile, { shape: 'tall' }), controller: new AbortController(), isAsked: false,
            };
            run(order);
            return null;
        }

        async function run(mine) {
            const isWanted = function () { return order === mine; };
            host.changed();
            let result;
            try {
                result = await kit.whileAsking(async function () {
                    return take(await maker.make({
                        profile: mine.profile, portrait: null, controller: mine.controller, isWanted: isWanted,
                        prompt: requests.picturePrompt({ kind: 'other', shows: mine.shows, hasPortrait: false, style: mine.style }),
                        onAsked: function () { mine.isAsked = true; },
                    }));
                });
            } catch (e) {
                kit.postError('Own picture not made: ' + (e && e.name));
                result = { error: mine.isAsked ? 'unknown' : 'failed' };
            }
            if (!isWanted()) return;
            order = null;
            if (result.data) made = { id: mine.id, data: result.data };
            answer(mine.id, result.data ? { ok: true, pieces: Math.ceil(result.data.length / PIECE_LENGTH) } : result);
            host.changed();
        }

        /** [result] of the maker as `{ data }`, the picture in Base64, or what the app is told. */
        async function take(result) {
            if (!result) return {};
            if (result.isStopped) return { error: 'stopped' };
            if (result.problem) return Object.assign({ error: result.problem.kind }, result.problem);
            return { data: await window.__ttBase64Of(result.picture || await maker.toKeep(await read(result.path))) };
        }

        /** The picture that full SillyTavern's setup has saved at [path]. */
        function read(path) {
            return window.__ttLimited(READ_LIMIT_MS, new AbortController(), async function (signal) {
                const response = await fetch(path, { signal: signal });
                if (!response.ok) throw new Error('No picture');
                return response.blob();
            });
        }

        function answer(requestId, about) {
            kit.post('ownPicture', {
                requestId: requestId, ok: about.ok === true, pieces: about.pieces || 0, error: about.error || null,
                words: about.words || null, isMute: about.isMute === true, isLate: about.isLate === true,
            });
        }

        /** Piece number [index] of the picture [requestId], in Base64; null when there is none. It stays until [stopOwnPicture], so a lost piece can be asked for again. */
        function ownPicturePiece(requestId, index) {
            if (!made || made.id !== requestId) return null;
            const from = index * PIECE_LENGTH;
            return made.data.slice(from, from + PIECE_LENGTH) || null;
        }

        /** Ends picture [requestId], or frees it when the app has it or won't take it. True when a service had been asked and hadn't answered. */
        function stopOwnPicture(requestId) {
            stoppedId = requestId;
            const mine = order && order.id === requestId ? order : null;
            if (mine) order = null;
            if (made && made.id === requestId) made = null;
            if (mine) mine.controller.abort();
            host.changed();
            return !!mine && mine.isAsked;
        }

        return {
            actions: { makeOwnPicture: makeOwnPicture, ownPicturePiece: ownPicturePiece, stopOwnPicture: stopOwnPicture },
            isMaking: function () { return order !== null; },
            /** A page reload now would lose a picture. */
            wouldBeLost: function () { return order !== null || made !== null; },
        };
    };
})();
