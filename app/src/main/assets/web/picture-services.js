// TravelingTavern bridge part for picture profiles: which service and model make pictures, and how they look (Settings →
// Image generation). Injected by the app after app-prompts.js and voice-services.js, whose helpers it uses, and before
// bridge.js, which calls the factory below once with its kit. SillyTavern's names come only from window.__ttSelectors.
//
// The profiles are in SillyTavern's settings. The keys are the ones the chats use: they are written the way API
// connections does it, and only ever go from the app to SillyTavern. OpenRouter's public list of models is read from here
// directly, without a key or cookies. Nothing else is asked of a service here.
//
// Keys and names are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** The first version that can pass a character's portrait on to a service. */
    const OLDEST_VERSION = [1, 19, 1];
    /** The first version that can ask OpenRouter for a picture where it asks for replies, and passes the service's reason on. */
    const CHAT_ROUTE_VERSION = [1, 20, 1];
    const MAX_PROFILES = 20;
    const KEY_LIMIT_MS = 30000;
    const LIST_LIMIT_MS = 20000;

    const OPENROUTER_MODELS = 'https://openrouter.ai/api/v1/models?output_modalities=image';
    /** Google has no public list. All of them can be given the portrait. */
    const GOOGLE_MODELS = [
        { id: 'gemini-3.1-flash-image', name: 'Gemini 3.1 Flash Image', takesPortrait: true, answersText: true },
        { id: 'gemini-3-pro-image', name: 'Gemini 3 Pro Image', takesPortrait: true, answersText: true },
        { id: 'gemini-2.5-flash-image', name: 'Gemini 2.5 Flash Image', takesPortrait: true, answersText: true },
    ];
    const SHAPES = ['tall', 'square', 'wide'];

    function isObject(value) {
        return !!value && typeof value === 'object' && !Array.isArray(value);
    }

    function trimmed(value) {
        return typeof value === 'string' ? value.trim() : '';
    }

    /** The number in [text] ("SillyTavern 1.20.1 …") as `[1, 20, 1]`; null when it has none. */
    function versionIn(text) {
        const number = /^SillyTavern (\d+)\.(\d+)\.(\d+)/.exec(String(text));
        return number ? number.slice(1).map(Number) : null;
    }

    /** [version] is [oldest] or newer; a version that isn't known never is. */
    function isAtLeast(version, oldest) {
        if (!version) return false;
        const at = oldest.findIndex(function (part, i) { return part !== version[i]; });
        return at < 0 || version[at] > oldest[at];
    }

    /**
     * The models of OpenRouter's [list] that can make a character's picture, by name, without the maker's name in front.
     * Left out: those that take no text, answer hours later (batch), pick another model themselves, or draw vectors.
     */
    function usableModels(list) {
        return list.filter(function (model) {
            return isObject(model) && trimmed(model.id) !== '' && inputsOf(model).indexOf('text') >= 0 &&
                !/^openrouter\/|:batch$|vector/i.test(model.id);
        }).map(function (model) {
            const name = trimmed(model.name).replace(/^[^:]+: +/, '');
            return { id: model.id, name: name || model.id, takesPortrait: inputsOf(model).indexOf('image') >= 0, answersText: modalities(model, 'output_modalities').indexOf('text') >= 0 };
        }).sort(function (a, b) { return a.name.localeCompare(b.name); });
    }

    function inputsOf(model) {
        return modalities(model, 'input_modalities');
    }

    function modalities(model, name) {
        const list = isObject(model.architecture) ? model.architecture[name] : null;
        return Array.isArray(list) ? list : [];
    }

    (window.__ttBridgeParts = window.__ttBridgeParts || []).push(function (kit) {
        const S = window.__ttSelectors;
        const P = S.pictureServices;
        const NAMES = Object.keys(P.sources);

        const set = window.__ttAppPrompts(kit, { key: 'pictures', originals: {}, values: ['profiles', 'defaultId'] });
        let isListening = false;

        /** SillyTavern's version as `[1, 20, 1]`, null when it hasn't told. The one place that reads it for pictures. */
        async function sillyTavernVersion() {
            return versionIn((await kit.scriptModule())[P.version]);
        }

        async function isSupported() {
            return isAtLeast(await sillyTavernVersion(), OLDEST_VERSION);
        }

        // ---- The profiles

        /** [value] as a profile the app can show; null when a part it can't do without is missing. */
        function profileOf(value) {
            if (!isObject(value) || NAMES.indexOf(value.service) < 0) return null;
            const profile = {
                id: trimmed(value.id), name: trimmed(value.name), service: value.service,
                model: trimmed(value.model), modelName: trimmed(value.modelName) || trimmed(value.model),
                takesPortrait: value.takesPortrait === true, answersText: value.answersText === true,
                shape: SHAPES.indexOf(value.shape) >= 0 ? value.shape : SHAPES[0],
                style: trimmed(value.style),
            };
            return profile.id && profile.name && profile.model ? profile : null;
        }

        /** The saved profiles as they are, also ones this app can't show: those stay. */
        function savedProfiles() {
            const saved = set.valueOf('profiles');
            return Array.isArray(saved) ? saved.filter(isObject) : [];
        }

        /** The ones of [saved] the app can show, each id once. */
        function shownProfiles(saved) {
            return saved.map(profileOf).filter(function (profile, i, all) {
                return profile !== null && all.findIndex(function (other) { return other !== null && other.id === profile.id; }) === i;
            });
        }

        /** [wanted] when it is one of [profiles], else the first one's id; '' for no profiles. */
        function defaultAmong(profiles, wanted) {
            if (profiles.some(function (profile) { return profile.id === wanted; })) return wanted;
            return profiles.length > 0 ? profiles[0].id : '';
        }

        /** The services SillyTavern has a key for, for the app to show; none when that can't be read. */
        async function savedKeys() {
            try {
                const has = await Promise.all(NAMES.map(function (name) { return kit.hasApiKey(P.sources[name]); }));
                return NAMES.filter(function (name, i) { return has[i]; });
            } catch (e) {
                kit.postError('Keys not read: ' + (e && e.name));
                return [];
            }
        }

        async function report() {
            try {
                const profiles = shownProfiles(savedProfiles());
                const keys = await savedKeys();
                kit.post('pictureSettings', {
                    isSupported: await isSupported(), isNewer: set.isNewer(),
                    profiles: profiles, defaultId: defaultAmong(profiles, set.valueOf('defaultId')),
                    keys: keys,
                });
            } catch (e) {
                kit.postError('Picture settings not read: ' + (e && e.name));
            }
        }

        /**
         * The default once [list] is saved. It only changes when the user picks another or deletes it: one that this app
         * can't show stays the default.
         */
        function defaultAfter(change, list) {
            const isIn = function (id) { return Boolean(id) && list.some(function (profile) { return trimmed(profile.id) === id; }); };
            const saved = set.valueOf('defaultId');
            const wanted = change.defaultId && !(change.remove && isIn(saved)) ? change.defaultId : saved;
            return isIn(wanted) ? wanted : defaultAmong(shownProfiles(list), '');
        }

        /** What to save after [change]; null when it can't be done. Fields of a profile that this app doesn't know stay. */
        function changed(change, put) {
            const list = savedProfiles().filter(function (profile) { return trimmed(profile.id) !== change.remove; });
            if (put) {
                const at = list.findIndex(function (profile) { return trimmed(profile.id) === put.id; });
                if (at < 0 && shownProfiles(list).length >= MAX_PROFILES) return null;
                list.splice(at < 0 ? list.length : at, 1, Object.assign({}, list[at], put));
            }
            return { profiles: list, defaultId: defaultAfter(change, list) };
        }

        /** Null once [change] is saved, else `newer` or `failed`. A new key stays in SillyTavern when saving the rest fails. */
        async function save(change) {
            if (set.isNewer()) return 'newer';
            const put = change.put ? profileOf(change.put) : null;
            if (change.put && !put) return 'failed';
            const key = trimmed(change.key);
            try {
                if (!await isSupported() || (key && !await saveKey(put, key))) return 'failed';
            } catch (e) {
                kit.postError('Picture profile not saved: ' + (e && e.name));
                return 'failed';
            }
            return window.__ttChangeValues(kit, function () { return set; }, function () { return changed(change, put); });
        }

        /** Makes [key] the one of [profile]'s service. Never called without a key: SillyTavern would delete the saved one. */
        async function saveKey(profile, key) {
            if (!profile) return false;
            return window.__ttLimited(KEY_LIMIT_MS, new AbortController(), function () {
                return kit.saveApiKey(P.sources[profile.service], key);
            });
        }

        /**
         * Saves a change to the profiles: `put`, a profile to add or to replace the one with its id; `key`, a new key for
         * its service; `remove`, the id of one to delete; `defaultId`, the one to use by default, with `remove` only when that
         * was the default. Answers `pictureSettingsResult` tagged [requestId]: ok, or `newer` or `failed`.
         */
        function changePictureProfiles(requestId, change) {
            save(isObject(change) ? change : {}).then(async function (error) {
                await report();
                kit.post('pictureSettingsResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
            });
        }

        // ---- The models

        async function fetchModels(signal) {
            const response = await fetch(OPENROUTER_MODELS, { signal: signal, credentials: 'omit', referrerPolicy: 'no-referrer' });
            const list = response.ok ? (await response.json()).data : null;
            const models = Array.isArray(list) ? usableModels(list) : [];
            if (models.length === 0) throw new Error('No models');
            return models;
        }

        async function modelsOf(service) {
            if (service === 'google') return GOOGLE_MODELS;
            if (service !== 'openrouter') throw new Error('Unknown service');
            return window.__ttLimited(LIST_LIMIT_MS, new AbortController(), fetchModels);
        }

        /** The models of [service] that make pictures. Answers `pictureModels` tagged [requestId]. */
        function requestPictureModels(requestId, service) {
            modelsOf(service).then(function (models) {
                kit.post('pictureModels', { requestId: requestId, ok: true, models: models });
            }, function (e) {
                kit.postError('Picture models not read: ' + (e && e.name));
                kit.post('pictureModels', { requestId: requestId, ok: false });
            });
        }

        function onReady(ctx) {
            if (!isListening) {
                isListening = true;
                P.secretEvents.forEach(function (name) { ctx[S.context.eventSource].on(ctx[S.context.eventTypes][name], report); });
            }
            report();
        }

        return {
            onReady: onReady,
            actions: { changePictureProfiles: changePictureProfiles, requestPictureModels: requestPictureModels },
            /** For pictures.js. */
            pictureProfiles: {
                /** The profile with [id]; null when it is gone, or was saved by a newer version of the app. */
                find: function (id) {
                    if (set.isNewer()) return null;
                    return shownProfiles(savedProfiles()).find(function (profile) { return profile.id === id; }) || null;
                },
                isSupported: isSupported,
                /** OpenRouter is asked where the chat asks for replies; before that version SillyTavern has another address for it. */
                asksByChatRoute: async function () { return isAtLeast(await sillyTavernVersion(), CHAT_ROUTE_VERSION); },
            },
        };
    });
})();
