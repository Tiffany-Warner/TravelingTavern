// TravelingTavern bridge part for a character's expression pictures, one per emotion: SillyTavern's own (its extension Character
// Expressions), so the desktop has the same ones. Injected by the app after character-import.js, picture-request.js and
// voice-services.js, whose helpers it uses, and before bridge.js, which calls the factory below once with its kit. SillyTavern's
// names come only from window.__ttSelectors.
//
// It lists, adds and deletes files, and points SillyTavern's setting to the old folder after a rename. No chat is read or changed.
//
// "No answer" and "SillyTavern answered with an error" are never "no pictures". SillyTavern answers an empty list also for a
// folder it couldn't read: the app asks again before it believes that. An upload is sent once. Names, folders, file names and
// paths are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const LIST_LIMIT_MS = 20000;
    const DELETE_LIMIT_MS = 20000;
    const UPLOAD_LIMIT_MS = 60000;
    const NOT_SIGNED_IN = 401;
    const NO_SUCH_FOLDER = 404;
    const EMOTION = /^[a-z]+$/;

    /** What went wrong; [why] is what the app is told. */
    function problem(why, message) {
        return Object.assign(new Error(message || why), { why: why });
    }

    /** What the file at [path] can be called, as SillyTavern's list gives it: 1.20.1 writes `#` and `?` as `%23` and `%3F`, 1.19.1 as they are. */
    function fileNames(path) {
        const file = String(path).replace(/\?t=\d+$/, '').split('/').pop();
        const plain = file.replace(/%23/g, '#').replace(/%3F/gi, '?');
        return plain === file ? [file] : [plain, file];
    }

    /** SillyTavern's own way to tell the emotion of a file. */
    function emotionOf(file) {
        return file.replace(/[-.].*$/, '').toLowerCase();
    }

    (window.__ttBridgeParts = window.__ttBridgeParts || []).push(function (kit) {
        const S = window.__ttSelectors;
        const E = S.expressions;
        const sameFolder = window.__ttPictureRequest.sameFolder;

        /** What is kept after a rename, one after another; a list waits for it. */
        let keeping = Promise.resolve();
        /** Ends with the upload that is on its way: a rename meanwhile has to find its picture. */
        let uploading = Promise.resolve();
        /** Renames whose folder isn't settled yet: a picture could land in the wrong one. */
        let unsettled = 0;

        function nameOf(character) {
            return String(character[S.character.name] || '');
        }

        /** How SillyTavern calls [character] in its setting: the avatar file without its ending. */
        function overrideName(character) {
            return String(character[S.character.id]).replace(/\.[^/.]+$/, '');
        }

        function overrideOf(ctx, character) {
            const all = ctx[S.context.extensionSettings][E.overrides];
            const name = overrideName(character);
            return Array.isArray(all) ? all.find(function (one) { return one && one[E.overrideName] === name; }) : undefined;
        }

        /** The folder set for [character] in SillyTavern; '' for none. */
        function ownFolder(ctx, character) {
            const own = overrideOf(ctx, character);
            return own && own[E.overrideFolder] ? String(own[E.overrideFolder]) : '';
        }

        /** The one place that says where [character]'s pictures are, as SillyTavern does. */
        function folderOf(ctx, character) {
            return ownFolder(ctx, character) || nameOf(character);
        }

        /** The folder of character [id]; throws when the page has no such character. */
        function folderFor(ctx, id) {
            const character = kit.cardInPage(ctx, id);
            const folder = character ? folderOf(ctx, character) : '';
            if (!folder) throw problem('failed', 'No character');
            return folder;
        }

        function check(response) {
            if (!response.ok) throw problem(response.status === NOT_SIGNED_IN ? 'login' : 'failed', 'HTTP ' + response.status);
        }

        function unanswered() {
            throw problem('noAnswer');
        }

        /** Every picture in [folder]: `[{ label, path }]`. */
        async function read(ctx, folder, signal) {
            const response = await fetch(E.listPath + '?' + new URLSearchParams({ [E.folder]: folder }), {
                headers: ctx[S.context.getRequestHeaders](), cache: 'no-store', signal: signal,
            }).catch(unanswered);
            check(response);
            const files = await response.json().catch(function (e) {
                // Anything else is a connection that broke off.
                throw e.name === 'SyntaxError' ? problem('failed', 'Not JSON') : problem('noAnswer');
            });
            if (!Array.isArray(files)) throw problem('failed', 'No list');
            return files.filter(function (file) { return file && typeof file[E.label] === 'string' && typeof file[E.path] === 'string'; })
                .map(function (file) { return { label: file[E.label], path: file[E.path] }; });
        }

        /** Answers [type] tagged [requestId] with what [work] comes to: ok with its fields, or `noAnswer`, `login` or `failed`. */
        function answer(type, requestId, work) {
            Promise.resolve().then(work).then(function (fields) {
                kit.post(type, Object.assign({ requestId: requestId, ok: true }, fields));
            }, function (e) {
                // Not its message, unless it is ours: the browser's own can name the address.
                kit.postError('Expression pictures: ' + (e && e.why ? e.message : e && e.name));
                kit.post(type, { requestId: requestId, ok: false, error: (e && e.why) || 'noAnswer' });
            });
        }

        /** SillyTavern's own extension asks the chat's AI for emotions. Only read here, never changed. */
        function asksAi(ctx) {
            const settings = ctx[S.context.extensionSettings];
            const off = settings[E.disabledExtensions];
            if (Array.isArray(off) && off.indexOf(E.extension) >= 0) return false;
            return Number((settings[E.settings] || {})[E.api]) === E.mainApi;
        }

        /**
         * All expression pictures of character [id], whatever their names. Answers `expressions` with them as `files`, and with
         * `asksAi`.
         */
        function requestExpressions(requestId, id) {
            answerList(requestId, function (ctx) { return folderFor(ctx, id); });
        }

        /** The same for the folder called [name], where SillyTavern puts the pictures that come with a card of that name. */
        function requestExpressionsNamed(requestId, name) {
            answerList(requestId, function () { return name; });
        }

        function answerList(requestId, folderIn) {
            answer('expressions', requestId, async function () {
                // Not part of the limit: a rename can wait for an upload.
                await keeping;
                return window.__ttLimited(LIST_LIMIT_MS, new AbortController(), async function (signal) {
                    const ctx = kit.context();
                    return { files: await read(ctx, folderIn(ctx), signal), asksAi: asksAi(ctx) };
                });
            });
        }

        /**
         * Adds the file the app handed over as [requestId], [size] bytes long, as character [id]'s picture for [emotion]. SillyTavern
         * first deletes the one with that plain name: the caller has told the user. Sent once; answers `expressionResult`.
         */
        function addExpression(requestId, id, emotion, size) {
            answer('expressionResult', requestId, async function () {
                const file = kit.handedFile().takeFile(requestId, size);
                if (!file) throw problem('failed', 'File not complete');
                if (!EMOTION.test(emotion) || !Object.hasOwn(E.types, file.type)) throw problem('failed', 'No such picture');
                if (unsettled) throw problem('failed', 'Renamed meanwhile');
                const ctx = kit.context();
                const form = new FormData();
                form.append(E.folder, folderFor(ctx, id));
                form.append(E.label, emotion);
                form.append(E.fileName, emotion);
                form.append(E.file, new File([file.content], emotion + '.' + file.type, { type: E.types[file.type] }));
                const upload = kit.whileAsking(function () {
                    return window.__ttLimited(UPLOAD_LIMIT_MS, file.controller, async function (signal) {
                        check(await fetch(E.uploadPath, {
                            method: 'POST', body: form, cache: 'no-cache', signal: signal,
                            headers: ctx[S.context.getRequestHeaders]({ [E.withoutContentType]: true }),
                        }).catch(unanswered));
                    });
                });
                uploading = upload.catch(function () {});
                await upload;
            });
        }

        /**
         * Deletes character [id]'s pictures for [emotion] at [paths], as the list gave them, one by one and by their exact names.
         * Answers `expressionResult`; ok too when SillyTavern didn't have them any more.
         */
        function removeExpression(requestId, id, emotion, paths) {
            answer('expressionResult', requestId, async function () {
                const names = paths.flatMap(fileNames);
                if (!names.length || names.some(function (name) { return emotionOf(name) !== emotion; })) throw problem('failed', 'Not of that emotion');
                const ctx = kit.context();
                const folder = folderFor(ctx, id);
                await window.__ttLimited(DELETE_LIMIT_MS, new AbortController(), async function (signal) {
                    for (const name of names) {
                        const body = { [E.folder]: folder, [E.label]: emotion, [E.fileName]: name.replace(/\.[^.]*$/, '') };
                        const response = await kit.postJson(ctx, E.deletePath, body, signal).catch(unanswered);
                        if (response.status !== NO_SUCH_FOLDER) check(response);
                    }
                });
            });
        }

        /**
         * After a rename in the app: SillyTavern leaves the pictures in the folder with [oldName]. When character [id] has no folder
         * set, that one has pictures and the new name's has none, SillyTavern's own setting is pointed to it. Not when another
         * character has the old name: the pictures may be theirs. Never throws, and the rename doesn't wait for it.
         */
        function keepExpressions(id, oldName) {
            unsettled++;
            keeping = keeping.then(function () { return uploading; }).then(function () { return keep(id, String(oldName || '')); }).catch(function (e) {
                kit.postError('Expression pictures not kept: ' + (e && e.why ? e.message : e && e.name));
            }).then(function () { unsettled--; });
        }

        async function keep(id, oldName) {
            const ctx = kit.context();
            const character = kit.cardInPage(ctx, id);
            if (!character || !oldName || ownFolder(ctx, character)) return;
            const others = (ctx[S.context.characters] || []).filter(function (other) { return other && other[S.character.id] !== id; });
            const old = sameFolder(oldName);
            if (oldName === nameOf(character) || others.some(function (other) { return sameFolder(nameOf(other)) === old; })) return;
            const found = await window.__ttLimited(LIST_LIMIT_MS, new AbortController(), function (signal) {
                return Promise.all([read(ctx, oldName, signal), read(ctx, nameOf(character), signal)]);
            });
            // Also when both names are one folder for the server. The user may have set one meanwhile.
            if (!found[0].length || found[1].length || ownFolder(ctx, character)) return;
            pointTo(ctx, character, oldName);
        }

        /** Sets [character]'s folder to [folder], as SillyTavern's own field does; every other entry stays. */
        function pointTo(ctx, character, folder) {
            const settings = ctx[S.context.extensionSettings];
            const own = overrideOf(ctx, character);
            if (own) own[E.overrideFolder] = folder;
            else {
                if (!Array.isArray(settings[E.overrides])) settings[E.overrides] = [];
                settings[E.overrides].push({ [E.overrideName]: overrideName(character), [E.overrideFolder]: folder });
            }
            ctx[S.context.saveSettingsDebounced]();
        }

        return {
            expressionPictures: { keepAfterRename: keepExpressions },
            actions: {
                requestExpressions: requestExpressions, requestExpressionsNamed: requestExpressionsNamed,
                addExpression: addExpression, removeExpression: removeExpression,
            },
        };
    });
})();
