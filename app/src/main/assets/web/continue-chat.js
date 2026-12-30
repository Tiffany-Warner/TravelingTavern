// TravelingTavern bridge part for Continue in a new chat (Chat → ⋮). Injected by the app before bridge.js,
// which calls the factory below once with its kit and adds the returned actions to window.__ttBridge.
// SillyTavern's and Memory Books' names come only from window.__ttSelectors (st-selectors.js).
//
// `continueInNewChat` starts a new chat with the open character: its first message is the user's text, and
// the old chat's Memory Book comes along as a copy. It copies the book, saves the chat file, then opens it,
// and stops at the first step that fails. The old chat and its book are never written. It asks the model
// for nothing and repeats nothing.
//
// The message, the entries and the names are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const N = S.newChat;
        const W = S.worldInfo;
        const MB = S.memoryBooks;
        const E = MB.entry;

        /** Counted from the request: past it no new step begins. Shorter than the app's own wait, so nothing opens after it. */
        const LIMIT_MS = 75000;
        /** The longest a lorebook's name may be before its " Part N": the server cuts file names at 255 bytes. */
        const MAX_NAME_BYTES = 200;

        /** The starts not finished yet, by request ID, and the last one's end: two never run at once. */
        const runs = new Map();
        let last = Promise.resolve();

        // ---- What comes along: pure functions

        /** [source]'s value at [path] put into [target] at the same path, when [source] has one. */
        function carry(source, target, path) {
            const has = path.reduce(function (value, key) {
                return value && typeof value === 'object' && Object.prototype.hasOwnProperty.call(value, key) ? value[key] : undefined;
            }, source);
            if (has === undefined) return;
            const parent = path.slice(0, -1).reduce(function (object, key) { return object[key] = object[key] || {}; }, target);
            parent[path[path.length - 1]] = has;
        }

        /**
         * What `saveChat` lays over the open chat's data [old] for the new chat: every key of [old] undefined
         * (left out of the file), then the carried ones, a new [id], and the mark that keeps SillyTavern from
         * replacing the only message with the card's greeting. [books]: `{ name, copy }`, where the old chat
         * pointed to lorebook `name` it points to `copy` (null: to nothing); `{ none: true }`, no lorebook at
         * all; `{}`, as they are.
         */
        function newMetadata(old, id, books) {
            const made = {};
            N.carried.forEach(function (path) { carry(old, made, path); });
            const point = function (target, key) {
                if (!target || (!books.none && (!books.name || target[key] !== books.name))) return;
                if (books.copy) target[key] = books.copy; else delete target[key];
            };
            point(made, W.chatMetadataKey);
            point(made[MB.chatMetadataKey], MB.manualLorebook);
            made[S.chatMetadataIntegrity] = id;
            made[S.chatMetadataTainted] = true;
            const dropped = {};
            Object.keys(old).forEach(function (key) { dropped[key] = undefined; });
            return Object.assign(dropped, made);
        }

        /**
         * A copy of lorebook [data] for the new chat; [data] stays as it is. A memory's message range goes, since
         * the new chat counts from 0 again and Memory Books refuses overlapping ranges; so does how far a
         * tracker had read. A memory that doesn't say which chat it is from is marked as [chatFile]'s.
         * [empty]: without any entry.
         */
        function copyBook(data, chatFile, empty) {
            const copy = JSON.parse(JSON.stringify(data));
            if (empty) {
                copy[W.entries] = {};
                return copy;
            }
            Object.values(copy[W.entries] || {}).forEach(function (entry) {
                if (kit.memoryBook().entryKind(entry, String(entry[W.entry.title] || '')) === 'memory') {
                    delete entry[E.start];
                    delete entry[E.end];
                    if (!entry[E.chatId]) entry[E.chatId] = chatFile;
                }
                Object.keys(entry).forEach(function (key) {
                    if (E.progress.indexOf(key) >= 0 || E.sidePromptProgress.test(key)) delete entry[key];
                });
            });
            return copy;
        }

        /** "Harbor" and "Harbor Part 2" both give the first free "Harbor Part N", N from 2. [isTaken](name). */
        function partName(book, isTaken) {
            const bytes = function (text) { return new TextEncoder().encode(text).length; };
            let base = book.replace(new RegExp(N.bookPart + '\\d+$'), '') || book;
            while (bytes(base) > MAX_NAME_BYTES) base = Array.from(base).slice(0, -1).join('');
            let number = 2;
            while (isTaken(base + N.bookPart + number)) number++;
            return base + N.bookPart + number;
        }

        /**
         * The open chat's Memory Book and what becomes of it: `{ name, locked }`, name null when there is none.
         * [locked]: Memory Books puts every chat of this character in that one book, so the new chat uses it too.
         */
        function memoryBookOf(ctx, characterId) {
            const own = (ctx[S.context.extensionSettings] || {})[MB.settingsKey] || {};
            const metadata = ctx[S.context.chatMetadata] || {};
            if ((own[MB.moduleSettings] || {})[MB.manualMode] !== true) return { name: metadata[W.chatMetadataKey] || null, locked: false };
            const name = kit.memoryBook().manualBook(own, metadata[MB.chatMetadataKey] || {}, characterId);
            const lock = (own[MB.locks] || {})[characterId];
            return { name: name || null, locked: !!(lock && lock[MB.lockLorebook]) };
        }

        // ---- The start, step by step

        /** Ends a start: thrown with the error the app gets. [cause]: the kind of failure behind it, for the log. */
        function stop(error, cause) {
            return Object.assign(new Error('Stopped'), { answer: error, cause: cause });
        }

        function isLate(run) {
            return Date.now() >= run.deadline;
        }

        /** Whether the page still has the old chat open. */
        function isStillOpen(run) {
            const chat = kit.openChat();
            return !!chat && chat.characterId === run.characterId && chat.chatFile === run.chatFile && !kit.chatLoading();
        }

        /** Throws when the new chat can't be made from the page as it is now, or it is too late for another step. */
        function check(run, error) {
            if (!isStillOpen(run)) throw stop('notOpen');
            if (kit.replyRunning(kit.context())) throw stop('busy');
            if (kit.isEditingMessage()) throw stop('editing');
            if (isLate(run)) throw stop(error);
        }

        /** Runs [step]; whatever goes wrong in it ends the start with [error]. */
        async function orStop(error, step) {
            try {
                return await step();
            } catch (e) {
                throw e && e.answer ? e : stop(error, e && e.name);
            }
        }

        /**
         * Step 1: the Memory Book's copy, saved and read back. Answers what [newMetadata] takes: `{}` when there
         * is nothing to copy (Memory Books off, no book, a book locked to the character), and no copy for a
         * book that is gone.
         */
        async function copyMemories(run) {
            if (!await kit.memoryBooksOn()) return {};
            const book = memoryBookOf(kit.context(), run.characterId);
            if (book.locked || !book.name) return {};
            const names = await kit.takenLorebookNames(kit.context());
            if (names.indexOf(book.name) < 0) return { name: book.name, copy: null };
            await kit.learnLorebook(book.name);
            const data = await kit.readLorebook(book.name);
            if (!data) throw stop('copyFailed');
            const utils = await kit.utilsModule();
            const name = partName(book.name, function (wanted) {
                return names.concat(kit.lorebooksOnTheWay()).some(function (taken) { return utils[W.sameName](taken, wanted); });
            });
            const copy = copyBook(data, run.chatFile, await kit.isLinkedElsewhere(book.name));
            check(run, 'copyFailed');
            if (run.left) throw stop('copyFailed');
            try {
                await kit.saveNewLorebook(name, copy);
            } catch (e) {
                // It may have arrived all the same: then the app names it.
                const now = await kit.serverLorebookNames(kit.context()).catch(function () { return []; });
                if (now.indexOf(name) >= 0) run.copy = name;
                throw e;
            }
            run.copy = name;
            return { name: book.name, copy: name };
        }

        /** A name for the new chat's file that no file of the character has. */
        async function freeChatFile(run) {
            const made = await kit.firstMessageOf(run.text);
            const utils = await kit.utilsModule();
            const file = await utils[W.sanitizeName](kit.openChat().name + ' - ' + made.fileTime);
            const files = await kit.chatFiles(kit.context(), run.characterId);
            if (!file || !files || files.indexOf(file) >= 0) throw stop('saveFailed');
            return { file: file, message: made.message };
        }

        /** Step 2: the new chat's file, complete with its message. Throws unless the server has it. */
        async function saveChat(run, chat, books) {
            const script = await kit.scriptModule();
            const utils = await kit.utilsModule();
            check(run, 'saveFailed');
            // Nothing written yet: the user went back, so nothing needs to be.
            if (run.left && !run.copy) throw stop('saveFailed');
            const options = {};
            options[N.options.file] = chat.file;
            options[N.options.metadata] = newMetadata(kit.context()[S.context.chatMetadata] || {}, utils[N.newId](), books);
            options[N.options.messages] = [chat.message];
            const watch = kit.watchUpload(S.api.chatSaves[0], LIMIT_MS);
            try {
                await script[N.save](options);
                // The list says it for sure. The watch may have seen another chat save, so it only counts without a list.
                const files = await kit.chatFiles(kit.context(), run.characterId).catch(function () { return null; });
                const saved = files ? files.indexOf(chat.file) >= 0 : !!watch && await watch.uploaded();
                if (!saved) throw stop('saveFailed');
            } finally {
                if (watch) watch.stop();
            }
        }

        /** Step 3: opens the saved file, unless the user has left, moved on, or it is too late. */
        async function openChat(run, file) {
            const isWanted = function () { return !run.left && !isLate(run) && isStillOpen(run); };
            try {
                return isWanted() && await kit.openSavedChat(file, isWanted, function () { return isLate(run); });
            } catch (e) {
                return false;
            }
        }

        async function start(run) {
            if (!run.text.trim()) throw stop('saveFailed');
            // Again and again for a long chat on a slow link: each wait is shorter than this start's own limit.
            const isLoading = function () { return kit.chatLoading() || kit.chatIncomplete(); };
            do {
                if (kit.chatLoadFailed()) throw stop('notLoaded');
                await kit.whenChatLoaded();
            } while (isLoading() && !isLate(run));
            if (isLoading()) throw stop('notLoaded');
            // Loads what tells whether a reply is on its way.
            await orStop('saveFailed', kit.scriptModule);
            check(run, 'saveFailed');
            // What is new in the old chat would be lost with it.
            if (!await kit.savedBeforeLeaving()) throw stop('saveFailed');
            const chat = await orStop('saveFailed', function () { return freeChatFile(run); });
            const books = run.withMemories
                ? await orStop('copyFailed', function () { return copyMemories(run); })
                : { none: true };
            await orStop('saveFailed', function () { return saveChat(run, chat, books); });
            const opened = await openChat(run, chat.file);
            kit.refreshRecentChats();
            return opened ? { ok: true, chatFile: chat.file } : { ok: false, error: 'notOpened', chatFile: chat.file };
        }

        /**
         * Starts a new chat with character [characterId], whose chat [chatFile] must be the open one, and the
         * first message [text]. [withMemories] false: without any lorebook. Answers `newChatResult` tagged
         * [requestId] with the new `chatFile`, or an error: `notOpen`, `notLoaded` (its messages didn't arrive), `busy` (a reply runs or isn't saved),
         * `editing` (a message is), `copyFailed` (the Memory Book), `saveFailed` (the chat file), or
         * `notOpened`: saved as `chatFile`, but not open. `copy`: a lorebook made before it failed.
         */
        function continueInNewChat(requestId, characterId, chatFile, text, withMemories) {
            const run = {
                characterId: characterId, chatFile: chatFile, text: String(text || ''), withMemories: withMemories !== false,
                deadline: Date.now() + LIMIT_MS, left: false, copy: null,
            };
            runs.set(requestId, run);
            last = last
                .then(function () { return start(run); })
                .catch(function (e) {
                    const error = e && e.answer ? e.answer : 'saveFailed';
                    if (error === 'copyFailed' || error === 'saveFailed') {
                        kit.postError('New chat not started: ' + error + ' ' + (e && e.cause || ''), 'continueInNewChat');
                    }
                    return Object.assign({ ok: false, error: error }, run.copy ? { copy: run.copy } : {});
                })
                .then(function (result) {
                    runs.delete(requestId);
                    kit.post('newChatResult', Object.assign({ requestId: requestId }, result));
                });
        }

        /** The user left the screen: start [requestId] still saves what it has begun, but opens nothing. */
        function leaveNewChat(requestId) {
            const run = runs.get(requestId);
            if (run) run.left = true;
        }

        return { actions: { continueInNewChat: continueInNewChat, leaveNewChat: leaveNewChat } };
    });
})();
