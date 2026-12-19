// TravelingTavern bridge part for the Memory Books extension. Injected by the app just before
// bridge.js, which calls the factory below once with its kit (post, postError, context,
// memoryBooksOn, memoryBooksVersion) and adds the returned actions to window.__ttBridge. Memory
// Books' names come only from window.__ttSelectors.memoryBooks (st-selectors.js).
//
// Memory preview: while Memory Books is installed and on, posts `memoryPreview` when its preview
// pop-up opens and `memoryPreviewClosed` when it closes; `answerMemoryPreview` fills the pop-up's
// fields and presses its button, so Memory Books still does the saving, numbering and hiding.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const MB = S.memoryBooks;
        const P = MB.preview;
        /**
         * How often, and how long at most, a Try again is watched for Memory Books ending it without a new
         * preview. The same 5 minutes the app waits before it gives up on its own.
         */
        const RETRY_POLL_MS = 1000;
        const RETRY_WATCH_MAX_MS = 5 * 60 * 1000;

        let observer = null;
        let lastId = 0;
        /** The preview the app was told about: `{ id, dialog, locked, retried }`, or null. */
        let shown = null;
        let retryTimer = null;

        function onReady() {
            if (observer) return;
            Promise.all([kit.memoryBooksOn(), checkedVersion()]).then(function (results) {
                if (!results[0] || !results[1] || observer || !document.body || typeof MutationObserver !== 'function') return;
                // Pop-ups are appended to the body itself; a closing one fires `close` (see show()).
                observer = new MutationObserver(check);
                observer.observe(document.body, { childList: true });
                check();
            }, function (e) {
                kit.postError('Memory Books check failed: ' + e);
            });
        }

        /**
         * True when the installed Memory Books is a version whose preview was checked. Any other version
         * keeps its own pop-up in the chat: the app never drives a pop-up it doesn't know.
         */
        async function checkedVersion() {
            const version = await kit.memoryBooksVersion();
            return MB.previewVersions.some(function (prefix) { return version === prefix || version.indexOf(prefix + '.') === 0; });
        }

        /** Reports the shown preview closing, then a newly open one. One at a time: the next waits for this one to close. */
        function check() {
            if (shown && !(shown.dialog.open && shown.dialog.isConnected)) closeShown();
            if (shown) return;
            const dialog = openPreview();
            const fields = dialog && controls(dialog);
            // Fields or buttons missing: nothing is posted, and Memory Books' own pop-up stays in the chat.
            if (!fields) return;
            stopRetryWatch();
            shown = { id: ++lastId, dialog: dialog, locked: isLocked(fields.title), retried: false };
            dialog.addEventListener('close', check);
            kit.post('memoryPreview', {
                id: shown.id,
                title: fields.title.value,
                content: fields.content.value,
                keywords: splitKeywords(fields.keywords.value),
                titleLocked: shown.locked,
                scene: sceneInfo(dialog),
            });
        }

        function closeShown() {
            const closed = shown;
            shown = null;
            closed.dialog.removeEventListener('close', check);
            kit.post('memoryPreviewClosed', { id: closed.id });
            if (closed.retried && !closed.locked) watchRetry();
        }

        function openPreview() {
            const dialogs = document.querySelectorAll(P.popup);
            for (let i = 0; i < dialogs.length; i++) {
                if (dialogs[i].open && dialogs[i].querySelector(P.content)) return dialogs[i];
            }
            return null;
        }

        /** The preview's three fields and three buttons, or null when any is missing. */
        function controls(dialog) {
            const found = {
                title: dialog.querySelector(P.title),
                content: dialog.querySelector(P.content),
                keywords: dialog.querySelector(P.keywords),
                save: dialog.querySelector(P.save),
                retry: dialog.querySelector(P.retry),
                cancel: dialog.querySelector(P.cancel),
            };
            return Object.keys(found).every(function (key) { return !!found[key]; }) ? found : null;
        }

        function isLocked(title) {
            return title.readOnly === true || title.disabled === true;
        }

        /** Memory Books' own split: commas, trimmed, empty ones dropped. */
        function splitKeywords(text) {
            return String(text || '').split(',').map(function (k) { return k.trim(); }).filter(function (k) { return k.length > 0; });
        }

        /**
         * The scene box's message range and profile; a part that doesn't read as expected is left out.
         * Memory Books checks that the three numbers are numbers, and its template shows a 0 as "?".
         */
        function sceneInfo(dialog) {
            const lines = dialog.querySelectorAll(P.sceneLines);
            const info = {};
            const range = lines[0] ? /(\d+|\?)\s*-\s*(\d+|\?)\s*\((\d+|\?)/.exec(lines[0].textContent || '') : null;
            if (range) {
                info.start = sceneNumber(range[1]);
                info.end = sceneNumber(range[2]);
                info.count = sceneNumber(range[3]);
            }
            const profile = lines[1] ? /:\s*(.+)$/.exec((lines[1].textContent || '').trim()) : null;
            if (profile && profile[1].trim()) info.profile = profile[1].trim();
            return info;
        }

        function sceneNumber(text) {
            return text === '?' ? 0 : Number(text);
        }

        /**
         * After a Try again on a memory preview: posts `memoryRetryEnded` once Memory Books has stopped
         * working without a new preview (an error, or its retry limit). Nothing when its state can't be
         * read: the app then relies on its own limit.
         */
        function watchRetry() {
            stopRetryWatch();
            const startedAt = Date.now();
            processingFlag().then(function (isProcessing) {
                if (!isProcessing || shown) return;
                const tick = function () {
                    retryTimer = null;
                    if (shown || Date.now() - startedAt > RETRY_WATCH_MAX_MS) return;
                    if (!isProcessing()) {
                        kit.post('memoryRetryEnded');
                        return;
                    }
                    retryTimer = setTimeout(tick, RETRY_POLL_MS);
                };
                retryTimer = setTimeout(tick, RETRY_POLL_MS);
            });
        }

        function stopRetryWatch() {
            if (retryTimer) clearTimeout(retryTimer);
            retryTimer = null;
        }

        /**
         * Memory Books' `isMemoryProcessing`, from the module SillyTavern loaded, or null. Imported only
         * from the URL of a module script already on the page: any other URL would run a second copy.
         */
        async function processingFlag() {
            try {
                const extensions = await import(new URL(MB.extensionsModulePath, location.href).href);
                const found = extensions[MB.findExtension](MB.folder);
                const manifest = found && typeof extensions[MB.getManifest] === 'function' ? extensions[MB.getManifest](MB.folder) : null;
                if (!manifest || typeof manifest.js !== 'string') return null;
                const url = new URL(MB.scriptRoot + found.name + '/' + manifest.js, location.href).href;
                const scripts = document.querySelectorAll('script[type="module"]');
                const loaded = Array.prototype.some.call(scripts, function (script) { return script.src === url; });
                if (!loaded) return null;
                const module = await import(url);
                return typeof module[MB.isProcessing] === 'function' ? module[MB.isProcessing] : null;
            } catch (e) {
                kit.postError('Memory Books state check failed: ' + e);
                return null;
            }
        }

        function setValue(field, value) {
            field.value = value;
            field.dispatchEvent(new Event('input', { bubbles: true }));
        }

        /**
         * Answers preview [id] the way the user's tap in the pop-up would: `save` writes [title] (unless
         * locked), [content] and [keywords] (joined with ", ") into its fields and presses Edit & Save;
         * `retry` presses Retry Generation; `discard` presses Cancel. Answers `memoryPreviewResult`
         * tagged [requestId]: ok, or `gone` when that preview isn't open any more.
         */
        function answerMemoryPreview(requestId, id, action, title, content, keywords) {
            const current = shown && shown.id === id && shown.dialog.open ? shown : null;
            const fields = current && controls(current.dialog);
            if (!fields) {
                kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: 'gone' });
                return;
            }
            try {
                if (action === 'save') {
                    if (!current.locked) setValue(fields.title, String(title));
                    setValue(fields.content, String(content));
                    setValue(fields.keywords, (Array.isArray(keywords) ? keywords : []).map(String).join(', '));
                    fields.save.click();
                } else if (action === 'retry') {
                    current.retried = true;
                    fields.retry.click();
                } else if (action === 'discard') {
                    fields.cancel.click();
                } else {
                    throw new Error('Unknown action ' + action);
                }
                kit.post('memoryPreviewResult', { requestId: requestId, ok: true });
            } catch (e) {
                kit.postError('answerMemoryPreview failed: ' + e, 'answerMemoryPreview');
                kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: 'failed' });
            }
        }

        return {
            actions: { answerMemoryPreview: answerMemoryPreview },
            onReady: onReady,
        };
    });
})();
