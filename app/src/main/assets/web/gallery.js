// TravelingTavern bridge part for a character's gallery: which pictures SillyTavern has of them, and deleting one. Injected by
// the app after voice-services.js and picture-request.js, whose helpers it uses, and before bridge.js, which calls the factory
// below once with its kit. SillyTavern's names come only from window.__ttSelectors.
//
// It only lists files and deletes one: no chat is read, changed or saved here, so it also works while a reply is written.
//
// "No answer", "SillyTavern answered with an error" and "no pictures" are never mixed up. Folder and file names are never
// logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const LIST_LIMIT_MS = 20000;
    const DELETE_LIMIT_MS = 20000;
    const NOT_SIGNED_IN = 401;
    const NO_SUCH_FILE = 404;
    /** What SillyTavern takes out of a folder's name. */
    const NOT_IN_A_FOLDER = /[/?<>\\:*|"\u0000-\u001f\u0080-\u009f]/g;

    /** Why there is no list; [why] is what the app is told. */
    function problem(why, message) {
        return Object.assign(new Error(message || why), { why: why });
    }

    (window.__ttBridgeParts = window.__ttBridgeParts || []).push(function (kit) {
        const S = window.__ttSelectors;
        const G = S.gallery;
        const P = S.pictures;
        const folderFor = window.__ttPictureRequest.folderFor;

        /** What SillyTavern answers to [body] at [path]. */
        async function ask(path, body, signal) {
            const response = await kit.postJson(kit.context(), path, body, signal).catch(function () { throw problem('noAnswer'); });
            if (!response.ok) throw problem(response.status === NOT_SIGNED_IN ? 'login' : 'failed', 'HTTP ' + response.status);
            return response.json().catch(function () { throw problem('failed', 'Not JSON'); });
        }

        function nameOf(character) {
            return String(character[S.character.name] || '');
        }

        /** The folder the user has set for character [id] in SillyTavern's own gallery; '' for none. */
        function ownFolder(ctx, id) {
            const settings = ctx[S.context.extensionSettings][G.settings];
            const folders = settings && settings[G.folders];
            const folder = folders && Object.prototype.hasOwnProperty.call(folders, id) ? folders[id] : '';
            return typeof folder === 'string' ? folder : '';
        }

        /** [name] as the folder is called on the server, which leaves out more than the app does; the same for capital letters. */
        function sameFolder(name) {
            return folderFor(name).replace(NOT_IN_A_FOLDER, '').replace(/[. ]+$/, '').toLowerCase();
        }

        /** The names [id] had before, without those that another character has now: the pictures there may be theirs. */
        function oldNames(ctx, id) {
            const taken = (ctx[S.context.characters] || [])
                .filter(function (other) { return other && other[S.character.id] !== id; })
                .map(function (other) { return sameFolder(nameOf(other)); });
            return kit.pictureProfiles().oldNamesOf(id).filter(function (name) { return taken.indexOf(sameFolder(name)) < 0; });
        }

        /** The folders with [character]'s pictures, as SillyTavern is asked for them. */
        function foldersOf(ctx, character) {
            const id = character[S.character.id];
            const name = nameOf(character);
            return oldNames(ctx, id).reduce(function (folders, old) {
                return folders.concat(old, folderFor(old));
            }, [ownFolder(ctx, id) || name, folderFor(name)]);
        }

        /** The pictures in [folder], newest first: `{ folder, files }`, with the folder's name on the server. */
        async function read(folder, signal) {
            const answers = await Promise.all([
                ask(G.namePath, { [G.nameToClean]: folder }, signal),
                ask(G.listPath, Object.assign({ [G.folder]: folder }, G.newestPictures), signal),
            ]);
            const name = answers[0] && answers[0][G.nameToClean];
            const files = answers[1];
            if (typeof name !== 'string' || !Array.isArray(files)) throw problem('failed', 'No list');
            return { folder: name, files: files.filter(function (file) { return typeof file === 'string' && file !== ''; }) };
        }

        /**
         * [folders] with each one once. Where capital letters make no difference, as on Windows, two names can be one folder: then
         * both have the same files.
         */
        function eachOnce(folders) {
            return folders.filter(function (one, i) {
                return folders.findIndex(function (other) {
                    return other.folder === one.folder ||
                        (other.folder.toLowerCase() === one.folder.toLowerCase() && other.files.join('/') === one.files.join('/'));
                }) === i;
            });
        }

        async function list(id) {
            const ctx = kit.context();
            const character = kit.cardInPage(ctx, id);
            if (!character) throw problem('failed', 'No character');
            const names = foldersOf(ctx, character).filter(function (name, i, all) { return name.trim() !== '' && all.indexOf(name) === i; });
            const folders = await window.__ttLimited(LIST_LIMIT_MS, new AbortController(), function (signal) {
                return Promise.all(names.map(function (name) { return read(name, signal); }));
            });
            // A name with nothing left of it is no folder.
            return eachOnce(folders.filter(function (one) { return one.folder !== ''; })).flatMap(function (one) {
                return one.files.map(function (file) { return P.folder + one.folder + '/' + file; });
            });
        }

        /**
         * All pictures SillyTavern has of character [id]. Answers `gallery` tagged [requestId]: ok, with their plain paths as `files`;
         * or `noAnswer`, `login` or `failed`. One folder that can't be read fails it all.
         */
        function requestGallery(requestId, id) {
            list(id).then(function (files) {
                kit.post('gallery', { requestId: requestId, ok: true, files: files });
            }, function (e) {
                kit.postError('Gallery not read: ' + (e && e.message));
                kit.post('gallery', { requestId: requestId, ok: false, error: (e && e.why) || 'noAnswer' });
            });
        }

        /** Deletes the file at the plain [path]; true once SillyTavern doesn't have it any more. */
        async function remove(path) {
            if (typeof path !== 'string' || !P.plainPath.test(path)) throw new Error('No picture');
            const response = await window.__ttLimited(DELETE_LIMIT_MS, new AbortController(), function (signal) {
                return kit.postJson(kit.context(), P.deletePath, { [P.deletedPath]: path }, signal);
            });
            if (!response.ok && response.status !== NO_SUCH_FILE) throw new Error('HTTP ' + response.status);
        }

        /** Deletes one picture's file, and nothing in any chat. Answers `galleryDeleted` tagged [requestId]. */
        function deleteFromGallery(requestId, path) {
            remove(path).then(function () {
                kit.post('galleryDeleted', { requestId: requestId, ok: true });
                kit.chatPictures().onFileDeleted(path);
            }, function (e) {
                // Not its message: the browser's own can name the address.
                kit.postError('Picture not deleted: ' + (/^HTTP \d+$/.test(e && e.message) ? e.message : e && e.name));
                kit.post('galleryDeleted', { requestId: requestId, ok: false });
            });
        }

        return { actions: { requestGallery: requestGallery, deleteFromGallery: deleteFromGallery } };
    });
})();
