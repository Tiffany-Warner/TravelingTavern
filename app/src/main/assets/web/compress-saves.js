/**
 * Compresses SillyTavern's own chat saves on their way out (gzip, `Content-Encoding`), so a long chat's save is about
 * a fifth of the size on mobile data. It changes only how a save travels, never what is in it. Runs at document start,
 * before session-lease.js: the lease takes this `fetch` as its way out, so it still sees and checks the plain save, and
 * only what it lets go is compressed. The text is never read, changed or logged. Any trouble sends the save as it was.
 */
(function () {
    'use strict';

    const SAVE_PATHS = ['/api/chats/save', '/api/chats/group/save'];
    /** A smaller save isn't worth it. */
    const MIN_BYTES = 32 * 1024;
    /** Compressing that takes longer than this is given up, and the save goes out plain. */
    const COMPRESS_MAX_MS = 5000;
    /** The answer of a server that doesn't take compressed requests. It has written nothing then. */
    const UNSUPPORTED_MEDIA_TYPE = 415;
    /** How long a save waits at most for the answer to the one before it: on a dead connection that never comes. */
    const ANSWER_WAIT_MS = 10000;
    /** How many saves [askedAt] remembers. */
    const SAVES_KEPT = 20;

    try {
        install();
    } catch (e) {
        // `fetch` is replaced last, so the page is as it would be without this script.
    }

    function install() {
        if (window.top !== window || window.__ttCompressSaves) return;
        if (typeof CompressionStream !== 'function') return;
        const send = window.fetch.bind(window);

        /** Whether the server takes compressed saves: null until it answered one. */
        let takesCompressed = null;
        /**
         * The lease wraps this `fetch` and sends one chat's saves one after the other. It doesn't while the user has
         * turned protection off.
         */
        let isLeaseOn = false;
        /** Saves that haven't left yet, or hold up the ones after them. */
        let waiting = 0;
        /** Resolves when the save asked for last lets the next one go. */
        let last = Promise.resolve();
        /** How many saves have left. */
        let sent = 0;
        /** When the latest saves were asked for and when they left, oldest first. */
        const times = [];

        /** Sends a chat save now, as `fetch` does. */
        function sendSave(input, init, askedAt) {
            sent++;
            times.push({ askedAt: askedAt, sentAt: performance.now() });
            if (times.length > SAVES_KEPT) times.shift();
            return send(input, init);
        }

        /**
         * Sends a save after the ones asked for before it, compressed when [text] is given. The next one may leave
         * right after it. Only without the lease, and until the server has taken a compressed save, the next one waits
         * for its answer, for a while: a refused save is sent again, and would put the older chat over a newer one that
         * went ahead. If one did, the refusal is the answer, and SillyTavern says that the save failed. With the lease
         * nothing may wait that long: it has checked already that this page may still save.
         */
        async function sendInTurn(input, init, text) {
            const askedAt = performance.now();
            const signal = init ? init.signal : null;
            const before = last;
            let release;
            last = new Promise(function (resolve) { release = resolve; });
            waiting++;
            let isWaiting = true;
            let answerTimer = null;
            function letNextGo() {
                if (!isWaiting) return;
                isWaiting = false;
                waiting--;
                // An aborted save may end before its turn: the next one still waits for the ones before.
                release(before);
            }
            try {
                await orAbort(before, signal);
                const packed = text && takesCompressed !== false ? await orAbort(compressed(init, text), signal) : null;
                const answer = sendSave(input, packed || init, askedAt);
                const mine = sent;
                if (!packed || takesCompressed || isLeaseOn) letNextGo();
                else answerTimer = setTimeout(letNextGo, ANSWER_WAIT_MS);
                const response = await answer;
                if (!packed) return response;
                if (response.status === UNSUPPORTED_MEDIA_TYPE) {
                    takesCompressed = false;
                    return isLeaseOn || sent === mine ? sendSave(input, init, askedAt) : response;
                }
                if (response.ok) takesCompressed = true;
                return response;
            } finally {
                clearTimeout(answerTimer);
                letNextGo();
            }
        }

        window.__ttCompressSaves = Object.freeze({
            /**
             * When the page asked for the chat save that left at [startTime] (its resource entry's): compressing and
             * waiting for its turn put a moment between the two.
             */
            askedAt: function (startTime) {
                for (let i = times.length - 1; i >= 0; i--) {
                    if (times[i].sentAt <= startTime) return times[i].askedAt;
                }
                return startTime;
            }
        });

        const saveCompressed = function fetch(input, init) {
            let isSave = false;
            let text = null;
            try {
                isSave = isChatSave(input, init);
                text = isSave && takesCompressed !== false ? largeText(init) : null;
            } catch (e) {
                text = null;
            }
            if (!isSave) return send(input, init);
            return text || waiting > 0 ? sendInTurn(input, init, text) : sendSave(input, init, performance.now());
        };
        // Right after the start-up script, so before any code of the page: the lease is in the same script.
        queueMicrotask(function () { isLeaseOn = window.fetch !== saveCompressed; });
        window.fetch = saveCompressed;
    }

    /** A chat save to the page's own server, whatever its body. */
    function isChatSave(input, init) {
        const isRequest = typeof Request === 'function' && input instanceof Request;
        const method = (init && init.method) || (isRequest ? input.method : 'GET');
        if (String(method).toUpperCase() !== 'POST') return false;
        const url = new URL(isRequest ? input.url : String(input), document.baseURI);
        return url.origin === location.origin && SAVE_PATHS.indexOf(url.pathname) >= 0;
    }

    /** The body as a blob when it is text, large enough and not compressed already, or null. */
    function largeText(init) {
        if (!init || typeof init.body !== 'string') return null;
        if (new Headers(init.headers).has('Content-Encoding')) return null;
        const text = new Blob([init.body]);
        return text.size >= MIN_BYTES ? text : null;
    }

    /** [init] with [text] compressed as its body and everything else as it is, or null when that fails or takes too long. */
    async function compressed(init, text) {
        let timer = null;
        try {
            const body = await Promise.race([
                new Response(text.stream().pipeThrough(new CompressionStream('gzip'))).arrayBuffer(),
                new Promise(function (resolve) { timer = setTimeout(resolve, COMPRESS_MAX_MS, null); })
            ]);
            if (!body) return null;
            const headers = new Headers(init.headers);
            headers.set('Content-Encoding', 'gzip');
            return Object.assign({}, init, { headers: headers, body: body });
        } catch (e) {
            return null;
        } finally {
            clearTimeout(timer);
        }
    }

    /** [promise], or a rejection as `fetch`'s own as soon as [signal] is aborted. */
    function orAbort(promise, signal) {
        if (!signal) return promise;
        return new Promise(function (resolve, reject) {
            function onAbort() {
                reject(signal.reason || new DOMException('The user aborted a request.', 'AbortError'));
            }
            if (signal.aborted) {
                onAbort();
                return;
            }
            signal.addEventListener('abort', onAbort, { once: true });
            promise.then(resolve, reject).finally(function () { signal.removeEventListener('abort', onAbort); });
        });
    }
})();
