// Windows left open in full SillyTavern, for bridge.js (injected before it).
//
// SillyTavern's pop-ups (its API keys, a Memory Books prompt, …) lie over the whole page and take every tap, also after the
// app has gone back to its own chat. So when the user leaves full SillyTavern they are put aside: closed for the browser only.
// SillyTavern gets no answer, the pop-up stays in the page with everything typed in it, and it shows again when full SillyTavern
// is opened. The app is told (`windowLeftOpen`) when text was typed in one, or when Memory Books works and may be waiting for an answer.
//
// Left where they are: Memory Books' reviews, which the app shows itself, what the app drives, SillyTavern's loading overlay,
// and a question that a save of the chat waits for: hidden, it would keep the chat from being saved.
// SillyTavern's drawers, menus and floating panels aren't pop-ups: clean-theme.css hides them.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const Q = S.popups;
        /** On a pop-up that was put aside: SillyTavern's styles draw a closed one too. */
        const ASIDE_CLASS = 'tt-put-aside';
        /** The pop-ups the user typed in. */
        const typedIn = new WeakSet();
        /** The pop-ups put aside, the lowest first. */
        let aside = [];
        /** SillyTavern's popup.js and script.js; null until SillyTavern has started, and then its pop-ups stay as they are. */
        let popupApi = null;
        let script = null;

        document.addEventListener('input', function (event) {
            const dialog = event.isTrusted && event.target instanceof Element ? event.target.closest(Q.open) : null;
            if (dialog) typedIn.add(dialog);
        }, true);

        function onReady() {
            Promise.all([kit.popupModule(), kit.scriptModule()]).then(function (modules) {
                popupApi = modules[0];
                script = modules[1];
            }, function (e) {
                kit.postError('Pop-up module failed: ' + e);
            });
        }

        /** A question that SillyTavern asks in the middle of saving the chat, such as whether to overwrite it. */
        function holdsSave(dialog) {
            if (!script[S.isChatSaving]) return false;
            const popup = popupApi[Q.popup][Q.util][Q.list].find(function (one) { return one[Q.dialog] === dialog; });
            return !!popup && popup[Q.type] === popupApi[Q.types][Q.inputType];
        }

        function canPutAside(dialog) {
            return !dialog.hasAttribute(Q.closing) && !dialog.querySelector(Q.loader) && !kit.memoryBook().ownsPopup(dialog) && !holdsSave(dialog);
        }

        /** Not even a listener of SillyTavern's hears of it: one opens a pop-up again whose closing was refused before. */
        function putAside(dialog) {
            dialog.addEventListener('close', function (event) { event.stopImmediatePropagation(); }, { capture: true, once: true });
            dialog.close();
            dialog.classList.add(ASIDE_CLASS);
        }

        function onLeftFullSillyTavern() {
            if (!popupApi) return;
            aside = Array.from(document.querySelectorAll(Q.open)).filter(canPutAside);
            if (!aside.length) return;
            aside.forEach(putAside);
            changed();
            if (aside.some(function (dialog) { return typedIn.has(dialog); })) {
                kit.post('windowLeftOpen', {});
                return;
            }
            kit.partWorking().then(function (isWorking) {
                if (isWorking) kit.post('windowLeftOpen', {});
            });
        }

        function onFullSillyTavern() {
            const again = aside.filter(function (dialog) { return dialog.isConnected && !dialog.open && !dialog.hasAttribute(Q.closing); });
            aside = [];
            if (!again.length) return;
            again.forEach(function (dialog) {
                dialog.classList.remove(ASIDE_CLASS);
                dialog.showModal();
            });
            changed();
        }

        /** SillyTavern keeps its toasts in the newest open pop-up, and Memory Books' part follows which ones are open. */
        function changed() {
            popupApi[Q.fixToasts]();
            kit.memoryBook().checkPopups();
        }

        return { onReady: onReady, onFullSillyTavern: onFullSillyTavern, onLeftFullSillyTavern: onLeftFullSillyTavern };
    });
})();
