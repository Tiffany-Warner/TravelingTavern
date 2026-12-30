// TravelingTavern bridge part for deleting a chat's lorebook along with the chat. Injected by the app before
// bridge.js, which calls the factory below once with its kit and adds the returned actions to window.__ttBridge.
// SillyTavern's and Memory Books' names come only from window.__ttSelectors (st-selectors.js).
//
// Memories can't be brought back, so a lorebook goes only when nothing else points to it: no character, no
// persona, not all chats, no other chat (group chats too). Every chat's own link comes in one answer of the
// server (SillyTavern's recent chats, without a limit). It is all looked up twice: for the dialog, and again right
// before the delete, once the chat itself is gone. Whatever can't be read counts as a no.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const W = S.worldInfo;
        const R = S.recentChat;
        const MB = S.memoryBooks;

        function objectOf(value) {
            return value && typeof value === 'object' ? value : {};
        }

        /** Every chat the server has, as `{ characterId, chatFile, metadata }` (no characterId: a group's). Throws when it can't be read. */
        async function savedChats() {
            const body = { max: Number.MAX_SAFE_INTEGER };
            body[R.withMetadata] = true;
            const response = await kit.postJson(kit.context(), S.api.recentChats, body);
            if (!response.ok) throw new Error('Chats HTTP ' + response.status);
            const rows = await response.json();
            if (!Array.isArray(rows)) throw new Error('No list of chats');
            return rows.map(function (row) {
                return { characterId: row[R.characterId], chatFile: row[R.chatFile], metadata: objectOf(row[R.metadata]) };
            });
        }

        /** The lorebook picked for the chat with [metadata] in Memory Books' Manual mode, or undefined. */
        function manualPick(metadata) {
            return objectOf(metadata[MB.chatMetadataKey])[MB.manualLorebook];
        }

        function memoryBooksSettings() {
            return objectOf(objectOf(kit.context()[S.context.extensionSettings])[MB.settingsKey]);
        }

        /** The lorebook of the chat with [metadata]: in Memory Books' Manual mode the one picked there, if any, else the chat's own. */
        async function lorebookOf(metadata) {
            const isManual = objectOf(memoryBooksSettings()[MB.moduleSettings])[MB.manualMode] === true && await kit.memoryBooksOn();
            const name = (isManual && manualPick(metadata)) || metadata[W.chatMetadataKey];
            return typeof name === 'string' && name ? name : null;
        }

        /**
         * What besides the chat [except] (`{ characterId, chatFile }`, null for none) uses lorebook [name]: `allChats`,
         * `character`, `persona`, `chat`, or null for nothing. [chats]: from [savedChats]. The chat open in the page
         * counts as the page has it too: a link made a moment ago may not be saved yet.
         */
        async function usedBy(name, chats, except) {
            const wi = await kit.worldInfoModule();
            const ctx = kit.context();
            if ((wi[W.module.globalSelected] || []).indexOf(name) >= 0) return 'allChats';
            const links = kit.lorebookLinks(ctx, wi)[name] || { characterIds: [], personaNames: [] };
            const isLocked = Object.values(objectOf(memoryBooksSettings()[MB.locks])).some(function (lock) {
                return objectOf(lock)[MB.lockLorebook] === name;
            });
            if (links.characterIds.length > 0 || isLocked) return 'character';
            if (links.personaNames.length > 0) return 'persona';
            const isExcepted = function (chat) {
                return !!except && !!chat && chat.characterId === except.characterId && chat.chatFile === except.chatFile;
            };
            const others = chats.filter(function (chat) { return !isExcepted(chat); }).map(function (chat) { return chat.metadata; });
            if (!isExcepted(kit.openChat())) others.push(objectOf(ctx[S.context.chatMetadata]));
            const isLinked = others.some(function (metadata) { return metadata[W.chatMetadataKey] === name || manualPick(metadata) === name; });
            return isLinked ? 'chat' : null;
        }

        /** How many entries of lorebook [data] are Memory Books' memories and summaries, and how many are anything else. */
        function countEntries(data) {
            const entries = Object.values(objectOf(data[W.entries]));
            const memories = entries.filter(function (entry) {
                const kind = kit.memoryBook().entryKind(entry, String(entry[W.entry.title] || ''));
                return kind === 'memory' || kind === 'summary';
            }).length;
            return { memories: memories, otherEntries: entries.length - memories };
        }

        /** `{}` when character [characterId]'s chat [chatFile] has no lorebook, else its `name` with `usedBy` or its counts. */
        async function deletableLorebook(characterId, chatFile) {
            const chats = await savedChats();
            const own = chats.find(function (chat) { return chat.characterId === characterId && chat.chatFile === chatFile; });
            const name = own ? await lorebookOf(own.metadata) : null;
            if (!name) return {};
            await kit.learnLorebook(name);
            if (((await kit.worldInfoModule())[W.module.names] || []).indexOf(name) < 0) return {};
            const data = await kit.savedLorebook(name);
            const use = await usedBy(name, chats, own) || (await kit.partBusy() ? 'memoryBooks' : null);
            return use ? { name: name, usedBy: use } : Object.assign({ name: name }, countEntries(data));
        }

        /**
         * Posts `deletableLorebook` tagged [requestId] for character [characterId]'s chat [chatFile]: `name` (none when
         * the chat has no lorebook) with either `usedBy` (`allChats`, `character`, `persona`, `chat`, or
         * `memoryBooks` while a memory is being made: it would be saved into the lorebook again) or `memories` and
         * `otherEntries`. Not `ok` when something couldn't be read.
         */
        function requestDeletableLorebook(requestId, characterId, chatFile) {
            deletableLorebook(characterId, chatFile).then(function (found) {
                kit.post('deletableLorebook', Object.assign({ requestId: requestId, ok: true }, found));
            }, function (e) {
                kit.postError('Chat lorebook check failed: ' + (e && e.name), 'requestDeletableLorebook');
                kit.post('deletableLorebook', { requestId: requestId, ok: false });
            });
        }

        /**
         * Deletes lorebook [name], whose chat has just been deleted, unless anything uses it now; a chat that is
         * still there keeps it. Answers `lorebookResult` tagged [requestId]; `failed`: it was left alone.
         */
        function deleteUnusedLorebook(requestId, name) {
            const run = async function () {
                if (await kit.partBusy()) return false;
                if (await usedBy(name, await savedChats(), null)) return false;
                return kit.deleteLorebook(name);
            };
            run().catch(function (e) {
                kit.postError('Chat lorebook delete failed: ' + (e && e.name), 'deleteUnusedLorebook');
                return false;
            }).then(function (deleted) {
                kit.post('lorebookResult', Object.assign({ requestId: requestId, ok: deleted }, deleted ? {} : { error: 'failed' }));
            });
        }

        return { actions: { requestDeletableLorebook: requestDeletableLorebook, deleteUnusedLorebook: deleteUnusedLorebook } };
    });
})();
