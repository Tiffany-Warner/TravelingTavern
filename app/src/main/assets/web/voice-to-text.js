// TravelingTavern bridge part for a service that turns the user's voice notes into text: ElevenLabs, Groq, Mistral or
// OpenAI. Used by voice.js, which comes after it and hands it its settings, the keys (voice-services.js) and the
// recording from the app (voice-own.js). SillyTavern's names come only from window.__ttSelectors.
//
// The recording goes to SillyTavern's own server, which adds the key and passes it on. It is sent once, and only after
// the user's tap on Send. Groq, Mistral and OpenAI use the keys the chats use; ElevenLabs the one of the voices.
//
// Recordings, texts and keys are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const PHONE = 'phone';
    const MODELS = {
        elevenlabs: 'scribe_v2',
        groq: 'whisper-large-v3-turbo',
        mistral: 'voxtral-mini-transcribe-3',
        openai: 'gpt-transcribe',
    };
    const NAMES = Object.keys(MODELS);
    const LABELS = { groq: 'Groq', mistral: 'Mistral', openai: 'OpenAI' };
    /** A service gets this long, and twice the recording's length on top: a slow one of the user's own needs it. */
    const TEXT_LIMIT_MS = 90000;
    const KEY_LIMIT_MS = 30000;
    const RECORDING = { name: 'voice-note.wav', type: 'audio/wav' };

    /** [set]: the voice settings. [keys]: from voice-services.js. [takeRecording]: from voice-own.js. */
    window.__ttVoiceToText = function (kit, set, keys, takeRecording) {
        const S = window.__ttSelectors;
        const V = S.voiceServices;

        /** Recordings being turned into text, by request. */
        const running = new Map();

        function slotOf(name) {
            return name === 'elevenlabs' ? V.elevenLabsSecret : V.hearSecrets[name];
        }

        /** Who turns the user's voice notes into text. Anything this app doesn't know counts as the phone. */
        function inUse() {
            const saved = set.valueOf('toText');
            return NAMES.indexOf(saved) >= 0 ? saved : PHONE;
        }

        /** What the app shows: who does it, and for which services there is a key. */
        function state() {
            return { toText: inUse(), textKeys: NAMES.filter(function (name) { return keys.activeId(slotOf(name)) !== null; }) };
        }

        /**
         * Makes [name] the one in use, a service with [key], or with the saved one when that is empty. Null once it is saved,
         * else `newer` or `failed`. A new key stays in SillyTavern when saving the settings fails after it.
         */
        async function choose(name, key) {
            if (set.isNewer()) return 'newer';
            if (name !== PHONE && NAMES.indexOf(name) < 0) return 'failed';
            let id = null;
            try {
                if (name !== PHONE) id = await keyFor(name, typeof key === 'string' ? key.trim() : '');
            } catch (e) {
                kit.postError('Text service not saved: ' + (e && e.name));
                return 'failed';
            }
            return window.__ttChangeValues(kit, function () { return set; }, function () {
                if (name !== 'elevenlabs') return { toText: name };
                // The voices know their key by its id.
                return { toText: name, elevenlabs: Object.assign({}, set.valueOf('elevenlabs'), { key: id }) };
            });
        }

        /** The id of [name]'s active key, after saving [typed] as that when there is one. Throws when there is none in the end. */
        async function keyFor(name, typed) {
            const slot = slotOf(name);
            if (typed) await keys.replace(slot, typed, name === 'elevenlabs' ? null : LABELS[name]);
            const id = keys.activeId(slot, await keys.read(KEY_LIMIT_MS));
            if (id === null) throw new Error('No key');
            return id;
        }

        /**
         * Has the service in use turn the recording handed over as [requestId], a WAV file of [seconds], into text. Answers
         * `voiceTextResult` tagged [requestId]: ok with `text`, empty for no words; or not, when it couldn't.
         */
        function turnIntoText(requestId, seconds) {
            const pieces = takeRecording(requestId);
            const controller = new AbortController();
            running.set(requestId, controller);
            kit.whileAsking(function () { return textOf(pieces, seconds, controller); }).then(function (text) {
                kit.post('voiceTextResult', { requestId: requestId, ok: true, text: text });
            }, function (e) {
                if (!controller.signal.aborted) kit.postError('Recording not turned into text: ' + (e && e.name));
                kit.post('voiceTextResult', { requestId: requestId, ok: false });
            }).then(function () { running.delete(requestId); });
        }

        async function textOf(pieces, seconds, controller) {
            const name = inUse();
            if (name === PHONE || pieces.length === 0) throw new Error('Nothing to do');
            const extra = seconds > 0 ? seconds * 2000 : 0;
            return keys.limited(TEXT_LIMIT_MS + extra, controller, async function (signal) {
                if (name === 'elevenlabs') await keys.holdElevenLabs(signal);
                const form = new FormData();
                form.append(V.hearFile, new File(pieces, RECORDING.name, { type: RECORDING.type }));
                form.append(V.hearModel, MODELS[name]);
                const response = await fetch(V.hear[name], {
                    method: 'POST', body: form, cache: 'no-cache', signal: signal,
                    headers: kit.context()[S.context.getRequestHeaders]({ [V.withoutContentType]: true }),
                });
                if (!response.ok) throw new Error('No text');
                const text = (await response.json())[V.hearText];
                if (typeof text !== 'string') throw new Error('No text');
                return hasWords(text) ? text.trim() : '';
            });
        }

        /** A service may write sounds in brackets, such as "(music)". Only those are no words. */
        function hasWords(text) {
            return /[\p{L}\p{N}]/u.test(text.replace(/\([^()]*\)|\[[^\[\]]*\]/g, ''));
        }

        /** The app doesn't want the text of [requestId] any more. */
        function cancelVoiceText(requestId) {
            takeRecording(requestId);
            if (running.has(requestId)) running.get(requestId).abort();
        }

        return { state: state, inUse: inUse, choose: choose, actions: { turnIntoText: turnIntoText, cancelVoiceText: cancelVoiceText } };
    };
})();
