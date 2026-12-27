// TravelingTavern bridge part for the pictures that are in a chat: the arrows on one with several, the app's large view
// and Delete. Injected by the app before pictures.js, which calls the factory below once with its kit.
// SillyTavern's names come only from window.__ttSelectors.
//
// Which picture shows, what the message says and the picture's title always change together: the text is what the chat
// AI reads. Deleting takes a picture out of the chat first; its file goes only once the chat is saved without it.
//
// A picture that can't be shown has a tile in its place. Its img doesn't say why, so the server is asked once whether the file
// is still there, and only its "no such file" counts as deleted.
//
// Descriptions and paths are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const POLL_MS = 500;
    /** After the last tap on an arrow. */
    const SAVE_AFTER_MS = 1000;
    const SAVE_LIMIT_MS = 55000;
    const DELETE_LIMIT_MS = 30000;
    const FILE_LIMIT_MS = 10000;
    const NO_SUCH_FILE = 404;
    const PAGES_CLASS = 'tt-picture-pages';
    const MISSING_CLASS = 'tt-picture-missing';
    const MISSING_ICON = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M21,5v6.59l-3,-3.01 -4,4.01 -4,-4 -4,4 -3,-3.01V5c0,-1.1 0.9,-2 2,-2h14c1.1,0 2,0.9 2,2zM18,11.42l3,3.01V19c0,1.1 -0.9,2 -2,2H5c-1.1,0 -2,-0.9 -2,-2v-6.58l3,2.99 4,-4 4,4z"/></svg>';
    const MISSING_TEXTS = { deleted: 'Picture deleted', notLoaded: "Couldn't load the picture", retry: 'Retry' };
    /** Makes a retry another address for the browser, so it can't answer from what it kept. */
    const RETRY_PARAM = 'tt-try';
    const ARROWS = { back: 'M15.41,7.41L14,6l-6,6 6,6 1.41,-1.41L10.83,12z', on: 'M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z' };

    /** [shared], from pictures.js: `{ messages, isPicture, filesOf, isSameChat, isFree, isSaving, safely, pause, draw, el, button, onDeleted }`. */
    window.__ttPictureView = function (kit, shared) {
        const S = window.__ttSelectors;
        const P = S.pictures;
        const M = S.message;

        /** The change that is saved next: `{ chat }`, or null. */
        let saving = null;
        /** The img elements whose failures are looked into. */
        const watched = new WeakSet();
        /** The plain paths of files that were deleted in the gallery: the browser may still have them, and a message still names them. */
        const deletedFiles = new Set();
        /** The img elements that are taken for failed because of that. */
        const hidden = new WeakSet();
        /** The chat is being saved here. */
        let isWriting = false;

        /** The index of the picture message sent at [sendDate] in the open chat; -1 when it isn't there. */
        function find(sendDate) {
            return shared.messages().findIndex(function (message) {
                return shared.isPicture(message) && String(message[M.sendDate]) === String(sendDate);
            });
        }

        function shownIndex(message) {
            const index = Number(message[M.extra][P.mediaIndex]) || 0;
            return index >= 0 && index < shared.filesOf(message).length ? index : 0;
        }

        /** Makes picture [index] the one [message] shows, with its text. */
        function setShown(message, index) {
            message[M.extra][P.mediaIndex] = index;
            const file = shared.filesOf(message)[index];
            const text = window.__ttPictureRequest.movedText(message[M.text], String((file && file[P.mediaTitle]) || ''));
            if (text !== null) message[M.text] = text;
            keepSwipe(message);
        }

        /** The version of [message] that shows says the same as the message: SillyTavern goes back to it. */
        function keepSwipe(message) {
            const at = Number(message[M.swipeId] || 0);
            if (Array.isArray(message[M.swipes]) && at < message[M.swipes].length) message[M.swipes][at] = message[M.text];
            const info = Array.isArray(message[M.swipeInfo]) ? message[M.swipeInfo][at] : null;
            if (info) info[M.extra] = JSON.parse(JSON.stringify(message[M.extra]));
        }

        function redraw(message) {
            const id = shared.messages().indexOf(message);
            if (id >= 0) kit.context()[P.redrawMessage](id, message);
            shared.draw();
        }

        /** Shows picture [index] of [message], and saves that a moment later. */
        function show(message, index) {
            if (index < 0 || index >= shared.filesOf(message).length || index === shownIndex(message)) return;
            setShown(message, index);
            redraw(message);
            saveSoon();
        }

        function saveSoon() {
            const mine = saving = { chat: kit.openChat() };
            setTimeout(function () { shared.safely(function () { saveNow(mine).catch(function (e) { kit.postError('Picture not switched: ' + (e && e.name)); }); }); }, SAVE_AFTER_MS);
        }

        async function saveNow(mine) {
            const script = await kit.scriptModule();
            const isWanted = function () { return saving === mine && shared.isSameChat(kit.openChat(), mine.chat); };
            while (isWanted() && (!shared.isFree(script) || shared.isSaving())) await shared.pause(POLL_MS);
            if (!isWanted()) return;
            saving = null;
            await save(SAVE_LIMIT_MS);
        }

        async function save(limit) {
            isWriting = true;
            try {
                kit.noteChatWrite();
                return await window.__ttSaveChat(kit, Date.now() + limit);
            } finally {
                isWriting = false;
            }
        }

        // ---- The large view

        /** What the app shows of [message]. */
        function viewOf(message) {
            const chat = kit.openChat();
            return {
                characterId: chat.characterId, chatFile: chat.chatFile, sendDate: String(message[M.sendDate]), name: String(message[M.name] || ''),
                index: shownIndex(message), messageId: shared.messages().indexOf(message), isHidden: !!message[M.isSystem],
                pictures: shared.filesOf(message).map(function (file) {
                    return { path: String(file[P.mediaUrl] || ''), shows: String(file[P.mediaTitle] || '') };
                }),
            };
        }

        /** A tap on [message]; true when it is one of our pictures, which the app then shows large. */
        function onTapped(message) {
            if (!shared.isPicture(message) || shared.filesOf(message).length === 0 || !kit.openChat()) return false;
            kit.post('pictureOpened', viewOf(message));
            return true;
        }

        function indexOf(message, path) {
            return shared.filesOf(message).findIndex(function (file) { return file[P.mediaUrl] === path; });
        }

        /** The app's large view went to the picture at [path] of the message sent at [sendDate]. */
        function showPicture(characterId, chatFile, sendDate, path) {
            if (!shared.isSameChat(kit.openChat(), { characterId: characterId, chatFile: chatFile })) return;
            const message = shared.messages()[find(sendDate)];
            if (message) shared.safely(function () { show(message, indexOf(message, path)); });
        }

        // ---- Deleting

        /**
         * Deletes the picture at [path] of the message sent at [sendDate]; its only one with the whole message. Answers
         * `pictureDeleted` tagged [requestId]: ok, with what is left as `picture`; or `stale`, `loading`, `notLoaded`, `busy`
         * and `failed`, and then everything is as it was.
         */
        function deletePicture(requestId, characterId, chatFile, sendDate, path) {
            remove({ characterId: characterId, chatFile: chatFile }, sendDate, path).catch(function (e) {
                kit.postError('Picture not deleted: ' + (e && e.name));
                return { error: 'failed' };
            }).then(function (result) {
                kit.post('pictureDeleted', Object.assign({ requestId: requestId, ok: !result.error }, result));
            });
        }

        async function remove(chat, sendDate, path) {
            const script = await kit.scriptModule();
            const error = kit.replies().refusal(chat);
            if (error && error !== 'notConnected') return { error: error };
            if (kit.isEditingMessage() || !shared.isFree(script) || shared.isSaving()) return { error: 'busy' };
            const id = find(sendDate);
            const message = shared.messages()[id];
            const at = message ? indexOf(message, path) : -1;
            if (at < 0) return { error: 'stale' };
            if (shared.filesOf(message).length === 1) {
                // Its file goes with it (pictures.js, beforeDelete).
                kit.noteChatWrite();
                await kit.deleteMessage(id);
                return {};
            }
            return await takeOut(message, id, at);
        }

        /** Takes picture [at] out of [message], and puts it back when the chat can't be saved without it. */
        async function takeOut(message, id, at) {
            const extra = message[M.extra];
            const before = { media: extra[P.media], index: shownIndex(message), text: message[M.text] };
            const path = shared.filesOf(message)[at][P.mediaUrl];
            const isElsewhere = window.__ttIsInAnotherChat(kit, id);
            extra[P.media] = shared.filesOf(message).filter(function (_, i) { return i !== at; });
            const next = before.index > at ? before.index - 1 : before.index;
            setShown(message, Math.min(next, extra[P.media].length - 1));
            redraw(message);
            saving = null;
            const isSaved = await save(DELETE_LIMIT_MS).catch(function (e) {
                kit.postError('Chat not saved without a picture: ' + (e && e.name));
                return false;
            });
            if (!isSaved) {
                // A picture that came meanwhile stays.
                const added = extra[P.media].filter(function (file) { return before.media.indexOf(file) < 0; });
                extra[P.media] = before.media.concat(added);
                extra[P.mediaIndex] = before.index;
                message[M.text] = before.text;
                keepSwipe(message);
                redraw(message);
                return { error: 'failed' };
            }
            shared.onDeleted(path);
            const isUsed = shared.messages().some(function (other) { return indexOf(other, path) >= 0; });
            if (!isElsewhere && !isUsed) deleteFile(path);
            return shared.messages().indexOf(message) >= 0 ? { picture: viewOf(message) } : {};
        }

        /** Deletes one of our files; nobody waits for it. */
        function deleteFile(path) {
            if (!P.ownFile.test(path) && !P.setupFile.test(path)) return;
            window.__ttLimited(DELETE_LIMIT_MS, new AbortController(), function (signal) {
                return kit.postJson(kit.context(), P.deletePath, { [P.deletedPath]: path }, signal);
            }).then(function (response) {
                if (!response.ok && response.status !== 404) kit.postError('Picture file not deleted: ' + response.status);
            }).catch(function (e) { kit.postError('Picture file not deleted: ' + (e && e.name)); });
        }

        /** Message [id] is about to be deleted. Returns what then deletes its files, or null ([__ttFilesOfDeleted]). */
        function beforeDelete(id) {
            const pathsOf = function (message) {
                return shared.isPicture(message) ? shared.filesOf(message).map(function (file) { return file[P.mediaUrl]; }) : [];
            };
            return window.__ttFilesOfDeleted(kit, id, pathsOf, shared.isFree, deleteFile);
        }

        // ---- The arrows

        function arrow(name, path, parent, step) {
            const button = shared.button('tt-picture-page', parent, function () {
                const message = messageOf(parent);
                if (message) show(message, shownIndex(message) + step);
            });
            button.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="' + path + '"/></svg>';
            button.setAttribute('aria-label', name);
            return button;
        }

        /** The message that [pages] is drawn on now: SillyTavern can number it anew. */
        function messageOf(pages) {
            const element = pages.closest(S.chatScreen.message);
            const message = element ? shared.messages()[Number(element.getAttribute(S.chatScreen.messageIdAttr))] : null;
            return shared.isPicture(message) ? message : null;
        }

        /** Puts "2 of 3" with its arrows on [card], which shows [message], when there is more than one. */
        function drawPages(card, message) {
            let pages = card.querySelector('.' + PAGES_CLASS);
            const count = shared.filesOf(message).length;
            if (count < 2) {
                if (pages) pages.remove();
                return;
            }
            if (!pages) {
                pages = shared.el('div', PAGES_CLASS, card);
                arrow('Previous picture', ARROWS.back, pages, -1);
                shared.el('span', 'tt-picture-page-number', pages).setAttribute('role', 'status');
                arrow('Next picture', ARROWS.on, pages, 1);
                // A tap beside an arrow is no tap on the picture.
                pages.addEventListener('click', function (event) { event.stopPropagation(); });
            }
            const index = shownIndex(message);
            const text = (index + 1) + ' of ' + count;
            if (pages.children[1].textContent !== text) pages.children[1].textContent = text;
            setDisabled(pages.children[0], index === 0);
            setDisabled(pages.children[2], index === count - 1);
        }

        // ---- A picture that can't be shown

        /** The tile that stands in [card] while [image], the file at [path], can't be shown; clean-theme.css shows it only then. */
        function drawMissing(card, image, path) {
            if (image && !watched.has(image)) watch(card, image);
            if (!card.querySelector('.' + MISSING_CLASS)) addTile(card);
            if (image) hideDeleted(card, image, path);
        }

        /** Without this a picture deleted in the gallery would stay until the page is loaded again. The message isn't changed. */
        function hideDeleted(card, image, path) {
            if (hidden.has(image) || !deletedFiles.has(plainPath(path))) return;
            hidden.add(image);
            const hide = function () {
                image.classList.add(P.failedClass);
                setReason(card, 'deleted');
            };
            // SillyTavern takes the class away once the picture has loaded, which its listener does before this one.
            image.addEventListener('load', hide);
            hide();
        }

        /** [path] as the file is called on the server: SillyTavern 1.20.1 writes two signs of it in another way. */
        function plainPath(path) {
            return path.replace(/^\//, '').replace(/%23/g, '#').replace(/%3F/gi, '?');
        }

        /** The gallery deleted the file at the plain [path]. */
        function onFileDeleted(path) {
            deletedFiles.add(path);
            shared.draw();
        }

        function addTile(card) {
            const tile = shared.el('div', MISSING_CLASS, card);
            shared.el('span', 'tt-picture-missing-icon', tile).innerHTML = MISSING_ICON;
            shared.el('span', 'tt-picture-missing-text', tile);
            shared.button('tt-picture-missing-retry', tile, function () { retry(card); }).textContent = MISSING_TEXTS.retry;
            setReason(card, null);
        }

        function watch(card, image) {
            watched.add(image);
            const onFailed = function () { shared.safely(function () { return findReason(card, image); }); };
            image.addEventListener('error', onFailed);
            if (image.classList.contains(P.failedClass)) onFailed();
        }

        /** [reason]: 'deleted', 'notLoaded', or null while it isn't known. */
        function setReason(card, reason) {
            const text = card.querySelector('.tt-picture-missing-text');
            if (!text) return;
            text.textContent = reason ? MISSING_TEXTS[reason] : '';
            card.querySelector('.tt-picture-missing-retry').hidden = reason !== 'notLoaded';
        }

        /** Asks the server once whether it still has the file of [image], which just failed to load. */
        async function findReason(card, image) {
            const source = image.src;
            setReason(card, null);
            let isDeleted = false;
            try {
                const response = await window.__ttLimited(FILE_LIMIT_MS, new AbortController(), function (signal) {
                    return fetch(source, { method: 'HEAD', cache: 'no-store', signal: signal });
                });
                isDeleted = response.status === NO_SUCH_FILE;
            } catch (e) {
                // No answer: nothing says that the file is gone.
            }
            if (image.src === source && card.querySelector(P.image) === image) setReason(card, isDeleted || hidden.has(image) ? 'deleted' : 'notLoaded');
        }

        /** Loads the picture in [card] again. The tile stays until it is there. */
        function retry(card) {
            const image = card.querySelector(P.image);
            if (!image) return;
            setReason(card, null);
            const address = new URL(image.src, location.href);
            address.searchParams.set(RETRY_PARAM, String(Date.now()));
            image.src = address.href;
        }

        function setDisabled(button, isDisabled) {
            if (button.disabled !== isDisabled) button.disabled = isDisabled;
        }

        return {
            actions: { showPicture: showPicture, deletePicture: deletePicture },
            find: find, setShown: setShown, redraw: redraw, shownIndex: shownIndex, onTapped: onTapped, beforeDelete: beforeDelete, drawPages: drawPages,
            drawMissing: drawMissing, onFileDeleted: onFileDeleted,
            isWriting: function () { return isWriting; },
        };
    };
})();
