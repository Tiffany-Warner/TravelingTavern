// TravelingTavern bridge part for picture profiles: which service and model make pictures, and how they look (Settings →
// Image generation), the prompts, and what the user wrote about each character. Injected by the app after app-prompts.js,
// voice-services.js, picture-request.js and picture-routes.js, whose helpers it uses, and before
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
    const MAX_OLD_NAMES = 5;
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
    /** Who writes what a selfie shows: the chat AI, the same with a look by the user, or the user. */
    const SETUPS = ['ai', 'check', 'me'];
    const MAX_OUTFIT = 500;
    const MAX_LOOKS = 1000;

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
        const requests = window.__ttPictureRequest;
        const routes = window.__ttPictureRoutes(kit);

        const set = window.__ttAppPrompts(kit, {
            key: 'pictures', originals: requests.originals, values: ['profiles', 'defaultId', 'selfieSetup', 'askInChat', 'looks', 'lastOutfits', 'oldNames'],
            onChange: function () { report(); },
        });
        let isListening = false;
        /** What [isSupported] said last; false until it was asked. */
        let wasSupported = false;
        /** pictures.js draws again once something here has changed. */
        let onChange = function () {};

        /** SillyTavern's version as `[1, 20, 1]`, null when it hasn't told. The one place that reads it for pictures. */
        async function sillyTavernVersion() {
            return versionIn((await kit.scriptModule())[P.version]);
        }

        async function isSupported() {
            wasSupported = isAtLeast(await sillyTavernVersion(), OLDEST_VERSION);
            return wasSupported;
        }

        // ---- The profiles

        /** [value] as a profile the app can show; null when a part it can't do without is missing. */
        function profileOf(value) {
            const isFullSetup = isObject(value) && value.service === P.fullSetup;
            if (!isObject(value) || (NAMES.indexOf(value.service) < 0 && !isFullSetup)) return null;
            const profile = {
                id: trimmed(value.id), name: trimmed(value.name), service: value.service,
                model: trimmed(value.model), modelName: trimmed(value.modelName) || trimmed(value.model),
                takesPortrait: value.takesPortrait === true, answersText: value.answersText === true,
                shape: SHAPES.indexOf(value.shape) >= 0 ? value.shape : SHAPES[0],
                style: trimmed(value.style),
                /** The connection profile that describes the moment, by its id; '' for the chat AI. */
                describer: trimmed(value.describer),
            };
            // What is set up in full SillyTavern has its own model, shape and style, and never gets the portrait from here.
            if (isFullSetup) Object.assign(profile, { model: '', modelName: '', takesPortrait: false, answersText: false, shape: SHAPES[0], style: '' });
            return profile.id && profile.name && (profile.model || isFullSetup) ? profile : null;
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

        function defaultProfile() {
            const profiles = shownProfiles(savedProfiles());
            const id = defaultAmong(profiles, set.valueOf('defaultId'));
            return profiles.find(function (profile) { return profile.id === id; }) || null;
        }

        // ---- The other choices

        function selfieSetup() {
            const saved = set.valueOf('selfieSetup');
            return SETUPS.indexOf(saved) >= 0 ? saved : SETUPS[0];
        }

        /** The saved value [name], which has something for each character, by avatar file. */
        function byCharacter(name) {
            const saved = set.valueOf(name);
            return isObject(saved) ? saved : {};
        }

        /** Saves [value] for [characterId] in the value [name]; undefined takes it out. */
        function changeFor(name, characterId, value) {
            return window.__ttChangeValues(kit, function () { return set; }, function () {
                const all = Object.assign({}, byCharacter(name));
                if (value === undefined) delete all[characterId];
                else all[characterId] = value;
                return { [name]: all };
            });
        }

        /** Remembers what the user last wrote for a selfie's outfit. Nothing waits for it. */
        function keepOutfit(characterId, outfit) {
            const text = trimmed(outfit).slice(0, MAX_OUTFIT);
            if (set.isNewer() || text === trimmed(byCharacter('lastOutfits')[characterId])) return;
            changeFor('lastOutfits', characterId, text || undefined).then(report);
        }

        /** The names character [id] had before, the newest first. */
        function oldNamesOf(id) {
            const saved = byCharacter('oldNames')[id];
            return Array.isArray(saved) ? saved.filter(function (name) { return trimmed(name) !== ''; }) : [];
        }

        /** The characters whose old name is still being saved. */
        const keepingNames = new Set();

        /** Character [id] was called [oldName] until now, and has pictures under that name. Nothing waits for it, and it never throws. */
        function keepOldName(id, oldName, newName) {
            if (trimmed(oldName) === '' || oldName === newName) return;
            keepingNames.add(id);
            window.__ttChangeValues(kit, function () { return set; }, function () {
                const names = [oldName].concat(oldNamesOf(id)).filter(function (name, i, all) { return name !== newName && all.indexOf(name) === i; });
                return { oldNames: Object.assign({}, byCharacter('oldNames'), { [id]: names.slice(0, MAX_OLD_NAMES) }) };
            }).then(function (error) {
                keepingNames.delete(id);
                if (error) kit.postError('Old name not kept: ' + error);
            });
        }

        /** Takes what is saved for character [oldId] over to [newId]; null: they are gone. */
        function moveCharacter(oldId, newId) {
            const names = ['askInChat', 'looks', 'lastOutfits', 'oldNames'].filter(function (name) {
                return byCharacter(name)[oldId] !== undefined || (name === 'oldNames' && keepingNames.has(oldId));
            });
            if (names.length === 0) return;
            window.__ttChangeValues(kit, function () { return set; }, function () {
                const parts = {};
                names.forEach(function (name) {
                    const all = parts[name] = Object.assign({}, byCharacter(name));
                    if (newId && all[oldId] !== undefined) all[newId] = all[oldId];
                    delete all[oldId];
                });
                return parts;
            }).then(report);
        }

        /**
         * Saves one choice: `{ selfieSetup }`, who sets up a selfie; `{ characterId, sendsWhenAsked }`; or `{ characterId, looks }`, what
         * a service should know about them, empty for nothing. Answered like [changePictureProfiles].
         */
        function changePictureChoice(requestId, change) {
            const wanted = isObject(change) ? change : {};
            let saving = Promise.resolve('failed');
            if (SETUPS.indexOf(wanted.selfieSetup) >= 0) {
                saving = window.__ttChangeValues(kit, function () { return set; }, function () { return { selfieSetup: wanted.selfieSetup }; });
            } else if (trimmed(wanted.characterId) && typeof wanted.looks === 'string') {
                const looks = wanted.looks.trim();
                if (looks.length <= MAX_LOOKS) saving = changeFor('looks', wanted.characterId, looks || undefined);
            } else if (trimmed(wanted.characterId)) {
                saving = changeFor('askInChat', wanted.characterId, wanted.sendsWhenAsked === true ? true : undefined);
            }
            answerChange(requestId, saving);
        }

        function looksOf(characterId) {
            return trimmed(byCharacter('looks')[characterId]);
        }

        /** The texts saved in the value [name], by character; what isn't text is left out. */
        function textsOf(name) {
            return Object.fromEntries(Object.entries(byCharacter(name)).filter(function (entry) { return typeof entry[1] === 'string'; }));
        }

        function answerChange(requestId, saving) {
            saving.then(async function (error) {
                await report();
                kit.post('pictureSettingsResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
            });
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
                const asks = byCharacter('askInChat');
                kit.post('pictureSettings', {
                    isSupported: await isSupported(), isNewer: set.isNewer(),
                    profiles: profiles, defaultId: defaultAmong(profiles, set.valueOf('defaultId')),
                    keys: keys, selfieSetup: selfieSetup(),
                    askInChat: Object.keys(asks).filter(function (id) { return asks[id] === true; }),
                    looks: textsOf('looks'), lastOutfits: textsOf('lastOutfits'),
                    selfiePosition: requests.selfiePosition(set.textOf('selfie')),
                    describers: routes.connectionProfiles(),
                });
                onChange();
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
            if (!profile || !P.sources[profile.service]) return false;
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
            answerChange(requestId, save(isObject(change) ? change : {}));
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
                const events = ctx[S.context.eventSource];
                const names = ctx[S.context.eventTypes];
                const V = S.voiceServices;
                P.secretEvents.concat(S.fullPictures.profileEvents).forEach(function (name) { events.on(names[name], report); });
                events.on(names[V.characterRenamed], function (oldId, newId) { moveCharacter(oldId, newId); });
                events.on(names[V.characterDeleted], function (event) {
                    const character = event && event[V.deletedCharacter];
                    if (character) moveCharacter(character[S.character.id], null);
                });
            }
            report();
        }

        return {
            onReady: onReady,
            actions: {
                changePictureProfiles: changePictureProfiles, changePictureChoice: changePictureChoice, requestPictureModels: requestPictureModels,
            },
            /** For pictures.js. */
            pictureProfiles: {
                /** The profile with [id]; null when it is gone, or was saved by a newer version of the app. */
                find: function (id) {
                    if (set.isNewer()) return null;
                    return shownProfiles(savedProfiles()).find(function (profile) { return profile.id === id; }) || null;
                },
                isSupported: isSupported,
                /** The profile that is used by default; null for none. */
                byDefault: function () { return set.isNewer() ? null : defaultProfile(); },
                /** Pictures are set up, as far as the page knows without waiting. */
                isSetUp: function () { return wasSupported && !set.isNewer() && defaultProfile() !== null; },
                selfieSetup: selfieSetup,
                /** The user's switch "Auto-offer pictures I ask for" for character [id]. */
                sendsWhenAsked: function (id) { return byCharacter('askInChat')[id] === true; },
                keepOutfit: keepOutfit,
                /** What the user wrote about character [id] for every picture; '' for nothing. */
                looksOf: looksOf,
                oldNamesOf: oldNamesOf,
                keepOldName: keepOldName,
                /** The prompts as the user has them now, by the names of the app's own. */
                prompts: function () { return { selfie: set.textOf('selfie'), scene: set.textOf('scene'), moment: set.textOf('moment') }; },
                onChange: function (run) { onChange = run; },
                /** OpenRouter is asked where the chat asks for replies; before that version SillyTavern has another address for it. */
                asksByChatRoute: async function () { return isAtLeast(await sillyTavernVersion(), CHAT_ROUTE_VERSION); },
            },
        };
    });
})();
