// TravelingTavern bridge part that keeps the user's place in a chat. When the app comes back it compares the chat's file on
// the server with the chat in the page, so that one nobody has changed is left as it is. When the open chat is read again after
// all, or the whole page was loaded again, the chat goes back to the message that was being read: SillyTavern itself always goes
// to its end. It also stays there when full SillyTavern opens or closes, where messages are wider or narrower. Injected by the
// app before bridge.js, which calls the factory below once with its kit. SillyTavern's names come only from window.__ttSelectors.
//
// It only reads the chat and scrolls it. A place holds a message's number and send date, never its text.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** This close to its end the chat counts as being at its end, as in bridge.js. */
    const AT_END_PX = 80;
    /** SillyTavern scrolls to the end of a chat it has drawn, and once more when its pictures are there, a second later at most. */
    const HOLD_MS = 1500;
    /** A new height of the chat so shortly before full SillyTavern opens or closes belongs to that. */
    const RESIZE_MS = 1000;
    /** The app is told of the place once the chat has stood still for so long. */
    const REPORT_DELAY_MS = 300;
    /** So many messages are drawn above the one that was read, at least; SillyTavern draws only the newest ones by itself. */
    const DRAWN_ABOVE = 20;
    /** How often the chat's file is asked for, how long all tries together may take, and the wait between two. */
    const COMPARE_TRIES = 3;
    const COMPARE_MAX_MS = 60000;
    const COMPARE_RETRY_MS = 2000;

    (window.__ttBridgeParts = window.__ttBridgeParts || []).push(function (kit) {
        const S = window.__ttSelectors;
        const C = S.chatScreen;
        const M = S.message;

        /** The place the chat is being kept at, until SillyTavern has stopped scrolling or the user takes over; null: none. */
        let held = null;
        /** The app has opened its chat in this page, so places are reported. Before that the chat stands where SillyTavern put it. */
        let isReporting = false;
        let reportTimer = null;
        let lastReport = null;
        /** The chat's height, and by how much (less than 0: taller) and when it last got shorter, as its ResizeObserver told. */
        let height = 0;
        let shorter = { by: 0, at: -Infinity };
        /** Where the chat stood as full SillyTavern opened, until the user moves it there: `{ place, state }`; null: none. */
        let visit = null;

        function chat() {
            return document.querySelector(S.dom.chat);
        }

        function messages() {
            return kit.context()[S.context.chat] || [];
        }

        function drawn(id) {
            return document.querySelector(S.dom.chat + ' ' + C.message + '[' + C.messageIdAttr + '="' + id + '"]');
        }

        function sendDateOf(message) {
            return String(message && message[S.message.sendDate] != null ? message[S.message.sendDate] : '');
        }

        // ---- Where the chat stands

        /**
         * What is being read: `{ id, sendDate, read, gap }`, the message at the chat's top edge, how much of it (0 to 1) is above
         * that edge and how far it begins under it, in pixels. Null at the end of the chat, and while it has no messages.
         * [resize]: the new height the chat has just got, left out of it (see [justResized]).
         */
        function currentPlace(resize) {
            if (held) return held.place;
            const element = chat();
            const left = resize || { end: 0, top: 0 };
            if (!element) return null;
            const away = element.scrollHeight - element.scrollTop - element.clientHeight;
            // A chat that got taller at its end stands at its end again: the browser has moved it there by itself.
            if (away < 2 || away - left.end < AT_END_PX) return null;
            const top = element.getBoundingClientRect().top - left.top;
            const message = Array.prototype.find.call(element.querySelectorAll(C.message), function (candidate) {
                return candidate.getBoundingClientRect().bottom > top;
            });
            if (!message) return null;
            const box = message.getBoundingClientRect();
            const id = Number(message.getAttribute(C.messageIdAttr));
            return {
                id: id,
                sendDate: sendDateOf(messages()[id]),
                read: box.height > 0 ? Math.max(0, top - box.top) / box.height : 0,
                gap: Math.max(0, box.top - top),
            };
        }

        /**
         * The page gets its new height a moment before or after the app says that full SillyTavern opens or closes. SillyTavern
         * then moves the chat to keep its lower edge, once its ResizeObserver runs. `end`: a height lost that it hasn't made up
         * for yet, so the chat is that much further from its end; `top`: how far it has just moved the chat. In pixels.
         */
        function justResized() {
            const element = chat();
            const isRecent = performance.now() - shorter.at < RESIZE_MS;
            return { end: element ? height - element.clientHeight : 0, top: isRecent ? shorter.by : 0 };
        }

        function onResize() {
            const element = chat();
            if (!element || element.clientHeight === height) return;
            shorter = { by: height - element.clientHeight, at: performance.now() };
            height = element.clientHeight;
        }

        /** The number the message of [place] has now, or -1. Messages before it may be gone, or new. */
        function idOf(place) {
            const all = messages();
            if (all[place.id] && sendDateOf(all[place.id]) === place.sendDate) return place.id;
            return place.sendDate ? all.findIndex(function (message) { return sendDateOf(message) === place.sendDate; }) : -1;
        }

        /** Has SillyTavern draw older messages until message [id] is there, with some above it. */
        async function draw(id) {
            if (drawn(id)) return;
            const element = chat();
            const first = element && element.querySelector(C.message);
            const firstId = first ? Number(first.getAttribute(C.messageIdAttr)) : NaN;
            if (!(firstId > id)) return;
            const script = await kit.scriptModule();
            await script[S.showMoreMessages](firstId - Math.max(0, id - DRAWN_ABOVE));
        }

        /** Scrolls the chat to [place], whose message is number [id] now. */
        function scrollTo(place, id) {
            const element = chat();
            const message = drawn(id);
            if (!element || !message) return;
            const box = message.getBoundingClientRect();
            const away = box.top + place.read * box.height - place.gap - element.getBoundingClientRect().top;
            if (Math.abs(away) >= 1) element.scrollTop += away;
        }

        /**
         * Brings the open chat back to [place] and keeps it there while SillyTavern still scrolls it to its end and pictures get
         * their size. A finger on the chat, a new message or another chat ends that at once.
         */
        async function goTo(place) {
            const id = idOf(place);
            if (id < 0) return;
            const mine = held = { place: place };
            const file = JSON.stringify(kit.openChat());
            const count = messages().length;
            function isWanted() {
                return held === mine && messages().length === count && JSON.stringify(kit.openChat()) === file;
            }
            try {
                await draw(id);
            } catch (e) {
                kit.postError('Older messages not drawn: ' + (e && e.name));
            }
            if (!isWanted()) return release(mine);
            keepAt(mine, function () { scrollTo(place, id); }, isWanted);
        }

        /** Calls [scroll] now and with every frame while SillyTavern may still scroll or the page still changes its size. */
        function keepAt(mine, scroll, isWanted) {
            scroll();
            // Counted from the first frame: a page that isn't on the screen has none, and SillyTavern scrolls in one.
            let until = null;
            requestAnimationFrame(function keep() {
                if (until === null) until = performance.now() + HOLD_MS;
                if (!isWanted() || performance.now() > until) return release(mine);
                scroll();
                requestAnimationFrame(keep);
            });
        }

        /** Tells the open chat as it is from one with a new message, or whose newest one was changed. */
        function chatState() {
            const all = messages();
            return JSON.stringify([kit.openChat(), all.length, all.length ? all[all.length - 1][M.text] : null]);
        }

        /**
         * Where the chat is to stand as full SillyTavern opens or closes. Messages are shorter there, so what was being read can be
         * within its last screen: a chat that wasn't touched there goes back to where it was.
         */
        function placeToKeep() {
            const isLeaving = document.body.classList.contains(S.cleanClass);
            const state = chatState();
            const place = !isLeaving && visit && visit.state === state ? visit.place : currentPlace(justResized());
            visit = isLeaving ? { place: place, state: state } : null;
            return place;
        }

        /**
         * Keeps the chat where it stands through [change], which opens or closes full SillyTavern and gives all its messages another
         * size: at its end, or at the message being read. A finger on the chat or a new message ends that.
         */
        function keepThrough(change) {
            const element = chat();
            const count = messages().length;
            if (!element || count === 0 || kit.chatBeingRead()) {
                visit = null;
                return change();
            }
            const place = placeToKeep();
            const id = place ? idOf(place) : -1;
            const file = JSON.stringify(kit.openChat());
            change();
            if (place && id < 0) return;
            const mine = held = { place: place };
            keepAt(mine, function () {
                if (place) scrollTo(place, id);
                else element.scrollTop = element.scrollHeight;
            }, function () {
                return held === mine && messages().length === count && JSON.stringify(kit.openChat()) === file;
            });
        }

        function release(mine) {
            if (held !== mine) return;
            held = null;
            reportSoon();
        }

        function onUserMoves() {
            shorter.by = 0;
            visit = null;
            if (held) release(held);
        }

        // ---- What the app keeps

        function reportSoon() {
            if (!isReporting) return;
            clearTimeout(reportTimer);
            reportTimer = setTimeout(report, REPORT_DELAY_MS);
        }

        function report() {
            const open = kit.openChat();
            // A chat that is being read has no place yet; [release] and the next scroll come back here.
            if (!open || held || kit.chatBeingRead() || messages().length === 0) return;
            const place = currentPlace();
            const message = { characterId: open.characterId, chatFile: open.chatFile, place: place && JSON.stringify(place) };
            const text = JSON.stringify(message);
            if (text === lastReport) return;
            lastReport = text;
            kit.post('chatPlace', message);
        }

        function parsePlace(text) {
            try {
                const place = JSON.parse(text);
                const isValid = place && Number.isInteger(place.id) && typeof place.sendDate === 'string' &&
                    Number.isFinite(place.read) && Number.isFinite(place.gap);
                return isValid ? place : null;
            } catch (e) {
                return null;
            }
        }

        /**
         * The app has opened [chatFile] of [characterId]: from here on it is told where the chat stands (`chatPlace`). [place]: what
         * it was last told of this chat, when the page has loaded it anew since; null leaves the chat where it is.
         */
        async function followPlace(characterId, chatFile, place) {
            const wanted = typeof place === 'string' ? parsePlace(place) : null;
            if (wanted) {
                await kit.whenChatLoaded();
                const open = kit.openChat();
                const isOpen = !!open && open.characterId === characterId && open.chatFile === chatFile;
                if (isOpen && !kit.chatBeingRead()) await goTo(wanted);
            }
            isReporting = true;
            // A Chat screen that has just opened knows nothing of what an earlier one was told.
            lastReport = null;
            reportSoon();
        }

        // ---- Whether the chat on the server is the one in the page

        /** The chat's file as text; null when SillyTavern has no such file or won't say. Throws when no answer came. */
        async function readFile(open, signal) {
            const body = {};
            body[S.exportChat.avatar] = open.characterId;
            body[S.exportChat.file] = open.chatFile + '.jsonl';
            body[S.exportChat.isGroup] = false;
            body[S.exportChat.format] = 'jsonl';
            body[S.exportChat.exportName] = open.chatFile + '.jsonl';
            // Not SillyTavern's chat load: the session lease takes one that fails for a chat that didn't load.
            const response = await kit.postJson(kit.context(), S.api.exportChat, body, signal);
            if (!response.ok) return null;
            const text = (await response.json())[S.exportChat.text];
            return typeof text === 'string' ? text : null;
        }

        async function readFileOrRetry(open) {
            const limit = new AbortController();
            const timer = setTimeout(function () { limit.abort(); }, COMPARE_MAX_MS);
            try {
                for (let tries = 1; ; tries++) {
                    try {
                        return await readFile(open, limit.signal);
                    } catch (e) {
                        if (tries >= COMPARE_TRIES || limit.signal.aborted) return null;
                        await new Promise(function (resolve) { setTimeout(resolve, COMPARE_RETRY_MS); });
                    }
                }
            } finally {
                clearTimeout(timer);
            }
        }

        /** The same data, whatever the order of its keys. */
        function isSame(a, b) {
            if (a === b) return true;
            if (!a || !b || typeof a !== 'object' || typeof b !== 'object' || Array.isArray(a) !== Array.isArray(b)) return false;
            const keys = Object.keys(a);
            return keys.length === Object.keys(b).length && keys.every(function (key) {
                return Object.prototype.hasOwnProperty.call(b, key) && isSame(a[key], b[key]);
            });
        }

        /**
         * [message] of the page without the swipe data and empty `extra` SillyTavern made up for it when it drew it
         * (`ensureSwipes` and `syncMesToSwipe` in its script.js), as in chats from older versions or other apps. Only
         * what its [row] in the file lacks, and only when it says nothing the message doesn't: a swipe that is really new
         * stays.
         */
        function withoutMadeUp(message, row) {
            const result = Object.assign({}, message);
            function drop(key, madeUp) {
                if (!(key in row) && madeUp.some(function (value) { return isSame(message[key], value); })) delete result[key];
            }
            function info(extra) {
                const entry = {};
                [M.sendDate, M.genStarted, M.genFinished].forEach(function (key) {
                    if (key in message) entry[key] = message[key];
                });
                if (extra !== undefined) entry[M.extra] = extra;
                return entry;
            }
            drop(M.extra, [{}]);
            drop(M.swipes, [[message[M.text]]]);
            drop(M.swipeId, [0]);
            const swipes = Array.isArray(message[M.swipes]) ? message[M.swipes] : [];
            const bare = swipes.map(function () { return info({}); });
            // The shown swipe has the message's own `extra` once SillyTavern has copied the message into it.
            const synced = bare.map(function (entry, index) { return index === message[M.swipeId] ? info(message[M.extra]) : entry; });
            drop(M.swipeInfo, [bare, synced]);
            return result;
        }

        /** [text], a chat's file, says what the page has: every message and the chat's own data. */
        function isInPage(text) {
            const ctx = kit.context();
            const rows = text.split('\n').filter(function (line) { return line.trim(); }).map(function (line) { return JSON.parse(line); });
            // As the page would save it: without what JSON has no word for.
            const page = JSON.parse(JSON.stringify([ctx[S.context.chatMetadata] || {}].concat(messages())));
            if (rows.length !== page.length || !rows[0]) return false;
            const saved = rows[0][S.exportChat.metadata] || {};
            // SillyTavern fills these in when it opens a chat, and saves them with the next change.
            S.unsavedMetadata.forEach(function (key) {
                if (!(key in saved)) delete page[0][key];
            });
            return isSame(saved, page[0]) && rows.slice(1).every(function (row, index) {
                return isSame(row, withoutMadeUp(page[index + 1], row));
            });
        }

        /**
         * True only when the open chat's file was read and holds exactly what the page has. False for any doubt: no answer after
         * [COMPARE_TRIES] tries or [COMPARE_MAX_MS], a group chat, another chat opened meanwhile.
         */
        async function isAsSaved() {
            const open = kit.openChat();
            if (!open) return false;
            try {
                const text = await readFileOrRetry(open);
                return text !== null && JSON.stringify(kit.openChat()) === JSON.stringify(open) && isInPage(text);
            } catch (e) {
                return false;
            } finally {
                // Nothing was reported meanwhile.
                reportSoon();
            }
        }

        return {
            actions: { followPlace: followPlace },
            /** For bridge.js. */
            chatPlace: { isAsSaved: isAsSaved, current: function () { return currentPlace(); }, goTo: goTo, keepThrough: keepThrough },
            onReady: function () {
                const element = chat();
                if (!element) return;
                height = element.clientHeight;
                new ResizeObserver(onResize).observe(element);
                element.addEventListener('scroll', reportSoon, { passive: true });
                ['pointerdown', 'touchstart', 'wheel'].forEach(function (type) {
                    element.addEventListener(type, onUserMoves, { passive: true, capture: true });
                });
            },
        };
    });
})();
