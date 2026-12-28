// TravelingTavern bridge part for visual novel mode: the page is see-through over the character's picture, which the app draws
// behind it, and the messages get the room and the look the app asks for. Injected by the app before bridge.js, which calls the
// factory below once with its kit. SillyTavern's names come only from window.__ttSelectors.
//
// It changes only how the page looks and where the chat stands. SillyTavern scrolls to the end of the chat as always: with
// nothing under the newest message, that end shows the user's own message and the start of the reply until the reply needs the
// room. While the mode is off nothing here does anything.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** Body classes: the mode, text without boxes, and the text up to the top edge. */
    const ON_CLASS = 'tt-vn';
    const IMMERSION_CLASS = 'tt-vn-immersion';
    const FULL_CLASS = 'tt-vn-full';
    const TOP_VAR = '--tt-vn-top';
    const TINT_VAR = '--tt-vn-tint';
    const COLOR = /^#[0-9a-fA-F]{6}$/;
    /** The fade or the dark strip at the top of the messages, as in clean-theme.css. */
    const FADE_PX = 48;
    /** As close to the end as SillyTavern's own scroll lock counts it. */
    const AT_END_PX = 5;
    /** What SillyTavern still adds under a finished reply comes within this time. */
    const REPLY_END_MS = 1500;

    (window.__ttBridgeParts = window.__ttBridgeParts || []).push(function (kit) {
        const S = window.__ttSelectors;
        const C = S.chatScreen;

        /** The chat's height and place as last seen. */
        let height = 0;
        let place = 0;
        /** Where a switch of the look put the chat (Infinity: its end), until the chat's new height was seen; null: nothing to hold. */
        let heldPlace = null;
        /** The height onResize was last told of. */
        let observedHeight = 0;
        let isAtEnd = false;
        let isWriting = false;
        /** Until when a finished reply may still be put in its place; 0: not now. */
        let settlesUntil = 0;

        /** Not in full SillyTavern, where the class stays but nothing of it shows. */
        function isOn() {
            const classes = document.body.classList;
            return classes.contains(ON_CLASS) && classes.contains(S.cleanClass);
        }

        function chat() {
            return document.querySelector(S.dom.chat);
        }

        function distanceToEnd(element) {
            return element.scrollHeight - element.scrollTop - element.clientHeight;
        }

        function note(element) {
            height = element.clientHeight;
            place = element.scrollTop;
            isAtEnd = distanceToEnd(element) <= AT_END_PX;
        }

        /**
         * The keyboard or the message box took room or gave some back: the end of what is read stays where it was. SillyTavern
         * moves the chat too, just before this (its chat block's ResizeObserver), so this goes by the place from before both.
         */
        function onResize() {
            const element = chat();
            if (!element) return;
            observedHeight = element.clientHeight;
            if (heldPlace !== null) {
                // The switch has put the chat in its place already.
                element.scrollTop = Math.min(heldPlace, element.scrollHeight);
                heldPlace = null;
                note(element);
                return;
            }
            if (element.clientHeight === height) return;
            // While a message is edited, the browser keeps the cursor in view.
            const field = document.activeElement;
            const isEditing = !!field && field.tagName === 'TEXTAREA' && element.contains(field);
            if (isOn() && height > 0 && !isEditing) {
                const kept = place + height - element.clientHeight;
                // SillyTavern, or the "…" card, went to the end meanwhile: after Send the own message is to be seen.
                const wentToEnd = distanceToEnd(element) <= AT_END_PX && element.scrollTop > Math.max(place, kept) + 1;
                element.scrollTop = isAtEnd || wentToEnd ? element.scrollHeight : kept;
            }
            note(element);
        }

        function onScroll() {
            const element = chat();
            // A new height comes with a scroll event of its own, before onResize knows of it.
            if (element && element.clientHeight === height) note(element);
        }

        /**
         * After a reply its buttons and name appear under it. At the end of the chat they come into view, but only as far as the
         * user's own message stays, when it still shows.
         */
        function settleReply() {
            const element = chat();
            if (!element || !settlesUntil || Date.now() > settlesUntil) return;
            const end = element.scrollHeight - element.clientHeight;
            const own = Array.prototype.filter.call(element.querySelectorAll(C.message), function (message) {
                return message.getAttribute(C.isUserAttr) === 'true';
            }).pop();
            const card = own && own.querySelector(C.messageCard);
            const box = card && card.getBoundingClientRect();
            const top = element.getBoundingClientRect().top;
            const shows = box && box.bottom > top + FADE_PX;
            element.scrollTop = shows ? Math.min(end, Math.max(element.scrollTop, element.scrollTop + box.top - top - FADE_PX)) : end;
            note(element);
        }

        function onWritingChanged() {
            const writes = document.body.hasAttribute(C.generatingAttr);
            if (writes === isWriting) return;
            isWriting = writes;
            settlesUntil = !writes && isOn() && isAtEnd ? Date.now() + REPLY_END_MS : 0;
            if (settlesUntil) requestAnimationFrame(settleReply);
        }

        /**
         * [mode]: null for off, else `{ immersion, full, top, tint }`, `top` being where the messages begin, in CSS pixels, and
         * `tint` the character's color. What is being read stays in view.
         */
        function setVisualNovel(mode) {
            const on = !!mode && typeof mode === 'object';
            const root = document.documentElement.style;
            if (on && COLOR.test(String(mode.tint))) root.setProperty(TINT_VAR, String(mode.tint));
            const top = on && Number.isFinite(mode.top) ? Math.max(0, Math.round(mode.top)) + 'px' : '0px';
            const classes = document.body.classList;
            const wanted = [[ON_CLASS, on], [IMMERSION_CLASS, on && mode.immersion === true], [FULL_CLASS, on && mode.full === true]];
            const isSame = wanted.every(function (pair) { return classes.contains(pair[0]) === pair[1]; });
            if (isSame && (!on || root.getPropertyValue(TOP_VAR) === top)) return;
            settlesUntil = 0;
            kit.keepReadingPlace(function () {
                if (on) root.setProperty(TOP_VAR, top);
                wanted.forEach(function (pair) { classes.toggle(pair[0], pair[1]); });
                kit.refreshBackground();
            }, function () { return isOn() ? FADE_PX : 0; });
            const element = chat();
            if (!element) return;
            note(element);
            // A reply can grow until then, so the end is held as such.
            heldPlace = height === observedHeight ? null : isAtEnd ? Infinity : place;
        }

        return {
            actions: { setVisualNovel: setVisualNovel },
            onReady: function () {
                const element = chat();
                if (!element) return;
                note(element);
                // The look comes before SillyTavern is ready; from here on the chat has its size.
                heldPlace = null;
                observedHeight = element.clientHeight;
                element.addEventListener('scroll', onScroll, { passive: true });
                // A finger on the chat decides from here on.
                element.addEventListener('pointerdown', function () { settlesUntil = 0; heldPlace = null; }, { passive: true, capture: true });
                new ResizeObserver(onResize).observe(element);
                isWriting = document.body.hasAttribute(C.generatingAttr);
                new MutationObserver(onWritingChanged).observe(document.body, { attributes: true, attributeFilter: [C.generatingAttr] });
            },
            onDecorate: function () {
                if (settlesUntil) requestAnimationFrame(settleReply);
            },
        };
    });
})();
