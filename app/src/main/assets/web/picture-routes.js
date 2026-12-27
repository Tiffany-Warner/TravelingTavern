// TravelingTavern bridge part for pictures: the two ways that go through SillyTavern's own code. A picture made with what is
// set up under Image Generation in full SillyTavern, and the moment described by another connection profile than the
// chat's. Injected by the app before pictures.js, which uses both. SillyTavern's names come only from window.__ttSelectors.
//
// SillyTavern's picture setup is never changed or saved here. A connection profile that is gone is an error: nothing falls
// back to the chat AI, which could be the more expensive one.
//
// Prompts, descriptions, paths and what a service said are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** What a browser says when a request got no answer at all, or lost it halfway. */
    const NO_ANSWER = /failed to fetch|network ?error|load failed/i;

    window.__ttPictureRoutes = function (kit) {
        const S = window.__ttSelectors;
        const F = S.fullPictures;
        const P = S.apiConnection.profiles;
        const requests = window.__ttPictureRequest;

        // ---- A picture with full SillyTavern's setup

        /** Notes each new toast until `end`. */
        function watchToasts() {
            const T = S.toasts;
            const kinds = [T.error, T.warning, T.info];
            const all = kinds.join(',');
            const old = new WeakSet(document.querySelectorAll(all));
            const seen = [];
            const take = function (changes) {
                changes.forEach(function (change) {
                    Array.from(change.addedNodes).forEach(function (node) {
                        if (typeof node.matches !== 'function') return;
                        Array.from(node.querySelectorAll(all)).concat(node.matches(all) ? [node] : []).forEach(function (toast) {
                            // SillyTavern moves a toast around: each counts once.
                            if (old.has(toast)) return;
                            old.add(toast);
                            const title = toast.querySelector(T.title);
                            const message = toast.querySelector(T.message);
                            seen.push({ kind: kinds.find(function (kind) { return toast.matches(kind); }), title: title ? title.textContent.trim() : '', text: message ? message.textContent : '' });
                        });
                    });
                });
            };
            const watcher = new MutationObserver(take);
            watcher.observe(document.body, { childList: true, subtree: true });
            return {
                /** The newest with [title]: what the command ends with. Others in the page have nothing to do with the picture. */
                last: function (title) {
                    take(watcher.takeRecords());
                    return seen.filter(function (toast) { return toast.title === title; }).pop() || null;
                },
                end: function () { watcher.disconnect(); },
            };
        }

        /**
         * Runs SillyTavern's own command for a picture of [text], which must be a whole sentence: a single word like "face" would
         * have it ask the chat AI. [signal] ends it. Answers `{ path }`, or as [readAnswer] in picture-request.js `{ words, isMute }` or
         * `{ isLost }`; or `{ isNotSetUp }`, nothing was asked; or `{ isStopped }`, by SillyTavern's own Stop.
         */
        async function askSetup(text, signal) {
            const parser = kit.context()[S.context.slashCommandParser];
            const command = parser && parser.commands ? parser.commands[F.command] : null;
            const settings = kit.context()[S.context.extensionSettings][F.settings];
            if (!command || !settings) return { isNotSetUp: true };
            const toasts = watchToasts();
            try {
                const before = {};
                F.changedMeanwhile.forEach(function (name) { before[name] = settings[name]; });
                const running = command.callback(Object.assign({}, F.args, { [F.abortSource]: signal }), text);
                // It has read them by now. Left as they are, any save of the settings would keep them for minutes, or for good.
                Object.assign(settings, before);
                const path = await running;
                if (typeof path === 'string' && path) {
                    return F.picturePath.test(path) ? { path: addressOf(path) } : { words: null };
                }
                return whyNot(toasts, signal);
            } finally {
                toasts.end();
            }
        }

        function whyNot(toasts, signal) {
            if (signal.aborted) return { isLost: true };
            const said = toasts.last(F.toastTitle);
            if (!said) {
                // The one that says it isn't set up is the only one without a title.
                const untitled = toasts.last('');
                return untitled && untitled.kind === S.toasts.warning ? { isNotSetUp: true } : { words: null };
            }
            if (said.kind === S.toasts.info) return { isStopped: true };
            // Another chat was opened, when the picture was there already.
            if (said.kind === S.toasts.warning) return { isLost: true };
            // SillyTavern's own sentence, an empty line, then the reason. Without that line it is about what comes after the
            // service's answer, most often the upload.
            const parts = said.text.split(/\n\s*\n/);
            const reason = parts.slice(1).join(' ').trim().replace(/^(?:Error: *)+/, '');
            if (parts.length < 2 || NO_ANSWER.test(reason)) return { isLost: true };
            const words = requests.shortWords(reason);
            return { words: words, isMute: words === null };
        }

        /** [path] as an address: a name with `#` in it wouldn't be found. Newer versions of SillyTavern have done that already. */
        function addressOf(path) {
            return path.replace(/#/g, '%23');
        }

        // ---- The moment, described by a connection profile

        /** The connection profiles that can be asked, `{ id, name }`; none while SillyTavern's Connection Manager is off. */
        function connectionProfiles() {
            try {
                return kit.context()[F.profileRequests][F.supportedProfiles]().map(function (profile) {
                    return { id: String(profile[P.id]), name: String(profile[P.name]) };
                });
            } catch (e) {
                return [];
            }
        }

        function hasProfile(id) {
            return connectionProfiles().some(function (profile) { return profile.id === id; });
        }

        /** Asks connection profile [id], once, with [messages]; its answer's text. Rejects with what went wrong itself. */
        async function askProfile(id, messages, replyLength, signal) {
            try {
                const answer = await kit.context()[F.profileRequests][F.sendRequest](id, messages, replyLength, Object.assign({}, F.requestOptions, { [F.signal]: signal }));
                return String((answer && answer[F.content]) || '');
            } catch (e) {
                const cause = (e && e.cause) || e;
                throw cause && cause.message === F.nothingSaid ? new Error('') : cause;
            }
        }

        return { askSetup: askSetup, connectionProfiles: connectionProfiles, hasProfile: hasProfile, askProfile: askProfile };
    };
})();
