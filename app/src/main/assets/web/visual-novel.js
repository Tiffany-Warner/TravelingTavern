// TravelingTavern bridge part for visual novel mode: the page is see-through over the character's picture, which the app draws
// behind it, and the messages get the room and the look the app asks for. Injected by the app before bridge.js, which calls the
// factory below once with its kit. SillyTavern's names come only from window.__ttSelectors.
//
// It changes only how the page looks and where the chat stands. SillyTavern scrolls to the end of the chat as always: with
// nothing under the newest message, that end shows the user's own message and the start of the reply until the reply needs the
// room. While the mode is off nothing here does anything.
//
// Full screen leaves the face free while the chat is at rest: at its end, with the keyboard closed. The messages keep their places;
// only those above the line where Half screen begins are hidden then, so nothing jumps when that changes.
//
// While the keyboard is open (typing), the app asks for Half screen with messages that begin higher, whatever is picked; the row and the
// name under the newest message are away then.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** Body classes: the mode, text without boxes, the text up to the top edge, that at rest, and the moment in which rest begins or ends. */
    const ON_CLASS = 'tt-vn';
    const IMMERSION_CLASS = 'tt-vn-immersion';
    const FULL_CLASS = 'tt-vn-full';
    const REST_CLASS = 'tt-vn-rest';
    const FADING_CLASS = 'tt-vn-fading';
    const TYPING_CLASS = 'tt-vn-typing';
    /** bridge.js: the app's sheet for a message is open, and the chat may stand elsewhere until it closes. */
    const REVEAL_CLASS = 'tt-revealing';
    /** At least this much for the messages, as in clean-theme.css. */
    const MIN_ROOM_PX = 240;
    const TOP_VAR = '--tt-vn-top';
    const TINT_VAR = '--tt-vn-tint';
    const COLOR = /^#[0-9a-fA-F]{6}$/;
    /** The fade or the dark strip at the top of the messages, as in clean-theme.css. */
    const FADE_PX = 48;
    /** As close to the end as SillyTavern's own scroll lock counts it. */
    const AT_END_PX = 5;
    /** What SillyTavern still adds under a finished reply comes within this time. */
    const REPLY_END_MS = 1500;
    /** Rest ends this far up from the end, and begins again only at the end itself. */
    const AWAY_PX = 16;
    /** Rest begins, or ends without a finger, once the chat has stood like that for so long. */
    const REST_DELAY_MS = 150;
    /** As the fade in clean-theme.css, and a little for its last frame. */
    const REST_FADE_MS = 250;

    (window.__ttBridgeParts = window.__ttBridgeParts || []).push(function (kit) {
        const S = window.__ttSelectors;
        const C = S.chatScreen;

        /** The chat's height and place as last seen. */
        let height = 0;
        let place = 0;
        /** Where a switch of the look put the chat (Infinity: its end), until the chat's new height was seen; null: nothing to hold. */
        let heldPlace = null;
        /** The height onObserved was last told of. */
        let observedHeight = 0;
        let isAtEnd = false;
        let isWriting = false;
        /** Until when a finished reply may still be put in its place; 0: not now. */
        let settlesUntil = 0;
        /** A finished reply was kept above the end, so that the own message stays. */
        let isHeldShort = false;

        /** Full screen's rest, and what decides on it. [restTop]: where the messages begin then, in pixels. */
        let isResting = false;
        let restTop = 0;
        /** The fingers on the chat. */
        const fingers = new Set();
        /** The furthest down the chat stood since rest began. */
        let furthest = 0;
        /** The lower edge of what is read at rest. */
        let restBottom = 0;
        let isTyping = false;
        /** How much further up than its start the chat would have to stand while the keyboard still comes or goes, in pixels. */
        let owed = 0;
        /** The field of the edited message was scrolled out of view. */
        let isEditorLeft = false;
        /** Whether the chat stood at its end then, and whether the last scroll left it above that. */
        let restsAtEnd = false;
        let isScrolledAway = false;
        let isRevealing = false;
        let wasFull = false;
        let restCheck = 0;
        let restFade = 0;
        /** What the app was last told; it begins with true for each page. */
        let toldRest = true;

        /** Not in full SillyTavern, where the class stays but nothing of it shows. */
        function isOn() {
            const classes = document.body.classList;
            return classes.contains(ON_CLASS) && classes.contains(S.cleanClass);
        }

        function isFull() {
            return isOn() && document.body.classList.contains(FULL_CLASS);
        }

        /** How far under the chat's top edge messages can be read. */
        function readableFrom() {
            return !isOn() ? 0 : FADE_PX + (isFull() && isResting ? Math.max(0, Math.min(restTop, window.innerHeight - MIN_ROOM_PX)) : 0);
        }

        function chat() {
            return document.querySelector(S.dom.chat);
        }

        function distanceToEnd(element) {
            return element.scrollHeight - element.scrollTop - element.clientHeight;
        }

        function bottomOf(element) {
            return element.scrollTop + element.clientHeight;
        }

        /** Where the chat stands now is its place at rest. */
        function noteRestPlace(element) {
            restBottom = bottomOf(element);
            restsAtEnd = distanceToEnd(element) <= AT_END_PX;
        }

        /** What is read has other sizes now, or rest begins: what was seen of the chat before doesn't count. */
        function startRestPlace(element) {
            furthest = element.scrollTop;
            isScrolledAway = false;
            noteRestPlace(element);
        }

        function note(element) {
            height = element.clientHeight;
            place = element.scrollTop;
            isAtEnd = distanceToEnd(element) <= AT_END_PX;
            if (isAtEnd) owed = 0;
        }

        /** The message whose text is being edited in the chat, or null. */
        function editedMessage(element) {
            const field = document.activeElement;
            return field && field.tagName === 'TEXTAREA' && element.contains(field) ? field.closest(C.message) : null;
        }

        /** The app draws the picture clear at rest and in Half screen, else dimmed. */
        function tellRest() {
            const rest = isResting || !document.body.classList.contains(FULL_CLASS);
            if (rest === toldRest) return;
            toldRest = rest;
            kit.post('visualNovelRest', { rest: rest });
        }

        function setResting(rests, fades) {
            if (rests === isResting) return;
            isResting = rests;
            const element = chat();
            if (element) startRestPlace(element);
            isHeldShort = rests && isHeldShort && !!element && distanceToEnd(element) > AT_END_PX;
            const classes = document.body.classList;
            clearTimeout(restFade);
            classes.toggle(FADING_CLASS, fades);
            // The browser has to see where the fade begins.
            if (fades) void document.body.offsetHeight;
            classes.toggle(REST_CLASS, rests);
            if (fades) restFade = setTimeout(function () { classes.remove(FADING_CLASS); }, REST_FADE_MS);
            tellRest();
        }

        function checkRestSoon() {
            if (!restCheck && isFull()) restCheck = setTimeout(checkRest, REST_DELAY_MS);
        }

        function checkRest() {
            restCheck = 0;
            const element = chat();
            if (!element || !isFull()) return;
            if (isResting) {
                if (!isRevealing && distanceToEnd(element) > AWAY_PX && (isScrolledAway || wentUp(element))) setResting(false, true);
            } else if (!fingers.size && distanceToEnd(element) <= AT_END_PX && element.querySelector(C.message)) {
                // A chat that is being read again is empty for a moment, which is no end.
                setResting(true, true);
            }
        }

        function wentUp(element) {
            return furthest - element.scrollTop > AWAY_PX;
        }

        /** A reply that grows below the end, or was kept there, doesn't end rest; going up does. */
        function isAway(element) {
            return distanceToEnd(element) > AWAY_PX && (wentUp(element) || !(isWriting || isHeldShort || fingers.size));
        }

        /** Under a finger rest ends at once, else once the chat stands still. */
        function followRest(element) {
            if (!isFull() || document.body.classList.contains(REVEAL_CLASS)) return;
            if (!isResting) {
                if (distanceToEnd(element) <= AT_END_PX) checkRestSoon();
                return;
            }
            furthest = Math.min(Math.max(furthest, element.scrollTop), element.scrollHeight - element.clientHeight);
            isScrolledAway = isAway(element);
            if (!isScrolledAway) noteRestPlace(element);
            else if (fingers.size) setResting(false, true);
            else checkRestSoon();
        }

        /**
         * SillyTavern keeps the lower edge of the chat when its height changes, which can push the field of an edited message out at the
         * top. One that is higher than the room only has to show a part: the browser follows the cursor in it. One the user scrolled
         * out of view stays there. It counts with visual novel mode off too.
         */
        function keepEditorInView(element) {
            if (!document.body.classList.contains(S.cleanClass) || isEditorLeft || !editedMessage(element)) return;
            const field = document.activeElement.getBoundingClientRect();
            const chatBox = element.getBoundingClientRect();
            const top = chatBox.top + readableFrom();
            const part = Math.min(field.bottom - field.top, chatBox.bottom - top);
            if (field.bottom < top + part) element.scrollTop += field.bottom - top - part;
            else if (field.top > chatBox.bottom - part) element.scrollTop += field.top - chatBox.bottom + part;
        }

        /**
         * Runs [change], which moves the upper edge of the chat: its end stays the end, else the last line in view, or the message
         * that is edited, stays where it is on the screen.
         */
        function keepLastLine(element, change) {
            const edited = editedMessage(element);
            const isEnd = !edited && distanceToEnd(element) <= AT_END_PX;
            const edge = element.getBoundingClientRect().bottom;
            const line = isEnd ? null : edited || Array.prototype.filter.call(element.querySelectorAll(C.message), function (message) {
                return message.getBoundingClientRect().top < edge;
            }).pop();
            const before = line ? line.getBoundingClientRect().top : 0;
            change();
            if (isEnd) {
                element.scrollTop = element.scrollHeight;
            } else if (line) {
                const wanted = element.scrollTop - owed + line.getBoundingClientRect().top - before;
                owed = Math.max(0, -wanted);
                element.scrollTop = wanted;
            }
        }

        function onTouch(event) {
            const began = Array.from(event.changedTouches, function (touch) { return touch.identifier; });
            // Nothing else is down: what an earlier touch may have left behind is over.
            if (event.touches.length === began.length) fingers.clear();
            began.forEach(function (id) { fingers.add(id); });
            // The touched text can be drawn anew meanwhile; the end of the touch still goes to the old one.
            const target = event.target;
            function onLift(lift) {
                Array.from(lift.changedTouches).forEach(function (touch) { fingers.delete(touch.identifier); });
                if (began.some(function (id) { return fingers.has(id); })) return;
                target.removeEventListener('touchend', onLift);
                target.removeEventListener('touchcancel', onLift);
                checkRestSoon();
            }
            target.addEventListener('touchend', onLift, { passive: true });
            target.addEventListener('touchcancel', onLift, { passive: true });
        }

        /**
         * The keyboard or the message box took room or gave some back: the end of what is read stays where it was. SillyTavern
         * moves the chat too, just before this (its chat block's ResizeObserver), so this goes by the place from before both.
         */
        function onResize() {
            const element = chat();
            if (!element) return;
            if (heldPlace !== null) {
                // The switch has put the chat in its place already; the keyboard may have moved on since.
                if (heldPlace === Infinity) element.scrollTop = element.scrollHeight;
                else if (editedMessage(element)) element.scrollTop = heldPlace;
                else keepLowerEdge(element, heldPlace + height - element.clientHeight);
                heldPlace = null;
                keepEditorInView(element);
                note(element);
                return;
            }
            if (element.clientHeight === height) return;
            checkRestSoon();
            if (isHeldShort && isFull() && element.clientHeight > height) {
                // More room: the rest of the reply may fit now, too.
                showReplyEnd(element);
                return;
            }
            if (isOn() && height > 0 && !editedMessage(element)) {
                const kept = place + height - element.clientHeight;
                // SillyTavern, or the "…" card, went to the end meanwhile: after Send the own message is to be seen.
                const wentToEnd = distanceToEnd(element) <= AT_END_PX && element.scrollTop > Math.max(place, kept) + 1;
                if (isAtEnd || wentToEnd) element.scrollTop = element.scrollHeight;
                else keepLowerEdge(element, kept);
            }
            keepEditorInView(element);
            note(element);
        }

        /** SillyTavern's own observer of the chat has run by now, too. */
        function onObserved() {
            const element = chat();
            if (element) observedHeight = element.clientHeight;
            onResize();
        }

        /** [wanted]: the place that keeps the lower edge; what the chat's start takes of it is made up for with the next heights. */
        function keepLowerEdge(element, wanted) {
            const exact = wanted - owed;
            owed = Math.max(0, -exact);
            element.scrollTop = exact;
        }

        function onScroll() {
            const element = chat();
            // A new height comes with a scroll event of its own, before onResize knows of it.
            if (!element || element.clientHeight !== height) return;
            note(element);
            const box = editedMessage(element) ? document.activeElement.getBoundingClientRect() : null;
            const edges = element.getBoundingClientRect();
            isEditorLeft = !!box && (box.bottom <= edges.top || box.top >= edges.bottom);
            followRest(element);
        }

        /**
         * After a reply its buttons and name appear under it. At the end of the chat they come into view, but only as far as the
         * user's own message stays, when it still shows.
         */
        function settleReply() {
            const element = chat();
            if (!element || !settlesUntil || Date.now() > settlesUntil) return;
            showReplyEnd(element);
        }

        function showReplyEnd(element) {
            const end = element.scrollHeight - element.clientHeight;
            const own = Array.prototype.filter.call(element.querySelectorAll(C.message), function (message) {
                return message.getAttribute(C.isUserAttr) === 'true';
            }).pop();
            const card = own && own.querySelector(C.messageCard);
            const box = card && card.getBoundingClientRect();
            const top = element.getBoundingClientRect().top + readableFrom();
            const shows = box && box.bottom > top;
            element.scrollTop = shows ? Math.min(end, Math.max(element.scrollTop, element.scrollTop + box.top - top)) : end;
            note(element);
            isHeldShort = !isAtEnd;
            noteRestPlace(element);
        }

        function onWritingChanged() {
            const writes = document.body.hasAttribute(C.generatingAttr);
            if (writes === isWriting) return;
            isWriting = writes;
            isHeldShort = false;
            settlesUntil = !writes && isOn() && isAtEnd ? Date.now() + REPLY_END_MS : 0;
            if (settlesUntil) requestAnimationFrame(settleReply);
        }

        /**
         * At rest the chat goes back to its place once the app's sheet for a message is closed. In full SillyTavern the chat can be
         * scrolled without this part, so rest is worked out again after it.
         */
        function onClassChanged() {
            const element = chat();
            if (!element) return;
            const reveals = document.body.classList.contains(REVEAL_CLASS);
            if (isRevealing && !reveals && isFull() && isResting) {
                element.scrollTop = restsAtEnd ? element.scrollHeight : restBottom - element.clientHeight;
                note(element);
            }
            isRevealing = reveals;
            const full = isFull();
            if (full && !wasFull) checkRest();
            wasFull = full;
        }

        function onBodyChanged() {
            onWritingChanged();
            onClassChanged();
        }

        /**
         * [mode]: null for off, else `{ immersion, full, top, tint, typing }`, `top` being where the messages begin, in Full screen
         * at rest, in CSS pixels, `tint` the character's color, and `typing` whether the keyboard is open, never together with `full`.
         * What is being read stays in view; with the keyboard, the last line does.
         */
        function setVisualNovel(mode) {
            const on = !!mode && typeof mode === 'object';
            const root = document.documentElement.style;
            if (on && COLOR.test(String(mode.tint))) root.setProperty(TINT_VAR, String(mode.tint));
            const top = on && Number.isFinite(mode.top) ? Math.max(0, Math.round(mode.top)) + 'px' : '0px';
            const classes = document.body.classList;
            const wanted = [[ON_CLASS, on], [IMMERSION_CLASS, on && mode.immersion === true], [FULL_CLASS, on && mode.full === true],
                [TYPING_CLASS, on && mode.typing === true]];
            const isSame = wanted.every(function (pair) { return classes.contains(pair[0]) === pair[1]; });
            if (isSame && (!on || root.getPropertyValue(TOP_VAR) === top)) return;
            const wasTyping = isTyping;
            isTyping = on && mode.typing === true;
            const isKeyboardMove = isOn() && on && wasTyping !== isTyping;
            const before = chat();
            // The keyboard may have taken room in this very frame, which the observer hasn't told of yet.
            if (isOn() && before && before.clientHeight !== height) onResize();
            const staysHeld = isHeldShort && (wasTyping || (isFull() && isResting));
            const rests = on && mode.full === true && (!before || staysHeld || distanceToEnd(before) <= AT_END_PX);
            function change() {
                if (on) root.setProperty(TOP_VAR, top);
                wanted.forEach(function (pair) { classes.toggle(pair[0], pair[1]); });
                restTop = parseInt(top, 10);
                setResting(rests, false);
                kit.refreshBackground();
            }
            if (isKeyboardMove && before) {
                keepLastLine(before, change);
                if (isResting) startRestPlace(before);
            } else {
                settlesUntil = 0;
                owed = 0;
                kit.keepReadingPlace(change, readableFrom);
            }
            // A reply that was held short is so again once the keyboard is closed.
            isHeldShort = staysHeld && (rests || isTyping);
            tellRest();
            const element = chat();
            if (!element) return;
            note(element);
            // A reply can grow until then, so the end is held as such.
            heldPlace = height === observedHeight ? null : isAtEnd && !editedMessage(element) ? Infinity : place;
        }

        return {
            actions: { setVisualNovel: setVisualNovel },
            readableFrom: readableFrom,
            onPlaceKept: function () {
                const element = chat();
                if (element && isResting) startRestPlace(element);
            },
            onReady: function () {
                const element = chat();
                if (!element) return;
                note(element);
                // The look comes before SillyTavern is ready; from here on the chat has its size.
                heldPlace = null;
                observedHeight = element.clientHeight;
                element.addEventListener('scroll', onScroll, { passive: true });
                // A finger on the chat decides from here on.
                element.addEventListener('pointerdown', function () { settlesUntil = 0; heldPlace = null; owed = 0; if (!isResting) isHeldShort = false; }, { passive: true, capture: true });
                element.addEventListener('touchstart', onTouch, { passive: true, capture: true });
                new ResizeObserver(onObserved).observe(element);
                isWriting = document.body.hasAttribute(C.generatingAttr);
                wasFull = isFull();
                new MutationObserver(onBodyChanged).observe(document.body, { attributes: true, attributeFilter: [C.generatingAttr, 'class'] });
            },
            onDecorate: function () {
                if (settlesUntil) requestAnimationFrame(settleReply);
                if (!isResting) checkRestSoon();
            },
        };
    });
})();
