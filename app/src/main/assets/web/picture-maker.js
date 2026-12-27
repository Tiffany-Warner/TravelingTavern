// TravelingTavern bridge part for pictures: asks for one, once, and reads the answer. The same for a picture in the chat
// (pictures.js) and for a character's own (picture-own.js). Injected by the app after picture-request.js, which has the
// request itself. SillyTavern's names come only from window.__ttSelectors.
//
// Nothing is ever sent again by itself. Prompts, pictures and what a service said are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const REACH_LIMIT_MS = 10000;
    const PICTURE_LIMIT_MS = 300000;
    /** What is set up in full SillyTavern can be the user's own computer, which takes longer. */
    const SETUP_LIMIT_MS = 900000;
    const PICTURE_SIDE = 2048;
    const JPEG_QUALITY = 0.9;

    /** [routes]: what picture-routes.js returns. */
    window.__ttPictureMaker = function (kit, routes) {
        const S = window.__ttSelectors;
        const P = S.pictures;
        const requests = window.__ttPictureRequest;

        /** [blob], a picture, as a JPEG of at most [side] pixels on its long side. */
        async function scaled(blob, side) {
            const image = await createImageBitmap(blob);
            try {
                const scale = Math.min(1, side / Math.max(image.width, image.height));
                const canvas = document.createElement('canvas');
                canvas.width = Math.max(1, Math.round(image.width * scale));
                canvas.height = Math.max(1, Math.round(image.height * scale));
                const pen = canvas.getContext('2d');
                // JPEG has no see-through parts: without this they turn black.
                pen.fillStyle = '#ffffff';
                pen.fillRect(0, 0, canvas.width, canvas.height);
                pen.drawImage(image, 0, 0, canvas.width, canvas.height);
                const jpeg = await new Promise(function (resolve) { canvas.toBlob(resolve, 'image/jpeg', JPEG_QUALITY); });
                if (!jpeg) throw new Error('No picture');
                return jpeg;
            } finally {
                image.close();
            }
        }

        /** SillyTavern answers now. Without it a request that never left the phone couldn't be told from one that was lost on the way. */
        async function isReachable() {
            try {
                await window.__ttLimited(REACH_LIMIT_MS, new AbortController(), function (signal) {
                    return fetch(P.versionPath, { signal: signal, cache: 'no-store' });
                });
                return true;
            } catch (e) {
                return false;
            }
        }

        function isFullSetup(profile) {
            return profile.service === S.pictureServices.fullSetup;
        }

        /**
         * Asks for one picture, once. [order]: `{ profile, prompt, portrait, controller, isWanted, onAsked }`: the picture profile, the
         * text, a `data:` URL or null, what ends it, whether the user still wants it, and what to call right before it is sent.
         * Answers `{ picture }`, a JPEG to keep; `{ path }`, a file that SillyTavern has saved already; `{ problem }`, `{ kind }` with what
         * belongs to it, `notAsked` and `notSetUp` when nobody was asked; `{ isStopped }`, by SillyTavern's own Stop; or null once
         * nobody wants it.
         */
        async function make(order) {
            const isSetup = isFullSetup(order.profile);
            const byChatRoute = !isSetup && await kit.pictureProfiles().asksByChatRoute();
            const isThere = await isReachable();
            if (!order.isWanted()) return null;
            if (!isThere) return { problem: { kind: 'notAsked' } };
            order.onAsked();
            const answer = isSetup ? await askFullSetup(order) : await askService(order, byChatRoute);
            return order.isWanted() ? answer : null;
        }

        /** Has SillyTavern make the picture with what is set up there. */
        async function askFullSetup(order) {
            let answer;
            try {
                answer = await window.__ttLimited(SETUP_LIMIT_MS, order.controller, function (signal) { return routes.askSetup(order.prompt, signal); });
            } catch (e) {
                answer = { isLost: true };
            }
            if (answer.path) return { path: answer.path };
            if (answer.isStopped) return { isStopped: true };
            if (answer.isNotSetUp) return { problem: { kind: 'notSetUp' } };
            if (answer.isLost) return { problem: { kind: 'unknown', isLate: order.controller.signal.aborted } };
            return { problem: { kind: 'refused', words: answer.words, isMute: answer.isMute === true } };
        }

        async function askService(order, byChatRoute) {
            const request = requests.requestFor(order.profile, order.prompt, order.portrait, byChatRoute);
            let answer;
            try {
                answer = await window.__ttLimited(PICTURE_LIMIT_MS, order.controller, async function (signal) {
                    return requests.readAnswer(await kit.postJson(kit.context(), request.path, request.body, signal), request.path);
                });
            } catch (e) {
                const isLate = order.controller.signal.aborted;
                // The session lease says so when it kept the request from being sent.
                return { problem: !isLate && P.notSent.test(String(e && e.message)) ? { kind: 'notAsked' } : { kind: 'unknown', isLate: isLate } };
            }
            if (answer.isLost) return { problem: { kind: 'unknown', isLate: false } };
            const picture = answer.picture ? await pictureIn(answer.picture) : null;
            return picture ? { picture: picture } : { problem: { kind: 'refused', words: answer.words || null, isMute: answer.isMute === true } };
        }

        /** The `data:` [url] as a JPEG to keep; null when it isn't a picture. */
        async function pictureIn(url) {
            try {
                const text = atob(url.slice(url.indexOf(',') + 1));
                const bytes = new Uint8Array(text.length);
                for (let i = 0; i < bytes.length; i++) bytes[i] = text.charCodeAt(i);
                return await toKeep(new Blob([bytes], { type: url.slice(5, url.indexOf(';')) }));
            } catch (e) {
                kit.postError('Picture not read: ' + (e && e.name));
                return null;
            }
        }

        /** [blob], a picture, as the JPEG that is kept. */
        function toKeep(blob) {
            return scaled(blob, PICTURE_SIDE);
        }

        return { make: make, scaled: scaled, toKeep: toKeep };
    };
})();
