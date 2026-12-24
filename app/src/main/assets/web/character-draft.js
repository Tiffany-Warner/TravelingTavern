// TravelingTavern bridge part for Draft with AI (the character form). Injected by the app before
// bridge.js, which calls the factory below once with its kit and adds the returned actions to
// window.__ttBridge. SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// `draftCharacter` (always a user's tap) sends one request to the connected model with SillyTavern's
// generateRawData, which touches neither the chat nor the preset's prompts, and answers one
// `characterDraft`: the raw text with what is known about its end, or why there is none. It never asks
// twice. `stopDraft` ends the draft it names and nothing else.
//
// The answer, the prompt and the service's own words travel only in that one message: they are never
// logged, posted as an error or stored.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const D = S.draft;
        const A = S.apiConnection;
        /** The service's words can quote the whole request. */
        const WORDS_MAX = 300;
        const COUNT_LIMIT_MS = 5000;
        /** SillyTavern opens its quota pop-up only once it has loaded the text for it. */
        const LATE_POPUP_MS = 30000;
        /** What a browser says when a request got no answer at all, or lost it halfway. */
        const NO_ANSWER = /failed to fetch|network ?error|load failed/i;
        /** Errors of the page's own code: their text isn't the service's. */
        const PAGE_ERRORS = ['TypeError', 'ReferenceError', 'SyntaxError', 'RangeError'];
        const STATUS_ONLY = /^Got response status (\d+)$/;

        /** The one draft being made: `{ id, stopped }`, or null. */
        let running = null;
        /** Pop-ups already closed, so two watchers never answer the same one. */
        const closed = new WeakSet();
        /** The page is being reloaded: its requests end first, a moment before it goes. */
        let leaving = false;
        window.addEventListener('beforeunload', function () { leaving = true; });

        /**
         * Answers `characterDraft` tagged [requestId]. [minimumLength]: the reply length asked for, unless
         * the user's own is larger. Errors: `noModel`, `busy` (a reply runs or isn't saved yet, or another
         * draft is being made), `stopped`, `noAnswer` (the request itself got none), `reloaded` or `failed`.
         */
        function draftCharacter(requestId, systemPrompt, prompt, minimumLength) {
            if (running) {
                answer(requestId, { ok: false, error: 'busy' });
                return;
            }
            leaving = false;
            const draft = running = { id: requestId, stopped: false };
            write(draft, String(systemPrompt), String(prompt), Number(minimumLength)).catch(function () {
                return { ok: false, error: 'failed' };
            }).then(function (result) {
                running = null;
                answer(requestId, result);
            });
        }

        /** Stops draft [requestId] if it is the one running. Only its request listens to this event while no reply runs. */
        function stopDraft(requestId) {
            if (!running || running.id !== requestId) return;
            running.stopped = true;
            emitStop();
        }

        function emitStop() {
            const ctx = kit.context();
            if (ctx) ctx[S.context.eventSource].emit(ctx[S.context.eventTypes][D.stoppedEvent]);
        }

        function answer(requestId, result) {
            kit.post('characterDraft', Object.assign({ requestId: requestId }, result));
        }

        async function write(draft, systemPrompt, prompt, minimumLength) {
            const script = await kit.scriptModule();
            const popups = await kit.popupModule();
            // Nothing below waits before the request goes out, so what is checked here still holds then.
            const ctx = kit.context();
            if (draft.stopped) return { ok: false, error: 'stopped' };
            if (!ctx || !kit.modelConnected(ctx)) return { ok: false, error: 'noModel' };
            if (kit.replyRunning(ctx)) return { ok: false, error: 'busy' };
            const length = replyLength(ctx, script, minimumLength);
            const events = ctx[S.context.eventSource];
            const stoppedEvent = ctx[S.context.eventTypes][D.stoppedEvent];
            function onStopped() { draft.stopped = true; }
            events.on(stoppedEvent, onStopped);
            const page = watchPage(popups);
            try {
                const data = await ctx[D.generate]({ systemPrompt: systemPrompt, prompt: prompt, responseLength: length });
                return await readAnswer(ctx, data, length);
            } catch (e) {
                if (draft.stopped) return { ok: false, error: 'stopped' };
                return readError(ctx, e, page.errorText());
            } finally {
                events.removeListener(stoppedEvent, onStopped);
                page.end();
            }
        }

        function isChat(ctx) {
            return ctx[S.model.mainApi] === A.chatApi;
        }

        /**
         * The user's own reply length or [minimum], whichever is larger. Outside Chat Completion the
         * reply shares the model's memory with the request, so [minimum] is at most half of that.
         */
        function replyLength(ctx, script, minimum) {
            if (isChat(ctx)) return Math.max(Number(ctx[A.chatSettings][D.chatLength]) || 0, minimum);
            const half = Math.floor(Number(ctx[D.contextSize]) / 2);
            return Math.max(Number(script[D.otherLength]) || 0, half > 0 ? Math.min(minimum, half) : minimum);
        }

        async function readAnswer(ctx, data, length) {
            const text = ctx[D.extractText](data);
            const result = { ok: true, text: typeof text === 'string' ? text : '', finish: finishOf(data), thinking: await hasThinking(data), length: length };
            // Not every service says how the answer ended: its size then tells (the app decides).
            if (!result.finish && result.text) result.tokens = await countTokens(ctx, result.text);
            return result;
        }

        /** `length` when the answer was cut off at its limit, `other` for any other known end, null when not told. */
        function finishOf(data) {
            if (!data || typeof data !== 'object') return null;
            const choice = Array.isArray(data.choices) ? data.choices[0] : null;
            const reason = (choice && choice.finish_reason) || data.done_reason || data.stop_type;
            if (data.stopped_limit === true || D.cutOffReasons.indexOf(String(reason).toLowerCase()) >= 0) return 'length';
            return reason ? 'other' : null;
        }

        /** The model sent thinking apart from its answer. Unknown counts as no. */
        async function hasThinking(data) {
            try {
                const module = await import(new URL(D.reasoningModulePath, location.href).href);
                const thinking = module[D.extractThinking](data, { ignoreShowThoughts: true });
                return typeof thinking === 'string' && thinking.trim().length > 0;
            } catch (e) {
                return false;
            }
        }

        /** [text]'s tokens, or null when SillyTavern doesn't say within [COUNT_LIMIT_MS]. */
        function countTokens(ctx, text) {
            return new Promise(function (resolve) {
                const timer = setTimeout(function () { resolve(null); }, COUNT_LIMIT_MS);
                Promise.resolve(ctx[S.context.getTokenCountAsync](text)).then(Number, function () { return 0; }).then(function (count) {
                    clearTimeout(timer);
                    resolve(count > 0 ? count : null);
                });
            });
        }

        /** What is known about a request that failed with [error]; [toast]: SillyTavern's error message meanwhile, or null. */
        function readError(ctx, error, toast) {
            const thrown = error instanceof Error;
            const message = thrown ? String(error.message) : '';
            if (thrown && NO_ANSWER.test(message)) return { ok: false, error: leaving ? 'reloaded' : 'noAnswer' };
            const statusOnly = STATUS_ONLY.exec(message);
            // SillyTavern's quota error reads "[object Object]", but only for Chat Completion.
            const nothingSaid = !message || PAGE_ERRORS.indexOf(error.name) >= 0 || message === 'undefined' || !!statusOnly || (message === D.quotaMessage && !isChat(ctx));
            const words = thrown ? (nothingSaid ? null : wordsIn(message)) : wordsIn(error);
            return {
                ok: false,
                error: 'failed',
                status: statusIn(error),
                serverStatus: statusOnly ? Number(statusOnly[1]) : null,
                words: (words || toast || '').slice(0, WORDS_MAX) || null,
            };
        }

        /** The service's status, which only comes in the error object some APIs throw. */
        function statusIn(error) {
            const status = error && typeof error === 'object' ? error.status : null;
            return typeof status === 'number' && status >= 400 && status < 600 ? status : null;
        }

        /** The message in [value]: an error object, JSON text holding one, or the text itself. */
        function wordsIn(value, depth) {
            const level = depth || 0;
            if (level > 4 || value === null || value === undefined) return null;
            if (typeof value === 'string') {
                const text = value.trim();
                if (/^[{[]/.test(text)) {
                    try {
                        return wordsIn(JSON.parse(text), level + 1) || text;
                    } catch (e) {
                        return text;
                    }
                }
                return text || null;
            }
            if (typeof value !== 'object') return null;
            if (Array.isArray(value)) return wordsIn(value[0], level + 1);
            return D.errorFields.reduce(function (found, field) { return found || wordsIn(value[field], level + 1); }, null);
        }

        /**
         * Watches the page while a draft is made: keeps the text of the first error toast that appears
         * (SillyTavern moves older ones around, so those are left out), and answers every new pop-up that
         * has only an OK button, which nobody sees in the app and which can hold up SillyTavern.
         */
        function watchPage(popups) {
            const Popup = popups[S.popups.popup];
            const textType = popups[S.popups.types][S.popups.textType];
            const T = S.toasts;
            const oldToasts = new WeakSet(document.querySelectorAll(T.error));
            const oldPopups = new WeakSet(openPopups(Popup));
            let words = null;
            function onChange(changes) {
                changes.forEach(function (change) {
                    Array.from(change.addedNodes).forEach(function (node) {
                        if (words || typeof node.matches !== 'function') return;
                        const toasts = Array.from(node.querySelectorAll(T.error)).concat(node.matches(T.error) ? [node] : []);
                        const toast = toasts.find(function (t) { return !oldToasts.has(t); });
                        const message = toast ? toast.querySelector(T.message) : null;
                        if (message) words = message.textContent.trim() || null;
                    });
                });
                openPopups(Popup).forEach(function (popup) { if (!oldPopups.has(popup)) closeNotice(popup, textType); });
            }
            const watcher = new MutationObserver(onChange);
            watcher.observe(document.body, { childList: true, subtree: true });
            return {
                errorText: function () {
                    onChange(watcher.takeRecords());
                    return words;
                },
                end: function () { setTimeout(function () { watcher.disconnect(); }, LATE_POPUP_MS); },
            };
        }

        function openPopups(Popup) {
            const util = Popup ? Popup[S.popups.util] : null;
            return util && Array.isArray(util[S.popups.list]) ? util[S.popups.list].slice() : [];
        }

        /** Presses OK in [popup] when that is the only thing one can do in it. */
        function closeNotice(popup, textType) {
            const dialog = popup[S.popups.dialog];
            if (closed.has(popup) || !dialog || !dialog.isConnected || dialog.hasAttribute(S.popups.closing)) return;
            const buttons = Array.from(dialog.querySelectorAll(S.popups.buttons)).filter(function (b) { return b.style.display !== 'none'; });
            if (buttons.length !== 1 || !buttons[0].matches(S.popups.okButton) || popup[S.popups.type] !== textType) return;
            closed.add(popup);
            popup[S.popups.pressOk]();
        }

        return { actions: { draftCharacter: draftCharacter, stopDraft: stopDraft } };
    });
})();
