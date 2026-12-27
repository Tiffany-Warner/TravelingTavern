// TravelingTavern bridge part for the prompts the app ships with and the user can change: the Scene sheet's
// (Edit prompts in Chat → Scene) and Real time's (Edit prompts in Chat → ⋮ → Real time). Injected by the app
// before the parts that own them, which add their set with window.__ttAppPrompts, and before bridge.js, which
// calls the factory below once with its kit and adds the returned actions to window.__ttBridge.
// SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// The changes are in SillyTavern's settings, for all chats and characters, one key per set. Only what differs from
// the app's own texts is saved, so those can get better in a later version. Nothing here asks the model for anything.
//
// Prompts are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** The shape of a saved set. One with a higher number comes from a newer app and is never written over. */
    const VERSION = 1;
    /** Counted from the request, for the whole change. Shorter than the app's own wait. */
    const SAVE_LIMIT_MS = 30000;
    /** SillyTavern saves a second after a message was deleted. */
    const DELETE_SAVE_START_MS = 1500;
    const DELETE_SAVE_LIMIT_MS = 60000;
    const DELETE_POLL_MS = 300;

    /** The sets by their key. */
    const sets = {};
    /** The end of the last change, of any set: two never run at once. */
    let last = Promise.resolve();

    function isObject(value) {
        return !!value && typeof value === 'object' && !Array.isArray(value);
    }

    function hasOwn(object, key) {
        return Object.prototype.hasOwnProperty.call(object, key);
    }

    function isPrompt(text) {
        return typeof text === 'string' && text.trim() !== '';
    }

    /**
     * Adds a set of prompts, saved under [options]' `key`, and returns what its part reads them with.
     * `originals`: the app's own texts by the names the app uses; SillyTavern fills in the `{{char}}` and
     * `{{user}}` macros. `every`, if any: `{ id, choices, original }`, a number that goes with prompt `id`.
     * `values`, if any: names of the set's single values, which aren't prompts. `onChange()` runs after each change
     * to the set, saved or not.
     */
    window.__ttAppPrompts = function (kit, options) {
        const S = window.__ttSelectors;
        const key = options.key;
        const originals = options.originals;
        const counted = options.every || { id: null, choices: [], original: null };
        const values = options.values || [];

        /** What the user saved, in any version of the app; {} when that is nothing, or can't be read. */
        function saved() {
            const settings = kit.context()[S.context.extensionSettings];
            const own = isObject(settings) ? settings[S.appPrompts.ownSettings] : null;
            return isObject(own) && isObject(own[key]) ? own[key] : {};
        }

        function isNewer() {
            return Number(saved().v) > VERSION;
        }

        /** The single value [name] as saved, not checked; undefined for none, and in settings of a newer app. */
        function valueOf(name) {
            return !isNewer() && hasOwn(saved(), name) ? saved()[name] : undefined;
        }

        /** What is saved for prompt [id]. */
        function partOf(id) {
            const part = isNewer() ? null : saved()[id];
            return isObject(part) ? part : {};
        }

        function isEvery(value) {
            return counted.choices.indexOf(value) >= 0;
        }

        /** The text of prompt [id] now. */
        function textOf(id) {
            const text = partOf(id).prompt;
            return isPrompt(text) ? text : originals[id];
        }

        function every() {
            const value = partOf(counted.id).every;
            return isEvery(value) ? value : counted.original;
        }

        /** Something of the user's is saved for prompt [id]. */
        function isEdited(id) {
            const part = partOf(id);
            return isPrompt(part.prompt) || (id === counted.id && isEvery(part.every));
        }

        /** Every prompt for the app: its text, its original and whether it is edited. */
        function all() {
            return {
                isNewer: isNewer(), every: every(),
                prompts: Object.keys(originals).map(function (id) {
                    return { id: id, text: textOf(id), original: originals[id], isEdited: isEdited(id) };
                }),
            };
        }

        /**
         * What to save for prompt [id] when it says [text], and [n] is its `every`: only what differs from
         * the original. Null when they can't be saved.
         */
        function changedPart(id, text, n) {
            if (!isPrompt(text) || (id === counted.id && !isEvery(n))) return null;
            const part = Object.assign({}, partOf(id));
            delete part.prompt;
            delete part.every;
            if (text !== originals[id]) part.prompt = text;
            if (id === counted.id && n !== counted.original) part.every = n;
            return part;
        }

        /** Puts each of [parts] in the page's settings for the prompt or value it is named after (nothing for an empty object); the returned function takes them all back. */
        function writeParts(parts) {
            const settings = kit.context()[S.context.extensionSettings];
            const name = S.appPrompts.ownSettings;
            const had = hasOwn(settings, name);
            const before = settings[name];
            const own = isObject(before) ? before : {};
            const hadSet = hasOwn(own, key);
            const oldSet = own[key];
            const set = Object.assign({}, isObject(oldSet) ? oldSet : {}, { v: VERSION });
            Object.keys(parts).forEach(function (id) {
                const part = parts[id];
                if (!isObject(part) || Object.keys(part).length > 0) set[id] = part;
                else delete set[id];
            });
            own[key] = set;
            settings[name] = own;
            return function () {
                if (hadSet) own[key] = oldSet;
                else delete own[key];
                if (own === before || Object.keys(own).length > 0) return;
                if (had) settings[name] = before;
                else delete settings[name];
            };
        }

        const set = {
            textOf: textOf, every: every, all: all, isNewer: isNewer, changedPart: changedPart, writeParts: writeParts, valueOf: valueOf,
            has: function (id) { return hasOwn(originals, id) || values.indexOf(id) >= 0; },
            onChange: options.onChange || function () {},
        };
        sets[key] = set;
        return set;
    };

    /**
     * SillyTavern's own settings save; true once the server has what is in the page now. It swallows its
     * errors and only sends its event when it worked. That event could be an earlier save's, so the request
     * must have worked too; where that can't be seen, the save still runs but never counts. Gives up at
     * [deadline]; when the save gets there after all, the page's settings are saved again, since the caller
     * has taken its change back by then.
     */
    window.__ttSaveSettings = async function (kit, deadline) {
        const S = window.__ttSelectors;
        const script = await kit.scriptModule();
        const ctx = kit.context();
        const events = ctx[S.context.eventSource];
        const name = ctx[S.context.eventTypes][S.appPrompts.settingsSaved];
        const left = deadline - Date.now();
        const watch = kit.watchUpload(S.api.settingsSave, left);
        let isTold = false;
        let isOver = false;
        let isGivenUp = false;
        let timer = null;
        const onTold = function () { isTold = true; };
        events.on(name, onTold);
        const end = function () {
            isOver = true;
            events.removeListener(name, onTold);
            if (isGivenUp && isTold) ctx[S.context.saveSettingsDebounced]();
        };
        try {
            const limit = new Promise(function (resolve) { timer = setTimeout(resolve, left); });
            await Promise.race([script[S.appPrompts.saveSettings]().then(end, end), limit]);
            isGivenUp = !isOver;
            return isOver && isTold && !!watch && await watch.uploaded();
        } finally {
            clearTimeout(timer);
            if (watch) watch.stop();
        }
    };

    /**
     * Saves the open chat with SillyTavern's own save; true once the server has it. Gives up at [deadline].
     * The caller has checked that nothing else is being written, and called the kit's `noteChatWrite`.
     * No other chat is opened until it ends.
     */
    window.__ttSaveChat = function (kit, deadline) {
        return kit.asChatSave(function () { return saveChat(kit, deadline); });
    };

    /** Another chat has message [id] of the open one too: this one is a branch or checkpoint, or one was made from there on. */
    window.__ttIsInAnotherChat = function (kit, id) {
        const S = window.__ttSelectors;
        const V = S.voice;
        const ctx = kit.context();
        const metadata = ctx[S.context.chatMetadata];
        return !!(metadata && metadata[V.mainChat]) || (ctx[S.context.chat] || []).slice(id).some(function (message) {
            const extra = (message && message[S.message.extra]) || {};
            return (Array.isArray(extra[V.branches]) && extra[V.branches].length > 0) || !!extra[V.checkpoint];
        });
    };

    /**
     * Message [id] of the open chat is about to be deleted. The returned function, called after that, runs [deleteFile] on
     * each of its files ([pathsOf] a message) once the chat was saved without it; null when there is nothing to do. A file
     * that another message or chat uses stays, and so does one whose chat couldn't be saved. [isFree](script.js): nothing is
     * written in the chat.
     */
    window.__ttFilesOfDeleted = function (kit, id, pathsOf, isFree, deleteFile) {
        const S = window.__ttSelectors;
        const messages = function () { return kit.context()[S.context.chat] || []; };
        const message = messages()[id];
        const paths = Array.from(new Set(pathsOf(message)));
        if (paths.length === 0 || window.__ttIsInAnotherChat(kit, id)) return null;
        const watch = kit.watchUpload(S.api.chatSaves[0], DELETE_SAVE_LIMIT_MS);
        const pause = function (ms) { return new Promise(function (resolve) { setTimeout(resolve, ms); }); };
        return async function () {
            const script = await kit.scriptModule();
            const left = messages();
            if (!watch || left.length === 0 || left.indexOf(message) >= 0) return;
            const used = left.flatMap(pathsOf);
            await pause(DELETE_SAVE_START_MS);
            const until = Date.now() + DELETE_SAVE_LIMIT_MS;
            while (!isFree(script) && Date.now() < until) await pause(DELETE_POLL_MS);
            if (!await watch.uploaded()) {
                kit.postError('File of a deleted message kept: the chat was not saved');
                return;
            }
            paths.filter(function (path) { return used.indexOf(path) < 0; }).forEach(deleteFile);
        };
    };

    async function saveChat(kit, deadline) {
        const S = window.__ttSelectors;
        const left = deadline - Date.now();
        const watch = kit.watchUpload(S.api.chatSaves[0], left);
        if (!watch) return false;
        let timer = null;
        try {
            const limit = new Promise(function (resolve) { timer = setTimeout(resolve, left); });
            await Promise.race([kit.context()[S.context.saveMetadata](), limit]);
            return await watch.uploaded();
        } finally {
            clearTimeout(timer);
            watch.stop();
        }
    }

    /**
     * Saves what [newPart] returns as prompt or value [id] of [set], after every change asked for before it.
     * Null once it is saved, else `newer` or `failed`, with the old settings back in the page. Never rejects.
     */
    window.__ttChangeSettings = function (kit, set, id, newPart) {
        return window.__ttChangeValues(kit, set, function (current) {
            const part = newPart(current);
            return part === null ? null : { [id]: part };
        });
    };

    /** Like [__ttChangeSettings], for all the parts [newParts] returns by their id, in one save. */
    window.__ttChangeValues = function (kit, set, newParts) {
        const deadline = Date.now() + SAVE_LIMIT_MS;
        const change = last
            .then(function () { return changeSettings(kit, set(), newParts, deadline); })
            .catch(function (e) {
                kit.postError('Prompt not saved: ' + (e && e.name));
                return 'failed';
            });
        last = change;
        return change;
    };

    async function changeSettings(kit, set, newParts, deadline) {
        const S = window.__ttSelectors;
        // Loaded first, so nothing in the page changes while SillyTavern's save isn't there yet.
        await kit.scriptModule();
        if (Date.now() >= deadline) return 'failed';
        if (set.isNewer()) return 'newer';
        const parts = newParts(set);
        if (parts === null || !Object.keys(parts).every(set.has)) return 'failed';
        const putBack = set.writeParts(parts);
        let isSaved = false;
        try {
            isSaved = await window.__ttSaveSettings(kit, deadline);
        } finally {
            if (!isSaved) {
                putBack();
                // The server may have the change although its answer was lost: this makes it match the page again.
                kit.context()[S.context.saveSettingsDebounced]();
            }
        }
        return isSaved ? null : 'failed';
    }

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {

        /** The set saved under [key]; throws when there is none. */
        function setOf(key) {
            if (!hasOwn(sets, key)) throw new Error('No such prompts');
            return sets[key];
        }

        /** Answers `appPrompts` tagged [requestId]: each prompt of set [key], as saved or as the app's own. */
        function requestAppPrompts(requestId, key) {
            const answer = { requestId: requestId, ok: false };
            try {
                Object.assign(answer, setOf(key).all(), { ok: true });
            } catch (e) {
                kit.postError('Prompts not read: ' + (e && e.name));
            }
            kit.post('appPrompts', answer);
        }

        /**
         * Saves [text] as prompt [id] of set [key], and [n] as the number that goes with it, if any. What is the
         * same as the original is left out. Answers `appPromptResult` tagged [requestId]: ok, or `newer` or
         * `failed` with nothing changed.
         */
        function saveAppPrompt(requestId, key, id, text, n) {
            answerChange(requestId, key, id, function (set) { return set.changedPart(id, text, n); });
        }

        /** Takes away everything saved for prompt [id] of set [key]; answered like [saveAppPrompt]. */
        function resetAppPrompt(requestId, key, id) {
            answerChange(requestId, key, id, function () { return {}; });
        }

        function answerChange(requestId, key, id, newPart) {
            window.__ttChangeSettings(kit, function () { return setOf(key); }, id, newPart).then(function (error) {
                // The answer goes out whatever happens here, so the app never waits for nothing.
                try {
                    if (hasOwn(sets, key)) sets[key].onChange();
                } catch (e) {
                    kit.postError('Prompt change not passed on: ' + (e && e.name));
                }
                kit.post('appPromptResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
            });
        }

        return { actions: { requestAppPrompts: requestAppPrompts, saveAppPrompt: saveAppPrompt, resetAppPrompt: resetAppPrompt } };
    });
})();
