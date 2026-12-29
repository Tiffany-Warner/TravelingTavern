// TravelingTavern bridge part for voice notes read by a voice service: ElevenLabs, Kokoro, OpenRouter, or any other
// that copies how OpenAI does it. Injected by the app before voice.js, which calls the function below once with its kit
// and its settings, and plays and keeps what comes out. SillyTavern's names come only from window.__ttSelectors.
//
// Every request goes through SillyTavern's own server, which adds the key. Only OpenRouter's public list of models is
// read from here directly, without a key. Nothing here is asked for without a tap, and nothing is tried twice.
//
// The keys: SillyTavern keeps one list per slot and always sends the active one. ElevenLabs has a slot of its own.
// OpenRouter and Other share one, and SillyTavern sends its active key to whatever address it is given. So the
// settings remember by its id which key belongs to which of the two, and nothing is sent while another one is active.
// Which one that is, is read from the server each time: the list SillyTavern keeps in the page can be out of date.
// Kokoro's requests carry that key too, so Kokoro may only be on the user's own computer or network.
//
// Keys, addresses and texts are never logged or posted as an error. A key only goes from the app to SillyTavern.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const ONLINE = { connect: 60000, audio: 120000 };
    /** One that may run on the user's own, slow computer. */
    const OWN = { connect: 240000, audio: 240000 };
    const LIMITS = { elevenlabs: ONLINE, openrouter: ONLINE, kokoro: OWN, other: OWN };
    const NAMES = Object.keys(LIMITS);
    const LIST_LIMIT_MS = 30000;
    const KEY_LIMIT_MS = 30000;

    const ELEVENLABS_MODELS = { natural: 'eleven_v4', fast: 'eleven_flash_v2_5' };
    const IN_BRACKETS = { laughs: '[laughs]', sighs: '[sighs]', exhales: '[exhales]', whispers: '[whispers]', crying: '[crying]' };
    /**
     * Which voices can act, by service and model, and how each of the sounds in voice-words.js is written for them, going by the
     * services' own docs. `directions`: marks of any words are understood and passed on as written. Every other voice
     * would read them aloud.
     */
    const ACTING = [
        { service: 'elevenlabs', models: /^eleven_v4$/, sounds: IN_BRACKETS, directions: true },
        // Not its old s1 models, which take round brackets from a fixed list.
        { service: 'openrouter', models: /^fish-audio\/(?!s1\b)/, sounds: IN_BRACKETS, directions: true },
        {
            service: 'openrouter', models: /^google\/gemini-3\.8-/, directions: false,
            sounds: { laughs: '<laugh>', sighs: '<sigh>', exhales: '<exhales>', whispers: '<whispers>', crying: '<cry>' },
        },
    ];
    const OPENROUTER_SPEECH = 'https://openrouter.ai/api/v1/audio/speech';
    const OPENROUTER_MODELS = 'https://openrouter.ai/api/v1/audio/speech/models';
    const KOKORO_ADDRESS = '127.0.0.1:8880';
    /** Kokoro's English voices, best known first. The two letters say accent (a, b) and gender (f, m). */
    const KOKORO_VOICES = ('af_heart af_alloy af_aoede af_bella af_jessica af_kore af_nicole af_nova af_river af_sarah af_sky ' +
        'am_adam am_echo am_eric am_fenrir am_liam am_michael am_onyx am_puck am_santa ' +
        'bf_alice bf_emma bf_isabella bf_lily bm_daniel bm_fable bm_george bm_lewis').split(' ');

    const SAMPLE_TEXT = "Hi, it's me. Call me when you get this.";
    /** A sample is a few seconds; more than this isn't handed to the app. */
    const MAX_SAMPLE_BYTES = 4000000;
    /** Stands in for a key where a service has none, so that another service's isn't sent there. */
    const NO_KEY = { value: 'none', label: 'TravelingTavern: no key' };
    /** How the names of the keys start that the app saves; SillyTavern shows them in its list of keys. */
    const OUR_LABEL = 'TravelingTavern: ';
    const KEY_LABELS = { elevenlabs: OUR_LABEL + 'ElevenLabs', openrouter: OUR_LABEL + 'OpenRouter', other: OUR_LABEL + 'Other' };
    /** Enough to hear how long and how loud something is. */
    const DECODE_RATE = 8000;

    function isObject(value) {
        return !!value && typeof value === 'object' && !Array.isArray(value);
    }

    function trimmed(value) {
        return typeof value === 'string' ? value.trim() : '';
    }

    function namesIn(text) {
        return trimmed(text).split(',').map(trimmed).filter(function (name, i, all) { return name && all.indexOf(name) === i; });
    }

    // ---- Addresses

    /** [host] is this computer or in the user's own network, as far as its name or number says. */
    function isLocal(host) {
        const ip = /^(\d+)\.(\d+)\.\d+\.\d+$/.exec(host);
        if (ip) {
            const a = Number(ip[1]);
            const b = Number(ip[2]);
            return a === 127 || a === 10 || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168) || (a === 100 && b >= 64 && b <= 127);
        }
        // An IPv6 address has no dots either.
        if (host.charAt(0) === '[') return false;
        return host === 'host.docker.internal' || host.indexOf('.') < 0 || /\.(local|ts\.net)$/.test(host);
    }

    /** The IPv4 address an IPv6 [host] stands for (IPv4-mapped or NAT64), as the browser writes them; [host] itself otherwise. */
    function carriedAddress(host) {
        const parts = /^\[(?:::ffff|64:ff9b:):([0-9a-f]{1,4}):([0-9a-f]{1,4})\]$/.exec(host);
        if (!parts) return host;
        const high = parseInt(parts[1], 16);
        const low = parseInt(parts[2], 16);
        return [high >> 8, high & 255, low >> 8, low & 255].join('.');
    }

    /**
     * SillyTavern may block [host] as an address of another device: the ranges in 1.20.1's
     * src/private-request-filter.js, without the ones that are the server's own computer. It looks names up first, so
     * one that is only known in the user's own network counts too; Docker's names for the host are allowed by themselves.
     */
    function isOtherDevice(host) {
        const address = carriedAddress(host);
        if (/^(127|0)\.\d+\.\d+\.\d+$/.test(address) || /(^|\.)localhost$/.test(address) || /^(host|gateway)\.docker\.internal$/.test(address)) return false;
        return isLocal(address) || /^169\.254\.\d+\.\d+$/.test(address) || /^\[(f[cd][0-9a-f]{2}|fe[89ab][0-9a-f]):/.test(address);
    }

    /** SillyTavern [version] ("SillyTavern 1.20.1 …") blocks such addresses unless told otherwise: 1.20 and newer. */
    function blocksOtherDevices(version) {
        const number = /^SillyTavern (\d+)\.(\d+)/.exec(String(version));
        return !!number && (Number(number[1]) > 1 || (Number(number[1]) === 1 && Number(number[2]) >= 20));
    }

    /** What the user typed as a URL; http for one of their own, else https, when they left that out. Null when it isn't one. */
    function urlOf(address) {
        const text = trimmed(address);
        if (!text || /\s/.test(text)) return null;
        try {
            const hasScheme = /^[a-z][a-z0-9+.-]*:\/\//i.test(text);
            let url = new URL(hasScheme ? text : 'http://' + text);
            if (!hasScheme && !isLocal(url.hostname)) url = new URL('https://' + text);
            return /^https?:$/.test(url.protocol) && !url.username && !url.password ? url : null;
        } catch (e) {
            return null;
        }
    }

    function endpointOf(url, base) {
        let path = url.pathname.replace(/\/+$/, '');
        if (!/\/audio\/speech$/.test(path)) path = (path.slice(-base.length) === base ? path : path + base) + '/audio/speech';
        return url.origin + path + url.search;
    }

    // ---- Sound

    /** What [bytes] are, going by how they start: SillyTavern calls everything mp3. Null for no sound the phone knows. */
    function typeOf(bytes) {
        const start = String.fromCharCode.apply(null, bytes.subarray(0, 12));
        if (start.slice(0, 3) === 'ID3') return 'audio/mpeg';
        if (start.slice(0, 4) === 'RIFF' && start.slice(8, 12) === 'WAVE') return 'audio/wav';
        if (start.slice(0, 4) === 'OggS') return 'audio/ogg';
        if (start.slice(0, 4) === 'fLaC') return 'audio/flac';
        if (start.slice(4, 8) === 'ftyp') return 'audio/mp4';
        if (bytes[0] === 0xff && (bytes[1] & 0xe0) === 0xe0) return (bytes[1] & 0x06) === 0 ? 'audio/aac' : 'audio/mpeg';
        return null;
    }

    /** How loud each of [bars] equal parts of [samples] is, from 0 to 100, where 100 is the loudest part. */
    function waveOf(samples, bars) {
        const loudness = Array.from({ length: bars }, function (_, bar) {
            const from = Math.floor(samples.length * bar / bars);
            const to = Math.floor(samples.length * (bar + 1) / bars);
            let sum = 0;
            for (let i = from; i < to; i++) sum += samples[i] * samples[i];
            return to > from ? Math.sqrt(sum / (to - from)) : 0;
        });
        const loudest = Math.max.apply(null, loudness);
        return loudness.map(function (value) { return loudest > 0 ? Math.round(value / loudest * 100) : 0; });
    }

    /** [bytes] as a clip: `{ blob, seconds, wave }`. Throws when the phone can't play them. */
    async function clipOf(bytes, bars) {
        const type = typeOf(bytes);
        if (!type) throw new Error('No sound');
        const sound = await new OfflineAudioContext(1, 1, DECODE_RATE).decodeAudioData(bytes.slice().buffer);
        if (!(sound.duration > 0)) throw new Error('No sound');
        return { blob: new Blob([bytes], { type: type }), seconds: sound.duration, wave: waveOf(sound.getChannelData(0), bars) };
    }

    async function base64Of(blob) {
        const bytes = new Uint8Array(await blob.arrayBuffer());
        let text = '';
        for (let i = 0; i < bytes.length; i += 8192) text += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
        return btoa(text);
    }

    /** Runs [step] with [controller]'s signal; throws once that is aborted, at the latest after [ms], whatever [step] waits for. */
    async function limited(ms, controller, step) {
        const signal = controller.signal;
        const timer = setTimeout(function () { controller.abort(); }, ms);
        const givenUp = new Promise(function (resolve, reject) {
            const end = function () { reject(new Error('Given up')); };
            if (signal.aborted) end();
            else signal.addEventListener('abort', end, { once: true });
        });
        try {
            return await Promise.race([step(signal), givenUp]);
        } finally {
            clearTimeout(timer);
        }
    }

    window.__ttBase64Of = base64Of;
    window.__ttLimited = limited;

    /**
     * The voice services, for voice.js. [set]: its settings. [options]: `bars` in a wave, and `inUse()`, the name
     * of what makes the audio now; `isInUse(name)`, that is it, or it turns the user's recordings into text. `onChange()` runs when something the app shows has changed.
     */
    window.__ttVoiceServices = function (kit, set, options) {
        const S = window.__ttSelectors;
        const V = S.voiceServices;
        const A = S.apiConnection;

        /** secrets.js, once it is loaded. */
        let secrets = null;
        /** ElevenLabs' voices and OpenRouter's models, as last read; null: not yet, or no longer to be trusted. */
        let elevenVoices = null;
        let models = null;
        /** The key typed at the last Connect that failed: `{ service, endpoint, address, id }`. It is still in SillyTavern. */
        let tried = null;
        /** Keys being saved or made active for a Connect. */
        let writesRunning = 0;
        /** The Connect that runs: `{ requestId, controller }`. */
        let attempt = null;
        /** The end of the last Connect, with its clean-up. */
        let connecting = Promise.resolve();
        /** Requests that SillyTavern sends on with the key OpenRouter and Other share, from the look at that key until their answer. */
        const withSharedKey = new Set();
        /** Samples being made, by request. */
        const samples = new Map();

        // ---- Keys

        function slotOf(service) {
            return service === 'elevenlabs' ? V.elevenLabsSecret : V.customSecret;
        }

        /**
         * [state], SillyTavern's list of keys, as just read by [readKeys]; or without it as SillyTavern's page has it. That one
         * is only good for what the app shows: SillyTavern doesn't notice when reading it fails.
         */
        function keysIn(slot, state) {
            const all = state || (secrets ? secrets[A.secretState] : null);
            const entries = isObject(all) ? all[secrets[A.secretKeys][slot]] : null;
            return Array.isArray(entries) ? entries.filter(isObject) : [];
        }

        function activeKey(slot, state) {
            return keysIn(slot, state).find(function (entry) { return entry[A.secretActive]; }) || null;
        }

        function isStandIn(entry) {
            return entry[A.secretLabel] === NO_KEY.label;
        }

        /** The active key's id; null when there is none, or only our stand-in for one. */
        function activeId(slot, state) {
            const entry = activeKey(slot, state);
            return entry && !isStandIn(entry) ? entry[V.secretId] : null;
        }

        function hasKey(slot, id, state) {
            return !!id && keysIn(slot, state).some(function (entry) { return entry[V.secretId] === id; });
        }

        /** The active key was put there by the app, or there is none: the app may change it. One the user chose elsewhere stays. */
        function isOurs(slot, state) {
            const entry = activeKey(slot, state);
            return !entry || String(entry[A.secretLabel]).indexOf(OUR_LABEL) === 0;
        }

        /**
         * The key of [service] when it is in use, though another is active: one the app put there for a Connect that
         * failed and couldn't put things right, because the connection or the page was gone.
         */
        function leftBehind(service, plan, state) {
            const slot = slotOf(service);
            return options.isInUse(service) && isOurs(slot, state) && hasKey(slot, plan.keyId, state) ? plan.keyId : null;
        }

        /** The id of the key that is saved for [service] at [endpoint], or null: then it has to be typed. */
        function savedKey(service, endpoint, state) {
            const slot = slotOf(service);
            const active = activeId(slot, state);
            const plan = planOf(service, saved(service));
            const isSame = plan !== null && plan.endpoint === endpoint;
            const own = isSame ? leftBehind(service, plan, state) : null;
            if (own || service === 'elevenlabs') return own || active;
            if (isSame && active !== null && plan.keyId === active) return active;
            const isTried = tried !== null && tried.service === service && tried.endpoint === endpoint;
            return isTried && hasKey(slot, tried.id, state) ? tried.id : null;
        }

        async function loadSecrets() {
            if (!secrets) secrets = await kit.secretsModule();
            return secrets;
        }

        /** SillyTavern's keys as they are now, without their values. Throws when they can't be read: that never counts as "no key". */
        async function readKeys(signal) {
            const response = await kit.postJson(kit.context(), V.readPath, {}, signal);
            const state = response.ok ? await response.json() : null;
            // SillyTavern answers `{}` when it can't read them, and null for a slot without a key.
            const isWhole = isObject(state) && [V.customSecret, V.elevenLabsSecret].every(function (slot) { return secrets[A.secretKeys][slot] in state; });
            if (!isWhole) throw new Error('Keys not read');
            return state;
        }

        /** Saves [value] as [slot]'s active key; its id. Never called without a value: SillyTavern would delete the key. */
        async function writeKey(slot, value, label) {
            const id = await secrets[A.writeSecret](secrets[A.secretKeys][slot], value, label);
            if (!id) throw new Error('Key not saved');
            return id;
        }

        /** Makes key [id] the active one. SillyTavern's own function for it would also connect the chat's model anew. */
        async function activate(slot, id) {
            await limited(KEY_LIMIT_MS, new AbortController(), async function (signal) {
                const response = await kit.postJson(kit.context(), V.rotatePath, { [V.rotateKey]: secrets[A.secretKeys][slot], [V.rotateId]: id }, signal);
                if (!response.ok) throw new Error('Key not changed');
                await secrets[V.readSecrets]();
            });
        }

        /** Makes the stand-in for a key the active one. */
        async function activateStandIn(slot, state) {
            const entry = keysIn(slot, state).find(isStandIn);
            if (entry) await activate(slot, entry[V.secretId]);
            else await writeKey(slot, NO_KEY.value, NO_KEY.label);
        }

        /**
         * Makes sure that what SillyTavern sends along now is the key of [plan], the service in use, or throws. Puts it back
         * when a failed Connect left another one. Kokoro, which is the user's own, may get any.
         */
        async function holdKey(plan, signal) {
            if (plan.service === 'kokoro') return;
            await loadSecrets();
            await connectOver();
            if (signal.aborted) throw new Error('Given up');
            await lookAtKey(plan, signal);
        }

        /** Resolves when no Connect runs, also none that was started while this waited for another one. */
        async function connectOver() {
            let last = null;
            while (last !== connecting) {
                last = connecting;
                await last;
            }
        }

        /**
         * Runs [send], which has [plan]'s service asked for something, once its key is the one that goes along. A Connect
         * changes the shared key only when this is over, so it can't come between the look at the key and the request.
         */
        async function sendWithKey(plan, signal, send) {
            if (plan.service === 'kokoro') return send();
            await loadSecrets();
            await connectOver();
            if (signal.aborted) throw new Error('Given up');
            const sending = (async function () {
                await lookAtKey(plan, signal);
                if (signal.aborted) throw new Error('Given up');
                return send();
            })();
            if (slotOf(plan.service) === V.customSecret) {
                const over = sending.then(function () {}, function () {}).then(function () { withSharedKey.delete(over); });
                withSharedKey.add(over);
            }
            return sending;
        }

        async function lookAtKey(plan, signal) {
            // One that hangs may still arrive at any moment.
            if (writesRunning > 0) throw new Error('Another key');
            const slot = slotOf(plan.service);
            let state = await readKeys(signal);
            if (hasItsKey(plan, state)) return;
            if (leftBehind(plan.service, plan, state)) await activate(slot, plan.keyId);
            else if (plan.service === 'other' && !plan.keyId && isOurs(slot, state)) await activateStandIn(slot, state);
            else throw needsKey();
            state = await readKeys(signal);
            if (!hasItsKey(plan, state)) throw needsKey();
        }

        function needsKey() {
            return Object.assign(new Error('Another key'), { needsKey: true });
        }

        /** ElevenLabs has a slot of its own, so a key the user put there elsewhere is as good. */
        function hasItsKey(plan, state) {
            const slot = slotOf(plan.service);
            const active = activeId(slot, state);
            if (plan.service === 'elevenlabs') return active !== null && (active === plan.keyId || !leftBehind(plan.service, plan, state));
            return active === plan.keyId;
        }

        /**
         * Saves [value] as [slot]'s active key, which replaces the one there, named [label] or else ElevenLabs. Throws while a
         * Connect is still busy with one.
         */
        async function replaceKey(slot, value, label) {
            await loadSecrets();
            await connecting;
            if (writesRunning > 0) throw new Error('Key still being saved');
            writesRunning++;
            const writing = writeKey(slot, value, label ? OUR_LABEL + label : KEY_LABELS.elevenlabs);
            const writeEnded = function () { writesRunning--; };
            writing.then(writeEnded, writeEnded);
            await limited(KEY_LIMIT_MS, new AbortController(), function () { return writing; });
            if (slot === V.elevenLabsSecret) elevenVoices = null;
        }

        // ---- What is set up

        function saved(service) {
            const part = set.valueOf(service);
            return isObject(part) ? part : {};
        }

        /**
         * [form], as saved or as typed, as what to ask for: `{ service, endpoint, model, names, format, keyId }`.
         * Null when something is missing or can't be right.
         */
        function planOf(service, form) {
            const plan = { service: service, endpoint: null, model: trimmed(form.model), names: namesIn(form.voices), format: 'mp3', keyId: form.key || null };
            if (service === 'elevenlabs') {
                return Object.assign(plan, { model: ELEVENLABS_MODELS[form.quality === 'natural' ? 'natural' : 'fast'] });
            }
            if (service === 'openrouter') {
                return plan.model ? Object.assign(plan, { endpoint: OPENROUTER_SPEECH, format: form.format === 'wav' ? 'wav' : 'mp3' }) : null;
            }
            if (service === 'kokoro') {
                const url = urlOf(form.address === undefined ? KOKORO_ADDRESS : form.address);
                return url && isLocal(url.hostname) ? Object.assign(plan, { endpoint: endpointOf(url, '/v1'), model: 'kokoro', names: KOKORO_VOICES }) : null;
            }
            const url = service === 'other' ? urlOf(form.address) : null;
            return url && plan.model && plan.names.length > 0 ? Object.assign(plan, { endpoint: endpointOf(url, '') }) : null;
        }

        function isSetUp(service) {
            return NAMES.indexOf(service) >= 0 && planOf(service, saved(service)) !== null;
        }

        /** What the voice in use can do besides reading: its entry in ACTING, or null. */
        function acting() {
            const service = options.inUse();
            const plan = isSetUp(service) ? planOf(service, saved(service)) : null;
            return ACTING.find(function (one) { return plan !== null && one.service === service && one.models.test(plan.model); }) || null;
        }

        /** What the app shows of all this. Whether there is a key, never more about it. */
        function state() {
            const openRouter = saved('openrouter');
            const other = saved('other');
            const otherUrl = urlOf(other.address);
            const triedOther = tried !== null && tried.service === 'other' && savedKey('other', tried.endpoint) !== null;
            const hasOther = otherUrl !== null && savedKey('other', endpointOf(otherUrl, '')) !== null;
            const kokoro = saved('kokoro').address;
            return {
                answersInVoice: Object.keys(byCharacter('answersInVoice')).filter(answersInVoice),
                quality: saved('elevenlabs').quality === 'natural' ? 'natural' : 'fast',
                model: trimmed(openRouter.model), modelVoices: trimmed(openRouter.voices),
                kokoroAddress: typeof kokoro === 'string' ? kokoro : KOKORO_ADDRESS,
                otherAddress: trimmed(other.address), otherModel: trimmed(other.model), otherVoices: trimmed(other.voices),
                hasElevenLabsKey: savedKey('elevenlabs', null) !== null,
                hasOpenRouterKey: savedKey('openrouter', OPENROUTER_SPEECH) !== null,
                otherKeyAddress: triedOther ? tried.address : hasOther ? trimmed(other.address) : null,
            };
        }

        // ---- The voices to pick from

        async function fetchElevenVoices(signal) {
            const response = await kit.postJson(kit.context(), V.elevenLabsVoices, {}, signal);
            if (!response.ok) throw Object.assign(new Error('No voices'), { isRefused: isServicesAnswer(response) });
            const list = (await response.json()).voices;
            if (!Array.isArray(list)) throw new Error('No voices');
            return list.filter(function (voice) { return isObject(voice) && trimmed(voice.voice_id); }).map(function (voice) {
                const labels = isObject(voice.labels) ? voice.labels : {};
                const about = [labels.accent, labels.gender].map(trimmed).filter(Boolean).join(', ');
                return {
                    id: voice.voice_id, name: trimmed(voice.name) || voice.voice_id,
                    detail: about.charAt(0).toUpperCase() + about.slice(1),
                    sample: /^https:\/\//.test(voice.preview_url) ? voice.preview_url : null,
                };
            });
        }

        /** OpenRouter's speech models that can send a file the phone plays, by name: `{ id, name, voices, format }`. */
        async function fetchModels(signal) {
            const response = await fetch(OPENROUTER_MODELS, { signal: signal, credentials: 'omit' })
                .catch(function (e) { throw Object.assign(e, { isUnreached: true }); });
            if (!response.ok) throw Object.assign(new Error('No models'), { isRefused: true });
            const list = (await response.json()).data;
            if (!Array.isArray(list)) throw new Error('No models');
            return list.filter(function (model) { return isObject(model) && trimmed(model.id); }).map(function (model) {
                const speech = (Array.isArray(model.output_modalities) ? model.output_modalities : [])
                    .find(function (output) { return isObject(output) && output.type === 'speech'; });
                const about = speech && isObject(speech.supported_parameters) ? speech.supported_parameters : {};
                const values = function (parameter) { return isObject(parameter) && Array.isArray(parameter.values) ? parameter.values : []; };
                const formats = values(about.response_format);
                return {
                    id: model.id, name: trimmed(model.name) || model.id,
                    voices: values(about.voice).filter(trimmed),
                    format: formats.length === 0 || formats.indexOf('mp3') >= 0 ? 'mp3' : formats.indexOf('wav') >= 0 ? 'wav' : null,
                };
            }).filter(function (model) { return model.format !== null; })
                .sort(function (a, b) { return a.name.localeCompare(b.name); });
        }

        async function loadModels(isFresh) {
            if (isFresh || !models) models = await limited(LIST_LIMIT_MS, new AbortController(), fetchModels);
            return models;
        }

        async function loadElevenVoices(isFresh) {
            if (isFresh || !elevenVoices) elevenVoices = await limited(LIST_LIMIT_MS, new AbortController(), fetchElevenVoices);
            return elevenVoices;
        }

        /** [plan]'s voices: `{ id, name, detail, sample, key }`; `key` tells one voice's sample from every other. */
        async function voicesOf(plan, isFresh) {
            let list;
            if (plan.service === 'elevenlabs') {
                list = await loadElevenVoices(isFresh);
            } else if (plan.service === 'kokoro') {
                list = KOKORO_VOICES.map(function (id) {
                    const name = id.slice(3);
                    return {
                        id: id, name: name.charAt(0).toUpperCase() + name.slice(1),
                        detail: (id[0] === 'a' ? 'American' : 'British') + ', ' + (id[1] === 'f' ? 'female' : 'male'),
                    };
                });
            } else {
                const names = plan.names.length > 0 ? plan.names : voicesOfModel(await loadModels(isFresh), plan.model);
                list = names.map(function (name) { return { id: name, name: name }; });
            }
            return list.map(function (voice) {
                return Object.assign({ detail: '', sample: null }, voice, { key: sampleKey(plan, voice.id) });
            });
        }

        function voicesOfModel(list, id) {
            const model = list.find(function (item) { return item.id === id; });
            return model ? model.voices : [];
        }

        function sampleKey(plan, voice) {
            return JSON.stringify([plan.service, plan.endpoint, plan.service === 'elevenlabs' ? '' : plan.model, voice]);
        }

        // ---- Who has which voice

        /** Saved for a character whose voice is the default one because the user said so. Never sent to a service. */
        const DEFAULT_VOICE = 'tt-default';

        /** Reads one of the saved lists, `{ <who>: { <service>: voice } }` or `{ <service>: voice }`. */
        function chosen(holder, service) {
            const voice = isObject(holder) && Object.prototype.hasOwnProperty.call(holder, service) ? holder[service] : null;
            return trimmed(voice) || null;
        }

        /** The choices for [service]: `{ everyone, characters: { <avatar file>: voice } }`. */
        function choicesOf(service) {
            const characters = {};
            const all = set.valueOf('characters');
            Object.keys(isObject(all) ? all : {}).forEach(function (id) {
                const voice = chosen(all[id], service);
                if (voice) characters[id] = voice;
            });
            return { everyone: chosen(set.valueOf('everyone'), service), characters: characters };
        }

        /** The voice [characterId] is heard with. A choice that is gone doesn't count; without the list every choice does. */
        async function voiceFor(plan, characterId) {
            const choices = choicesOf(plan.service);
            const wanted = [choices.characters[characterId], choices.everyone].filter(function (id) { return id && id !== DEFAULT_VOICE; });
            let list = null;
            try {
                list = await voicesOf(plan, false);
            } catch (e) {
                if (wanted.length === 0) throw e;
            }
            if (list === null) return wanted[0];
            const found = wanted.find(function (id) { return list.some(function (voice) { return voice.id === id; }); });
            if (!found && list.length === 0) throw new Error('No voices');
            return found || list[0].id;
        }

        function withVoice(holder, service, voice) {
            const own = Object.assign({}, isObject(holder) ? holder : {});
            if (voice) own[service] = voice;
            else delete own[service];
            return own;
        }

        /** Saves [voice] for [characterId], or for everyone when that is null; null [voice]: none of their own. Null once it is saved, else why not. */
        function chooseVoice(characterId, voice) {
            const service = options.inUse();
            if (NAMES.indexOf(service) < 0) return Promise.resolve('failed');
            if (characterId === null) return change(function () { return { everyone: withVoice(set.valueOf('everyone'), service, voice) }; });
            return changeCharacters(function (all) { return { [characterId]: withVoice(all[characterId], service, voice) }; });
        }

        /** Puts the parts [newOnes] returns for some characters in the saved list; an empty or null one goes. */
        function changeCharacters(newOnes) {
            return change(function () {
                const saved = set.valueOf('characters');
                const all = Object.assign({}, isObject(saved) ? saved : {});
                Object.entries(newOnes(all)).forEach(function (entry) {
                    if (isObject(entry[1]) && Object.keys(entry[1]).length > 0) all[entry[0]] = entry[1];
                    else delete all[entry[0]];
                });
                return { characters: all };
            });
        }

        function change(newParts) {
            return window.__ttChangeValues(kit, function () { return set; }, newParts);
        }

        /** The value [name], which has something for each character, by avatar file. */
        function byCharacter(name) {
            const saved = set.valueOf(name);
            return isObject(saved) ? saved : {};
        }

        /** [characterId] answers a voice note of the user's with one. Off until the user turns it on. */
        function answersInVoice(characterId) {
            return byCharacter('answersInVoice')[characterId] === true;
        }

        /** Saves [answersInVoice] for [characterId]. Null once it is saved, else why not. */
        function setAnswersInVoice(characterId, isOn) {
            if (typeof characterId !== 'string' || !characterId) return Promise.resolve('failed');
            return change(function () {
                const all = Object.assign({}, byCharacter('answersInVoice'));
                if (isOn === true) all[characterId] = true;
                else delete all[characterId];
                return { answersInVoice: all };
            });
        }

        /** Takes what is saved for character [oldId] over to [newId]; null: they are gone. */
        function moveCharacter(oldId, newId) {
            const names = ['characters', 'answersInVoice'].filter(function (name) {
                return Object.prototype.hasOwnProperty.call(byCharacter(name), oldId);
            });
            if (names.length === 0) return;
            change(function () {
                const parts = {};
                names.forEach(function (name) {
                    const all = parts[name] = Object.assign({}, byCharacter(name));
                    if (newId && all[oldId] !== undefined) all[newId] = all[oldId];
                    delete all[oldId];
                });
                return parts;
            }).then(options.onChange);
        }

        /** SillyTavern may give the file name to a new character, who shouldn't start with this one's voice. */
        function onCharacterDeleted(event) {
            const character = event && event[V.deletedCharacter];
            const id = character ? character[S.character.id] : null;
            if (id) moveCharacter(id, null);
        }

        // ---- Reading aloud

        /** SillyTavern passes a service's error on with this status; every other one is about SillyTavern itself. */
        function isServicesAnswer(response) {
            return response.status === 500;
        }

        /** Has [plan]'s service, whose key is known to be the active one, read [text] in [voice]; the clip. Asks once. [onAnswer] runs when it has answered. */
        async function speak(plan, voice, text, signal, onAnswer) {
            const response = plan.service === 'elevenlabs' ?
                await kit.postJson(kit.context(), V.elevenLabsSpeech, {
                    [V.elevenLabsVoice]: voice, [V.elevenLabsRequest]: { [V.elevenLabsModel]: plan.model, [V.elevenLabsText]: text },
                }, signal) :
                await kit.postJson(kit.context(), V.customSpeech, {
                    [V.speechAddress]: plan.endpoint, [V.speechModel]: plan.model, [V.speechText]: text,
                    [V.speechVoice]: voice, [V.speechFormat]: plan.format, [V.speechSpeed]: 1,
                }, signal);
            if (onAnswer) onAnswer();
            if (!response.ok) {
                const isUnreached = plan.service !== 'elevenlabs' && (await response.text()) === V.speechUnreached;
                throw Object.assign(new Error('No audio'), { isUnreached: isUnreached, isRefused: !isUnreached && isServicesAnswer(response) });
            }
            return clipOf(new Uint8Array(await response.arrayBuffer()), options.bars);
        }

        /** [speak] with the right key, once: [request] remembers how far it got. */
        function speakWithKey(request, plan, voice, text, signal) {
            return sendWithKey(plan, signal, function () {
                request.isAsked = true;
                return speak(plan, voice, text, signal, function () { request.isAnswered = true; });
            });
        }

        /**
         * Has the service in use read [text] as [characterId]: `{ blob, seconds, wave, by }`. Throws when it couldn't, or
         * [controller] ends it; the error says `why` ([reasonOf]) and which `service`.
         */
        async function make(text, characterId, controller) {
            const request = newRequest(controller);
            const service = request.service;
            const plan = planOf(service, saved(service));
            try {
                return await limited(LIMITS[service].audio, controller, async function (signal) {
                    // ElevenLabs' list needs the key too. The lists can take a while, so the last look is right before the text goes.
                    if (service === 'elevenlabs' && !elevenVoices) await holdKey(plan, signal);
                    const voice = await voiceFor(plan, characterId);
                    const clip = await speakWithKey(request, plan, voice, text, signal);
                    return Object.assign(clip, { by: service + ':' + voice });
                });
            } catch (e) {
                // A voice or a model may be gone since the lists were read.
                elevenVoices = models = null;
                throw Object.assign(new Error('No audio'), { name: String(e && e.name), why: await reasonOf(request, e), service: service });
            }
        }

        async function sampleOf(clip) {
            if (clip.blob.size > MAX_SAMPLE_BYTES) throw new Error('Sample too long');
            return base64Of(clip.blob);
        }

        // ---- Connect

        /**
         * Tries the service in [form] (`service`, `key`, and its fields) and saves it as the one in use when it
         * works. Answers `voiceConnectResult` tagged [requestId]: ok, with a sample where one was made, or
         * `error`: `failed`, `maybeBlocked` (the same, and SillyTavern may be blocking the address), `notLocal`, `newer` or `notSaved`. Then what was in use before still is, with its key.
         */
        function connect(requestId, form) {
            cancelConnect();
            const mine = attempt = { requestId: requestId, controller: new AbortController() };
            connecting = connecting.then(function () {
                return kit.whileAsking(function () { return tryService(mine, isObject(form) ? form : {}); });
            }).catch(function (e) {
                kit.postError('Voice service clean-up failed: ' + (e && e.name));
            }).then(options.onChange);
        }

        /** Ends the Connect that runs, or only [requestId] when it is given. One that is saving already goes on. */
        function cancelConnect(requestId) {
            if (attempt && (requestId === undefined || attempt.requestId === requestId)) attempt.controller.abort();
        }

        async function tryService(mine, form) {
            /** What was done to the keys: `{ slot, before, writing }`. */
            const keys = { slot: null, before: null, writing: null };
            let answer = { ok: false, error: 'failed' };
            try {
                answer = await limitedTry(mine, form, keys);
            } catch (e) {
                if (!mine.controller.signal.aborted) kit.postError('Voice service not connected: ' + (e && e.name));
                if (e && e.isUnreached && await mayBeBlocked(form).catch(function () { return false; })) answer = { ok: false, error: 'maybeBlocked' };
            }
            if (answer.ok) tried = null;
            if (attempt === mine) attempt = null;
            kit.post('voiceConnectResult', Object.assign({ requestId: mine.requestId }, answer));
            if (!answer.ok && keys.slot) await putKeysBack(keys);
        }

        /** The typed address in [form] is one this SillyTavern blocks until it is allowed in its config.yaml. */
        async function mayBeBlocked(form) {
            if (form.service !== 'kokoro' && form.service !== 'other') return false;
            const url = urlOf(form.address);
            return !!url && isOtherDevice(url.hostname) && blocksOtherDevices((await kit.scriptModule())[V.version]);
        }

        async function limitedTry(mine, form, keys) {
            const service = form.service;
            if (NAMES.indexOf(service) < 0) return { ok: false, error: 'failed' };
            if (set.isNewer()) return { ok: false, error: 'newer' };
            if (service === 'kokoro' && urlOf(form.address) && !isLocal(urlOf(form.address).hostname)) return { ok: false, error: 'notLocal' };
            let found = null;
            await limited(LIMITS[service].connect, mine.controller, async function (signal) {
                await loadSecrets();
                found = await testService(service, form, keys, signal);
            });
            const error = await change(function () { return { service: service, [service]: found.part }; });
            if (error) return { ok: false, error: error === 'newer' ? 'newer' : 'notSaved' };
            if (service === 'elevenlabs') elevenVoices = found.voices;
            return { ok: true, sampleKey: found.sampleKey || null, audio: found.audio || null };
        }

        /** What to save for [service] once it has answered: `{ part, voices?, sampleKey?, audio? }`. */
        async function testService(service, form, keys, signal) {
            const part = await partFrom(service, form);
            const plan = planOf(service, part);
            if (!plan) throw new Error('Not filled in');
            if (service !== 'kokoro') {
                plan.keyId = await useKey(plan, form, keys, signal);
                if (plan.keyId) part.key = plan.keyId;
            }
            if (service === 'elevenlabs') {
                const voices = await fetchElevenVoices(signal);
                if (voices.length === 0) throw new Error('No voices');
                return { part: part, voices: voices };
            }
            const first = (await voicesOf(plan, false))[0];
            if (!first) throw new Error('No voices');
            const clip = await speak(plan, first.id, SAMPLE_TEXT, signal);
            return { part: part, sampleKey: first.key, audio: clip.blob.size > MAX_SAMPLE_BYTES ? null : await base64Of(clip.blob) };
        }

        /** The settings for [service] out of the typed [form], without a key. */
        async function partFrom(service, form) {
            if (service === 'elevenlabs') return { quality: form.quality === 'natural' ? 'natural' : 'fast' };
            if (service === 'kokoro') return { address: trimmed(form.address) };
            if (service === 'other') return { address: trimmed(form.address), model: trimmed(form.model), voices: trimmed(form.voices) };
            const model = (await loadModels(false)).find(function (item) { return item.id === form.model; });
            if (!model) throw new Error('No such model');
            const part = { model: model.id };
            if (model.voices.length === 0) part.voices = trimmed(form.voices);
            if (model.format !== 'mp3') part.format = model.format;
            return part;
        }

        /**
         * Makes the key for [plan] the active one: the typed one, else the one saved for it. Its id; null for none, which
         * only Other may do without. Throws unless the server says that it is the active one now.
         */
        async function useKey(plan, form, keys, signal) {
            const slot = slotOf(plan.service);
            const typed = trimmed(form.key);
            if (slot === V.customSecret) await Promise.all(Array.from(withSharedKey));
            if (signal.aborted) throw new Error('Given up');
            if (writesRunning > 0) throw new Error('Key still being saved');
            const state = await readKeys(signal);
            const known = typed ? null : savedKey(plan.service, plan.endpoint, state);
            if (!typed && !known && plan.service !== 'other') throw new Error('No key');
            const active = activeKey(slot, state);
            // Nothing is sent along without an active key, nor with the stand-in.
            if (!typed && activeId(slot, state) === known) return known;
            if (signal.aborted) throw new Error('Given up');
            keys.slot = slot;
            keys.before = active ? active[V.secretId] : null;
            keys.writing = known ? activate(slot, known).then(function () { return known; }) :
                typed ? writeKey(slot, typed, KEY_LABELS[plan.service]) : activateStandIn(slot, state);
            writesRunning++;
            const writeEnded = function () { writesRunning--; };
            keys.writing.then(writeEnded, writeEnded);
            if (typed) {
                keys.writing.then(function (id) {
                    tried = { service: plan.service, endpoint: plan.endpoint, address: trimmed(form.address), id: id };
                }, function () {});
            }
            const id = typed || known ? await keys.writing : (await keys.writing, null);
            if (activeId(slot, await readKeys(signal)) !== id) throw new Error('Another key');
            return id;
        }

        /**
         * The service didn't work: the key from before is active again, for what is in use. Where there was none, one
         * without a key may be in use, so the stand-in takes its place. The new key stays in SillyTavern's list. When this
         * fails too, [holdKey] does it before the service in use is asked for something.
         */
        async function putKeysBack(keys) {
            const isOver = keys.writing.then(function () {}, function () {});
            const putBack = function () {
                return limited(KEY_LIMIT_MS, new AbortController(), async function (signal) {
                    if (keys.before) await activate(keys.slot, keys.before);
                    else if (keys.slot === V.customSecret) await activateStandIn(keys.slot, await readKeys(signal));
                });
            };
            // SillyTavern's own write has no limit; one that hangs is put right whenever it ends.
            const inTime = await Promise.race([
                isOver.then(function () { return true; }),
                new Promise(function (resolve) { setTimeout(function () { resolve(false); }, KEY_LIMIT_MS); }),
            ]);
            if (inTime) await putBack();
            else isOver.then(putBack).catch(function (e) { kit.postError('Voice service key not put back: ' + (e && e.name)); }).then(options.onChange);
        }

        // ---- For the app

        /** [whyNot], when given, says in one word of ours what the error means for the app. */
        function answering(type, requestId, work, whyNot) {
            work().then(function (result) {
                kit.post(type, Object.assign({ requestId: requestId, ok: true }, result));
            }, async function (e) {
                kit.postError('Voice request failed: ' + (e && e.name));
                kit.post(type, Object.assign({ requestId: requestId, ok: false }, whyNot ? { error: await whyNot(e) } : {}));
            });
        }

        /** One request to the service in use, from the tap on: what [reasonOf] needs once it has failed. [controller] ends it. */
        function newRequest(controller = new AbortController()) {
            const service = options.inUse();
            // Kokoro's address isn't saved while it is the usual one.
            const form = Object.assign({ address: KOKORO_ADDRESS }, saved(service), { service: service });
            return { service: service, form: form, controller: controller, isAsked: false, isAnswered: false };
        }

        /**
         * Why [request] ended with [e]: `unreached` (the service didn't answer), `maybeBlocked` (the same, and SillyTavern may
         * be blocking its address), `noKey`, `refused` (it answered with an error) or `failed`. Never the service's own words.
         * ElevenLabs is never `unreached`: SillyTavern answers the same when it refused.
         */
        async function reasonOf(request, e) {
            if (e && e.needsKey) return 'noKey';
            if (e && e.isRefused) return 'refused';
            const isTooLate = request.controller.signal.aborted && request.isAsked && !request.isAnswered;
            if (request.service === 'elevenlabs' || !(isTooLate || (e && e.isUnreached))) return 'failed';
            return await mayBeBlocked(request.form).catch(function () { return false; }) ? 'maybeBlocked' : 'unreached';
        }

        /** Answers `voiceList` tagged [requestId]: the voices of the service in use, read anew, or `error` ([reasonOf]). */
        function requestVoiceList(requestId) {
            const request = newRequest();
            answering('voiceList', requestId, async function () {
                const service = request.service;
                const plan = isSetUp(service) ? planOf(service, saved(service)) : null;
                if (!plan) throw new Error('Not set up');
                return limited(LIST_LIMIT_MS, request.controller, async function (signal) {
                    if (service === 'elevenlabs') await holdKey(plan, signal);
                    request.isAsked = true;
                    return { voices: await voicesOf(plan, true) };
                });
            }, function (e) { return reasonOf(request, e); });
        }

        /** Answers `voiceModels` tagged [requestId]: OpenRouter's speech models, read anew. */
        function requestVoiceModels(requestId) {
            answering('voiceModels', requestId, async function () {
                const list = await loadModels(true);
                return { models: list.map(function (model) { return { id: model.id, name: model.name, hasVoices: model.voices.length > 0 }; }) };
            });
        }

        /** Has the service in use say a few words in [voice]. Answers `voiceSample` tagged [requestId], with `error` ([reasonOf]) when it failed. */
        function makeVoiceSample(requestId, voice) {
            const request = newRequest();
            samples.set(requestId, request.controller);
            answering('voiceSample', requestId, async function () {
                try {
                    const plan = planOf(request.service, saved(request.service));
                    const clip = await kit.whileAsking(function () {
                        return limited(LIMITS[request.service].connect, request.controller, function (signal) {
                            return speakWithKey(request, plan, voice, SAMPLE_TEXT, signal);
                        });
                    });
                    return { audio: await sampleOf(clip) };
                } finally {
                    samples.delete(requestId);
                }
            }, function (e) { return reasonOf(request, e); });
        }

        /** The app doesn't want the answer to [requestId] any more. */
        function cancelVoiceRequest(requestId) {
            cancelConnect(requestId);
            if (samples.has(requestId)) samples.get(requestId).abort();
        }

        let isListening = false;
        function onReady(ctx) {
            if (!isListening) {
                isListening = true;
                const events = ctx[S.context.eventSource];
                const names = ctx[S.context.eventTypes];
                events.on(names[V.characterDeleted], onCharacterDeleted);
                events.on(names[V.characterRenamed], function (oldId, newId) { moveCharacter(oldId, newId); });
                V.secretEvents.forEach(function (name) { events.on(names[name], options.onChange); });
            }
            loadSecrets().then(options.onChange).catch(function (e) { kit.postError('Keys not read: ' + (e && e.name)); });
        }

        return {
            /** For voice-to-text.js: who else needs a key asks for it here. */
            keys: {
                limited: limited, activeId: activeId, replace: replaceKey,
                /** The keys as they are on the server now, within [ms]. */
                read: async function (ms) {
                    await loadSecrets();
                    return limited(ms, new AbortController(), readKeys);
                },
                holdElevenLabs: function (signal) { return holdKey(planOf('elevenlabs', saved('elevenlabs')), signal); },
            },
            names: NAMES, isSetUp: isSetUp, acting: acting, state: state, choicesOf: choicesOf, chooseVoice: chooseVoice,
            answersInVoice: answersInVoice, setAnswersInVoice: setAnswersInVoice, make: make, onReady: onReady,
            actions: {
                connectVoiceService: connect,
                requestVoiceList: requestVoiceList,
                requestVoiceModels: requestVoiceModels,
                makeVoiceSample: makeVoiceSample,
                cancelVoiceRequest: cancelVoiceRequest,
            },
        };
    };
})();
