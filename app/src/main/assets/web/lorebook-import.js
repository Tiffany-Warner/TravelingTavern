// TravelingTavern bridge part for importing a lorebook file (Lorebooks → +). Injected by the app before
// bridge.js, which calls the factory below once with its kit and adds the returned actions to
// window.__ttBridge. SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// The app hands over the file in pieces (character-import.js), then `importLorebook` gives it once to
// SillyTavern's own import, under a name no lorebook has. SillyTavern's import would ask in a pop-up whether to
// replace a lorebook of the same name, and its server replaces one without asking. It doesn't say how it went
// either, so the lorebook is read back.
//
// Nothing about the file is ever logged: not its name, its content or SillyTavern's error text.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const W = S.worldInfo;
        /** SillyTavern cuts a file's name at 255 bytes, without asking and also when that makes it another lorebook's. Leaves room for `.json`. */
        const NAME_LIMIT_BYTES = 220;
        const FALLBACK_NAME = 'Lorebook';
        /** A little more than SillyTavern waits before it saves a change in its lorebook editor. */
        const EDITOR_SAVED_MS = W.editorSaveDelayMs + 200;

        /** The last import, which the next one waits for: SillyTavern's import can't be stopped once it runs. */
        let lastRun = Promise.resolve();
        /** The one that was given to SillyTavern and isn't over: its request id, or null. */
        let running = null;

        function pause(ms) {
            return new Promise(function (resolve) { setTimeout(resolve, ms); });
        }

        /** [file] as the text of a lorebook of SillyTavern's own, when it has the format of a character card's lorebook. */
        function converted(file) {
            const book = file[W.bookSpec] === W.bookSpecV3 ? file[W.bookSpecData] : file;
            return JSON.stringify(kit.convertBook(kit.context(), book));
        }

        /** [name] with [ending], cut in front of it so that SillyTavern keeps all of it. */
        function fitted(name, ending) {
            const letters = Array.from(name);
            // SillyTavern leaves dots and spaces at the end out of a file's name.
            const whole = function () { return letters.join('').replace(/[. ]+$/, '') + ending; };
            while (letters.length > 0 && new Blob([whole()]).size > NAME_LIMIT_BYTES) letters.pop();
            return whole();
        }

        /**
         * [wanted] as SillyTavern would save it, or with " (2)", " (3)" … when the server or this page has a lorebook
         * of that name. Throws when either list can't be read.
         */
        async function freeName(wi, wanted) {
            const utils = await kit.utilsModule();
            const base = String(await utils[W.sanitizeName](wanted)).trim() || FALLBACK_NAME;
            // Before the lists and after them: one that arrives while they are read is in neither.
            const before = kit.lorebooksOnTheWay();
            const onServer = await kit.serverLorebookNames(kit.context());
            await wi[W.module.updateList]();
            const inPage = (wi[W.module.names] || []).slice();
            // SillyTavern keeps its old list, without a word, when it can't read the new one.
            if (onServer.some(function (name) { return inPage.indexOf(name) < 0; })) throw new Error('Lorebook list not read');
            const taken = onServer.concat(inPage, before, kit.lorebooksOnTheWay());
            for (let number = 1; ; number++) {
                const name = fitted(base, number === 1 ? '' : ' (' + number + ')') || FALLBACK_NAME;
                if (!taken.some(function (other) { return utils[W.sameName](other, name); })) return name;
            }
        }

        /** Whether lorebook [name] is on the server with [count] entries: `{ name }`, `failed` when it isn't, `unsure` when that can't be read. */
        async function readBack(name, count) {
            try {
                if ((await kit.serverLorebookNames(kit.context())).indexOf(name) < 0) return { error: 'failed' };
                const saved = await kit.savedEntryCount(name);
                if (saved === null) return { error: 'unsure' };
                return saved === count ? { name: name } : { error: 'failed' };
            } catch (e) {
                return { error: 'unsure' };
            }
        }

        async function run(requestId, size, wanted, count, inCardFormat) {
            const file = await kit.handedFile().takeText(requestId, size);
            if (!file) return { error: 'incomplete' };
            const wi = await kit.worldInfoModule();
            // Also for a file that is sent as it is: SillyTavern's import never ends for one that isn't JSON.
            const parsed = JSON.parse(file.text);
            const text = inCardFormat ? converted(parsed) : file.text;
            // SillyTavern has one timer for all lorebooks: showing the new one would drop a change still waiting in its editor.
            await pause(EDITOR_SAVED_MS);
            const name = await freeName(wi, wanted);
            if (file.signal.aborted) return { error: 'incomplete' };
            // The page may still have a lorebook that was deleted elsewhere: SillyTavern's editor would save that one over the new file.
            await kit.forgetLorebook(name);
            running = requestId;
            kit.post('lorebookAdding', { requestId: requestId, name: name });
            return kit.whileOnTheWay(name, async function () {
                try {
                    await wi[W.module.importFile](new File([text], name + W.fileEnd, { type: 'application/json' }));
                    // Its editor shows the new one and may save it again, with the fields the file didn't have. Gives that time to end.
                    await pause(EDITOR_SAVED_MS);
                } catch (e) {
                    kit.postError('Lorebook import failed: ' + (e && e.name));
                }
                return readBack(name, count);
            });
        }

        /**
         * Adds the file that was handed over under [requestId], [size] bytes long, as a lorebook called [name], or that
         * with a number when it is taken. [count]: the entries in it. [inCardFormat]: it is written like a character
         * card's lorebook, which SillyTavern's import can't read. Posts `lorebookAdding` with the name it gets right before
         * it is sent, then `lorebookResult` with that `name`, or `unsure` when it isn't known whether it was saved.
         * Nothing was sent: `incomplete`. Else `failed`.
         */
        function importLorebook(requestId, size, name, count, inCardFormat) {
            lastRun = lastRun
                .then(function () { return run(requestId, size, name, count, inCardFormat === true); })
                .catch(function (e) {
                    kit.postError('Lorebook import failed: ' + (e && e.name));
                    return { error: 'failed' };
                })
                .then(function (result) {
                    running = null;
                    kit.handedFile().free(requestId);
                    kit.post('lorebookResult', Object.assign({ requestId: requestId, ok: !result.error }, result));
                    kit.sendLorebooks(false);
                });
        }

        /**
         * How import [importId] ended whose answer got lost, by the server's list. Answers `lorebookResult` tagged
         * [requestId]: its [name], `nothing`, `running` when SillyTavern isn't done with it, or `unsure` when the list
         * can't be read.
         */
        async function requestLorebookImportOutcome(requestId, importId, name) {
            let result = { error: 'unsure' };
            try {
                const isThere = (await kit.serverLorebookNames(kit.context())).indexOf(name) >= 0;
                result = isThere ? { name: name } : { error: running === importId ? 'running' : 'nothing' };
            } catch (e) {
                kit.postError('Lorebooks not read: ' + (e && e.name));
            }
            kit.post('lorebookResult', Object.assign({ requestId: requestId, ok: !result.error }, result));
            kit.sendLorebooks(true);
        }

        return { actions: { importLorebook: importLorebook, requestLorebookImportOutcome: requestLorebookImportOutcome } };
    });
})();
