// TravelingTavern bridge part for voice notes (Chat → Scene → Voice note, and Settings → Voice). Injected by the
// app before bridge.js, which calls the factory below once with its kit and adds the returned actions to
// window.__ttBridge. SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// A voice note is an ordinary message with a mark in its `extra`: SillyTavern sends, edits and searches it like
// any other, and a computer shows it as text. Only the app's clean chat draws it as a voice note. The request for
// one goes through the Scene sheet's own path (scene.js), which asks this part for the note and hands it the reply.
//
// With a voice that can act (voice-services.js), the model also marks how something is said, such as [laughs]. As soon as
// the reply is there, the marks are taken out of its text and kept in the voice note's mark, as `spoken`: the model must
// not read them again and make a habit of them. What a voice says for a text is worked out in voice-words.js. When the user
// wants to see them, they are drawn in the note's opened text; the message itself stays without them.
//
// The audio is made at the first tap on Play, by the app or by a voice service (voice-services.js), and kept as a
// file in SillyTavern. The user's own notes come with theirs (voice-own.js), and can be put right (voice-fix.js).
// The file's path is only ever in the mark: in SillyTavern's own places for media it would be sent to the model. SillyTavern's own text-to-speech extension is
// never read or changed.
//
// Texts, prompts and paths are never logged or posted as an error. The text to read goes to the app, which needs it.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** The hidden note's text while the user hasn't changed it. SillyTavern fills in the macros. */
    const ORIGINAL_PROMPT = "{{char}}'s next reply is a voice note that {{char}} records and sends to {{user}}. Write only the words {{char}} says into the phone, and nothing before or after them: this one time leave out any tracker, status block, summary or notes, even if other instructions ask for them in every reply. {{user}} hears {{char}}'s voice and nothing else, so everything {{char}} feels has to come through in how they say it. Let it sound spoken: natural, in {{char}}'s own way of talking and the language of the chat, as long as a real voice note would be, at most one paragraph.";
    /** Goes along after it when the voice takes directions, while the user hasn't changed it. */
    const ORIGINAL_TONE_PROMPT = "This voice can act. Where {{char}}'s tone changes, write how it sounds in square brackets right before the words, in one to three plain English words. That can be a mood or a way of speaking, such as [softly], [worried], [teasing] or [angry], or a sound, such as [laughs], [sighs] or [whispers]. Let it follow the mood of the scene right now. Start with one, and use up to three more only where the tone really changes. An ellipsis makes a pause, and capitals stress a word.";
    /** In its place for a voice that only does a few sounds. */
    const SOUNDS_NOTE = "[When {{char}} laughs, sighs, breathes out, whispers or cries in the voice note, mark it right where it happens with one of these: [laughs] [sighs] [exhales] [whispers] [crying]. Only where it fits.]";

    /** The shape of a mark. One with a higher number comes from a newer app and shows as text. */
    const MARK_VERSION = 1;
    const WAVE_BARS = 25;

    /** Who makes the characters' audio without a service. */
    const NO_SERVICE = 'none';
    const PHONE = 'phone';

    const NOTE_CLASS = 'tt-voice-note';
    const WRITING_CLASS = 'tt-voice-writing';
    const OPEN_CLASS = 'tt-voice-open';
    const EMOTION_CLASS = 'tt-voice-emotion';
    const ICONS = {
        play: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5v14l11-7z"/></svg>',
        pause: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 5h4v14H6zM14 5h4v14h-4z"/></svg>',
        making: '<span class="tt-voice-spinner"></span>',
        arrow: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7.4 8.6 12 13.2l4.6-4.6L18 10l-6 6-6-6z"/></svg>',
        problem: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M11 15h2v2h-2zm0-8h2v6h-2zm1-5a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 18a8 8 0 1 1 0-16 8 8 0 0 1 0 16z"/></svg>',
    };
    const TEXTS = {
        making: 'Getting the audio…',
        noEmotions: 'No emotions added',
        notForThisVoice: 'No emotions this voice can do',
        failed: "Couldn't get the audio. Try again, or check Voice in Settings.",
        empty: 'This voice note came back empty. The AI may have used up its reply length on thinking. Try again, or raise the response length in full SillyTavern.',
        gone: "This recording isn't on your SillyTavern anymore.",
        blocked: "If it runs on another device, SillyTavern may be blocking its address. To allow it, add the address to allowedRanges under privateAddressWhitelist in SillyTavern's config.yaml.",
    };
    const SERVICE_NAMES = { elevenlabs: 'ElevenLabs', kokoro: 'Kokoro', openrouter: 'OpenRouter', other: 'The voice service' };
    /** Why a service didn't make a note's audio, where Character voices may help; [name]: one of SERVICE_NAMES. The app's lists say the same. */
    const REASONS = {
        unreached: function (name, service) {
            if (service === 'kokoro') return "Kokoro isn't answering. Start it on your computer, then try again.";
            return name + (service === 'other' ? " isn't answering. Check that it's running and that its address is right." : " isn't answering. Try again later.");
        },
        maybeBlocked: function (name, service) { return REASONS.unreached(name, service) + '\n' + TEXTS.blocked; },
        noKey: function (name, service) {
            return name + (service === 'other' ? ' needs its API key again.' : ' needs an API key before you can hear this.');
        },
        refused: function (name, service) {
            const isOwnSetup = service === 'kokoro' || service === 'other';
            return name + " couldn't make the audio. Check " + (isOwnSetup ? 'its setup.' : 'your key and your credits there.');
        },
    };
    /** A reply without a word: the model came to its end before it wrote any. */
    const EMPTY = { why: 'empty' };
    const FAILED = { why: 'failed' };
    const GONE = { why: 'gone' };

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const V = S.voice;
        const M = S.message;
        const TYPES = S.scene.types;
        const words = window.__ttVoiceWords;
        const readAloud = words.readAloud;

        /** Longer than the app's own 60 s, after which it says so. */
        const MAKE_LIMIT_MS = 65000;
        const FILE_LIMIT_MS = 30000;
        /** A service's audio can be some megabytes, and making it again costs the user money: its upload gets more time. */
        const SLOWEST_BYTES_PER_MS = 25;

        /** About how big a second of sound is in a service's file, for the time to fetch it. The phone's own are small enough without. */
        function bytesPerSecond(path) {
            if (path.endsWith(V.fileEnds[V.audioType])) return 0;
            // Uncompressed: 24,000 samples a second of 16 bit. Else at most what an mp3 of 128 kbit/s takes.
            return path.endsWith('.wav') ? 48000 : 16000;
        }
        const SAVE_LIMIT_MS = 55000;
        const POLL_MS = 500;
        /** How long a clip's save waits for a reply or another save to end, before its next chance. */
        const FREE_LIMIT_MS = 600000;
        /** How long the save with the mark of the user's voice note is looked out for: a local model's reply can take minutes. */
        const REPLY_WATCH_MS = 1800000;

        const own = window.__ttOwnVoiceNotes(kit, {
            upload: upload, deleteFile: deleteFile, onSent: takeOwn, onReplyOver: keepOwn, isFree: isFree, marksOf: marksOf,
            bytesOf: bytesOf, isAbout: isAbout, isSameChat: isSameChat, answersInVoice: answersInVoice,
        });
        const fixing = window.__ttFixVoiceNotes(kit, { isFromUser: isFromUser, isFree: isFree, moveNote: moveNote });
        const set = window.__ttAppPrompts(kit, {
            key: 'voice', originals: { prompt: ORIGINAL_PROMPT, tonePrompt: ORIGINAL_TONE_PROMPT }, onChange: report,
            values: ['service', 'everyone', 'characters', 'elevenlabs', 'openrouter', 'kokoro', 'other', 'toText', 'answersInVoice'],
        });
        const services = window.__ttVoiceServices(kit, set, { bars: WAVE_BARS, inUse: service, isInUse: isInUse, onChange: function () { safely(report); } });
        const hearing = window.__ttVoiceToText(kit, set, services.keys, own.takeRecording);

        /** The open chat the things below belong to. */
        let chat = null;
        /** Notes whose text is shown. */
        const open = new Set();
        /** What went wrong at the last tap, by note: `{ why, service }`, [FAILED], [GONE] or one of REASONS for a service. */
        const problems = new Map();
        /** Audio being made or fetched, by note: `{ requestId, isCancelled, controller }`. */
        const jobs = new Map();
        /**
         * Audio in memory until the chat closes, by note: `{ from, url, blob, seconds, wave, by, path, isMarked, isKept, isKeeping,
         * isSaving }`. One the user just sent also has `nextSave`, the watch on the save with its mark, and `isAwaited`: its
         * reply isn't over, so nothing else saves it yet.
         */
        const clips = new Map();
        /** What the app is making, by request: `{ pieces, end }`. */
        const requests = new Map();
        /** The note tapped last: only its audio starts when it is there. */
        let wanted = null;
        /** The one that plays or is paused: `{ key, audio, isPaused }`, or null. */
        let player = null;
        /** The voice note being written, or null: `{ type, index, swipe, text, spoken, key }`. Its text doesn't show. */
        let writing = null;
        /** The last request for a voice note asked for marks. Another voice may be in use by the time its reply is there. */
        let hasAskedForMarks = false;
        let isListening = false;
        /** The user wants to see the marks in a character's opened note. Kept by the app. */
        let showsEmotions = false;

        function isObject(value) {
            return !!value && typeof value === 'object' && !Array.isArray(value);
        }

        function messages() {
            const ctx = kit.context();
            return (ctx && ctx[S.context.chat]) || [];
        }

        function safely(step) {
            try {
                return step();
            } catch (e) {
                kit.postError('Voice step failed: ' + (e && e.name));
                return undefined;
            }
        }

        function isSameChat(a, b) {
            return !!a && !!b && a.characterId === b.characterId && a.chatFile === b.chatFile;
        }

        // ---- The settings

        /** Who makes the audio now. Anything this app doesn't know, or a service without all it needs, counts as none. */
        function service() {
            const saved = set.valueOf('service');
            return saved === PHONE || services.isSetUp(saved) ? saved : NO_SERVICE;
        }

        /** [name] makes the characters' audio or turns the user's recordings into text. */
        function isInUse(name) {
            return service() === name || hearing.inUse() === name;
        }

        function isSetUp() {
            return service() !== NO_SERVICE;
        }

        /** A voice note of the user's to [characterId] gets one back: the user turned that on for them, and there are voices. */
        function answersInVoice(characterId) {
            return isSetUp() && services.answersInVoice(characterId);
        }

        function report() {
            const inUse = service();
            const acting = services.acting();
            kit.post('voiceSettings', Object.assign({ service: inUse, canAct: acting !== null, canDirect: acting !== null && acting.directions }, services.state(), hearing.state(), services.choicesOf(inUse)));
        }

        function answerChange(requestId, change) {
            change.then(function (error) {
                safely(report);
                kit.post('voiceSettingsResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
            });
        }

        /**
         * Saves that nobody or the phone makes the characters' audio; a service is only saved by its own Connect.
         * Answers `voiceSettingsResult` tagged [requestId]: ok, or `newer` or `failed`.
         */
        function setVoiceService(requestId, name) {
            answerChange(requestId, window.__ttChangeSettings(kit, function () { return set; }, 'service', function () {
                return name === NO_SERVICE || name === PHONE ? name : null;
            }));
        }

        /**
         * Saves who turns the user's voice notes into text: `phone`, or a service with its [key], typed or empty for the
         * saved one. Answered like [setVoiceService].
         */
        function setTextService(requestId, name, key) {
            answerChange(requestId, hearing.choose(name, key));
        }

        /** Saves [voice] of the service in use for [characterId]; null: for everyone. Answered like [setVoiceService]. */
        function chooseServiceVoice(requestId, characterId, voice) {
            answerChange(requestId, services.chooseVoice(characterId, voice));
        }

        /** Saves whether [characterId] answers the user's voice notes with one. Answered like [setVoiceService]. */
        function setAnswersInVoice(requestId, characterId, isOn) {
            answerChange(requestId, services.setAnswersInVoice(characterId, isOn));
        }

        // ---- The mark

        function ownPart(holder) {
            const own = isObject(holder) && isObject(holder[M.extra]) ? holder[M.extra][S.scene.ownExtra] : null;
            return isObject(own) ? own : {};
        }

        function isWave(wave) {
            return Array.isArray(wave) && wave.length === WAVE_BARS &&
                wave.every(function (bar) { return Number.isInteger(bar) && bar >= 0 && bar <= 100; });
        }

        function isLength(seconds) {
            return typeof seconds === 'number' && isFinite(seconds) && seconds > 0;
        }

        /** The mark on [message] as it is saved, unless a newer app wrote it. Its parts aren't checked. */
        function savedMark(message) {
            const mark = message ? ownPart(message).voice : null;
            return isObject(mark) && mark.v === MARK_VERSION ? mark : null;
        }

        /**
         * The mark on [message], as far as it still counts. In a browser on a computer SillyTavern keeps a character's mark when
         * the reply is swiped, continued or edited: another text of the same date is a voice note without audio, and one
         * of another date is an ordinary message. The user's own recording stays with whatever its text says.
         */
        function markOf(message) {
            const mark = savedMark(message);
            const of = mark && mark.from === 'character' ? mark.of : null;
            if (!isObject(of) || of.text === printOf(message[M.text])) return mark;
            return of.date === dateOf(message) ? plainMark() : null;
        }

        /**
         * What tells text [text] from another one without keeping it: its length and a hash. It is saved in chats, so the way it is
         * worked out must stay the same, or voice notes that are there already would count as changed and lose their audio.
         */
        function printOf(text) {
            const all = String(text || '');
            let hash = 0;
            for (let i = 0; i < all.length; i++) hash = (Math.imul(hash, 31) + all.charCodeAt(i)) | 0;
            return all.length + ':' + hash;
        }

        function dateOf(holder) {
            return String(holder[M.sendDate] || '');
        }

        /** [message]'s mark, or null when it has none or none this app can read: it is an ordinary message then. */
        function noteOf(message) {
            const mark = markOf(message);
            if (mark === null || (mark.from !== 'user' && mark.from !== 'character')) return null;
            if (mark.path !== undefined && !(V.ownFile.test(mark.path) && isWave(mark.wave) && isLength(mark.seconds))) return null;
            return mark.from === 'user' || isEmpty(message) || readAloud(message[M.text]) ? mark : null;
        }

        function isEmpty(message) {
            return String(message[M.text] || '').trim() === '';
        }

        /**
         * Marks [holder], a message or one of its swipes, with [mark]; null takes the mark away. Everything else in it stays.
         * [text]: the text a character's mark is for; left out while that is still being written.
         */
        function setMark(holder, mark, text) {
            if (!isObject(holder)) return;
            const own = Object.assign({}, ownPart(holder));
            if (mark) own.voice = Object.assign({}, mark, mark.from === 'character' && text !== undefined ? { of: { date: dateOf(holder), text: printOf(text) } } : null);
            else delete own.voice;
            // A new object: a swipe may share the old one.
            holder[M.extra] = Object.assign({}, holder[M.extra]);
            if (Object.keys(own).length > 0) holder[M.extra][S.scene.ownExtra] = own;
            else delete holder[M.extra][S.scene.ownExtra];
        }

        /** The marks on [message] and its swipes, also those that don't count anymore: their files are there still. */
        function marksOf(message) {
            return message ? [message].concat(message[M.swipeInfo] || []).map(savedMark).filter(Boolean) : [];
        }

        /** Whether [about] tells what a mark needs of its audio. */
        function isAbout(about) {
            return isObject(about) && isLength(about.seconds) && isWave(about.wave);
        }

        /** The mark that names [clip]'s file. */
        function markFor(clip) {
            const mark = { v: MARK_VERSION, from: clip.from, path: clip.path, seconds: clip.seconds, wave: clip.wave.slice() };
            return clip.from === 'user' ? mark : Object.assign(mark, { by: clip.by });
        }

        /** The mark of a character's note without audio; [spoken]: its text with the marks that were taken out, or null. */
        function plainMark(spoken) {
            return withSpoken({ v: MARK_VERSION, from: 'character' }, spoken);
        }

        function withSpoken(mark, spoken) {
            return spoken ? Object.assign(mark, { spoken: spoken }) : mark;
        }

        /** [mark], for the text [message] has now: when it was asked for with marks and came without, that stays known. */
        function keepBare(mark, message) {
            return isBare(message) ? Object.assign(mark, { bare: true }) : mark;
        }

        /** [message] is a character's note that was asked for with marks and came without any. */
        function isBare(message) {
            const mark = markOf(message);
            return mark !== null && mark.from === 'character' && mark.bare === true;
        }

        /** What [holder], a message or one of its swipes with the text [text], says with its marks. Null without any, or once the text is another one. */
        function spokenOf(holder, text) {
            const mark = savedMark(holder);
            const spoken = mark && mark.from === 'character' ? mark.spoken : null;
            return typeof spoken === 'string' && spoken !== text && words.withoutMarks(spoken) === text ? spoken : null;
        }

        function shownSwipe(message) {
            return Number(message[M.swipeId] || 0);
        }

        /** Marks [message] and the swipe it shows, for the text it has. */
        function setShownMark(message, mark) {
            setMark(message, mark, message[M.text]);
            const infos = message[M.swipeInfo];
            if (Array.isArray(infos)) setMark(infos[shownSwipe(message)], mark, message[M.text]);
        }

        /**
         * A reply that was asked for as a voice note is there: marks it and its swipes from [first] on, those with words.
         * With a voice that can act, the marks for it go out of their texts before SillyTavern saves them.
         */
        function markReply(message, first) {
            noteReply(message);
            const infos = Array.isArray(message[M.swipeInfo]) ? message[M.swipeInfo] : [];
            const texts = Array.isArray(message[M.swipes]) ? message[M.swipes] : [];
            for (let i = first; i < infos.length; i++) {
                if (i === shownSwipe(message)) continue;
                const reply = replyFrom(infos[i], texts[i]);
                setMark(infos[i], reply.mark, reply.text);
                if (reply.text !== texts[i]) texts[i] = reply.text;
            }
        }

        /**
         * What becomes of a reply with the text [written], which [holder] has: `{ text, mark }`. [raw]: the same with marks that
         * were taken out before. When marks can't be taken out, the text stays as written.
         */
        function replyFrom(holder, written, raw = written) {
            // An empty one stays a voice note: it says so, and another try is one again.
            if (!String(written || '').trim()) return { text: written, mark: plainMark() };
            if (!readAloud(written)) return { text: written, mark: null };
            // Told of twice: they are out already.
            const known = raw === written ? spokenOf(holder, written) : null;
            const isAsWritten = known !== null || (raw === written && !hasAskedForMarks && services.acting() === null);
            const text = isAsWritten ? undefined : safely(function () { return words.withoutMarks(raw); });
            const isChanged = typeof text === 'string' && text !== raw;
            const mark = plainMark(known || (isChanged ? raw : null));
            // Brackets that are still there may be a mark of a kind this app doesn't know.
            if (hasAskedForMarks && !mark.spoken && raw.indexOf('[') < 0) mark.bare = true;
            return { text: isChanged ? text : written, mark: mark };
        }

        /** Gives the reply [message] its mark and its text without marks, in the swipe it shows too, and draws it. [raw]: see [replyFrom]. */
        function noteReply(message, raw) {
            const reply = replyFrom(message, message[M.text], raw);
            const isChanged = message[M.text] !== reply.text;
            message[M.text] = reply.text;
            setShownMark(message, reply.mark);
            if (!isChanged) return;
            if (Array.isArray(message[M.swipes]) && shownSwipe(message) < message[M.swipes].length) message[M.swipes][shownSwipe(message)] = reply.text;
            const id = messages().indexOf(message);
            if (id >= 0) redraw(id, message);
        }

        /** [message]'s text isn't what its audio says anymore: the audio goes, and Play makes it anew. */
        function dropAudio(message) {
            const mark = savedMark(message);
            if (mark === null || mark.from !== 'character') return;
            setShownMark(message, readAloud(message[M.text]) ? plainMark(spokenOf(message, message[M.text])) : null);
            if (!mark.path) return;
            const old = Array.from(clips.entries()).find(function (entry) { return entry[1].path === mark.path; });
            if (old) dropClip(old[0]);
            deleteUnnamed(message, mark.path);
        }

        /** Deletes the audio file [path], which [message] had, unless one of its swipes still names it. */
        function deleteUnnamed(message, path) {
            if (!marksOf(message).some(function (mark) { return mark.path === path; })) deleteFile(path);
        }

        /** What tells one voice note from another, also after the chat was read again. Another text is another note. */
        function keyOf(message) {
            return [message[M.sendDate], shownSwipe(message), message[M.text]].join('\n');
        }

        /** A note of the user's gets another text: `{ message, key }`, or null. */
        let moving = null;

        /** Runs [change], which gives the user's voice note [message] another text; what is shown, played or kept of it goes along. */
        async function moveNote(message, change) {
            const mine = moving = { message: message, key: keyOf(message) };
            try {
                await change();
            } finally {
                followNote();
                if (moving === mine) moving = null;
                draw();
            }
        }

        function followNote() {
            const from = moving ? moving.key : null;
            const to = moving ? keyOf(moving.message) : null;
            if (from === to) return;
            moving.key = to;
            cancelJob(from);
            if (open.delete(from)) open.add(to);
            [problems, clips].forEach(function (map) {
                if (!map.has(from)) return;
                map.set(to, map.get(from));
                map.delete(from);
            });
            if (player && player.key === from) player.key = to;
            if (wanted === from) wanted = to;
        }

        function find(key) {
            return messages().find(function (message) { return !!message && keyOf(message) === key && noteOf(message) !== null; }) || null;
        }

        // ---- While one is written

        /**
         * The latest message is a character's voice note, so another reply in its place is one too. Its words
         * don't count: when a swipe starts, SillyTavern has taken them away already.
         */
        function isLatestVoiceNote() {
            const latest = messages().slice(-1)[0];
            const mark = latest && !latest[M.isUser] ? markOf(latest) : null;
            return mark !== null && mark.from === 'character';
        }

        /** [message] is a voice note of the user's. */
        function isFromUser(message) {
            const mark = message && message[M.isUser] ? markOf(message) : null;
            return mark !== null && mark.from === 'user';
        }

        /** [message] is a voice note of the character's. */
        function isFromCharacter(message) {
            const note = message && !message[M.isUser] ? noteOf(message) : null;
            return note !== null && note.from === 'character';
        }

        /**
         * A request of [type] writes a voice note because of the chat: in one's place, or in answer to the user's for a
         * character who answers in voice. Without character voices another reply is ordinary text; what Continue adds still belongs to the voice note.
         */
        function isNext(type) {
            if (type === TYPES.regenerate && isFromUser(messages().slice(-1)[0])) {
                const here = kit.openChat();
                return !!here && answersInVoice(here.characterId);
            }
            if (!isLatestVoiceNote()) return false;
            return type === TYPES.continue || (isSetUp() && [TYPES.swipe, TYPES.regenerate].indexOf(type) >= 0);
        }

        /** A tap asked for one: it will be message [index]. [endNote] ends it. */
        function beginNote(index) {
            writing = { type: TYPES.normal, index: index };
        }

        /** Message [id] is that reply, or a first part of it when the model uses a tool in between. */
        function takeNote(id) {
            markReply(messages()[id], 0);
            if (writing) writing.index = messages().length;
            draw();
        }

        function endNote() {
            writing = null;
            draw();
        }

        function onRequestStarted(type, options, dryRun) {
            if (dryRun || type === TYPES.quiet) return;
            safely(function () {
                // One that a tap asked for is told of by scene.js. The user's own message may still have to come before it.
                if (type === TYPES.normal && writing && writing.type === TYPES.normal && writing.index <= messages().length + 1) return;
                writing = null;
                const latest = messages().length - 1;
                const message = messages()[latest];
                if (!isNext(type)) {
                    // SillyTavern begins a swipe with what the one before it had: this one is text.
                    if (type === TYPES.swipe && isLatestVoiceNote()) {
                        setMark(message, null);
                        draw();
                    }
                    return;
                }
                // It sends no note of its own.
                if (type === TYPES.continue) hasAskedForMarks = false;
                // After the user's own note the reply is a new message.
                writing = {
                    type: type, index: isLatestVoiceNote() ? latest : latest + 1, swipe: shownSwipe(message), text: message[M.text],
                    spoken: spokenOf(message, message[M.text]), key: keyOf(message),
                };
                // SillyTavern begins a swipe with what the one before it had, its audio too.
                if (type === TYPES.swipe) setMark(message, plainMark());
                watchWriting(writing, 0);
                draw();
            });
        }

        /** Ends [mine] when SillyTavern is done with it and never told of its message: it failed, or its stream broke off. */
        function watchWriting(mine, quietTurns) {
            setTimeout(function () {
                if (writing !== mine) return;
                const isOver = safely(function () { return !kit.replyRunning(kit.context()); }) !== false;
                if (isOver && quietTurns > 0) safely(function () { finishWriting(mine); });
                else watchWriting(mine, isOver ? quietTurns + 1 : 0);
            }, POLL_MS);
        }

        function onReplyDrawn(id) {
            if (writing && writing.type !== TYPES.normal && Number(id) === writing.index) {
                safely(function () { finishWriting(writing); });
            }
            keepAll();
        }

        function finishWriting(mine) {
            writing = null;
            const message = messages()[mine.index];
            if (message && !message[M.isUser] && mine.index === messages().length - 1) {
                if (mine.type === TYPES.continue) {
                    if (message[M.text] !== mine.text) takeContinued(message, mine);
                } else if (mine.type === TYPES.regenerate) {
                    // One that never started leaves the reply that is there.
                    if (keyOf(message) !== mine.key) markReply(message, 0);
                } else if (shownSwipe(message) === mine.swipe) {
                    // One that failed shows the swipe before it again, with its own mark.
                    markReply(message, mine.swipe);
                }
            }
            draw();
        }

        /** Continue added something to the voice note [message]: its audio goes, and its marks stay with the new ones. */
        function takeContinued(message, mine) {
            const text = message[M.text];
            const raw = mine.spoken && text.indexOf(mine.text) === 0 ? mine.spoken + text.slice(mine.text.length) : text;
            dropAudio(message);
            noteReply(message, raw);
        }

        function isWritten(id, message) {
            if (!writing || !message || message[M.isUser] || message[M.isSystem] || id < writing.index || id !== messages().length - 1) return false;
            return writing.type !== TYPES.swipe || shownSwipe(message) === writing.swipe;
        }

        /** The user changed message [id]'s text. SillyTavern saves the chat right after this. */
        function onEdited(id) {
            safely(function () {
                const message = messages()[Number(id)];
                followNote();
                // One that is an ordinary message by now stays one.
                if (markOf(message)) dropAudio(message);
                draw();
            });
        }

        // ---- Playing

        function mayPlay() {
            return kit.appInForeground() && document.body.classList.contains(S.cleanClass) && isSameChat(kit.openChat(), chat);
        }

        function play(key, clip) {
            stopPlaying();
            if (!mayPlay()) return;
            const mine = { key: key, audio: new Audio(clip.url), isPaused: false };
            const fail = function () {
                if (player !== mine) return;
                stopPlaying();
                forgetAudio(key);
            };
            player = mine;
            mine.audio.onended = function () { if (player === mine) stopPlaying(); };
            // Not our doing: the phone gave the sound to another app. It must not go on by itself afterwards.
            mine.audio.onpause = function () { if (player === mine && !mine.isPaused && !mine.audio.ended) stopPlaying(); };
            mine.audio.onerror = fail;
            mine.audio.ontimeupdate = function () { if (player === mine) draw(); };
            startAudio(mine, fail);
        }

        function startAudio(mine, fail) {
            mine.isPaused = false;
            Promise.resolve(mine.audio.play()).catch(function (e) { if (!e || e.name !== 'AbortError') fail(); });
            draw();
        }

        function pauseOrGoOn() {
            const mine = player;
            if (mine.isPaused) {
                startAudio(mine, function () { if (player === mine) stopPlaying(); });
                return;
            }
            mine.isPaused = true;
            mine.audio.pause();
            draw();
        }

        function stopPlaying() {
            const mine = player;
            player = null;
            if (!mine) return;
            mine.audio.pause();
            // Gives the sound back to whoever had it.
            mine.audio.removeAttribute('src');
            mine.audio.load();
            draw();
        }

        /** Nothing plays or starts to play from now on until the next tap; audio being made is still kept. */
        function quiet() {
            wanted = null;
            stopPlaying();
        }

        /** A note's audio can't be played, whatever its file says: it has to be made again. */
        function forgetAudio(key) {
            const message = find(key);
            const isOwn = !message || noteOf(message).from === 'user';
            const clip = clips.get(key);
            if (clip && !clip.isKept) dropUnkept(key, clip);
            else dropClip(key);
            if (message && !isOwn) setShownMark(message, keepBare(plainMark(spokenOf(message, message[M.text])), message));
            fail(key, isOwn ? GONE : FAILED);
        }

        function fail(key, problem) {
            problems.set(key, problem);
            draw();
        }

        /** The problem to show for [e]. Its own words are never shown: they may be the service's. */
        function problemOf(e) {
            const isKnown = !!e && Object.keys(REASONS).indexOf(e.why) >= 0 && e.service in SERVICE_NAMES;
            return isKnown ? { why: e.why, service: e.service } : FAILED;
        }

        /** Character voices can help with [problem]. */
        function canSetUp(problem) {
            return !!problem && problem.why in REASONS;
        }

        function textOf(problem) {
            return canSetUp(problem) ? REASONS[problem.why](SERVICE_NAMES[problem.service], problem.service) : TEXTS[problem.why];
        }

        /** Check setup or Add a key under note [key]: the app opens Character voices. Nothing else goes on by itself. */
        function tapSetUp(key) {
            const problem = problems.get(key);
            if (canSetUp(problem)) kit.post('voiceSetUpTapped', { action: problem.why === 'noKey' ? 'key' : 'check' });
        }

        // ---- A tap on Play

        function tapPlay(key) {
            const message = find(key);
            if (!message) return;
            if (isEmpty(message)) {
                askAgain(message);
                return;
            }
            if (jobs.has(key)) {
                cancelJob(key);
                draw();
                return;
            }
            if (player && player.key === key) {
                pauseOrGoOn();
                return;
            }
            stopPlaying();
            problems.delete(key);
            wanted = key;
            const clip = clips.get(key);
            const note = noteOf(message);
            if (clip) {
                play(key, clip);
                keep(key);
            } else if (note.path) {
                startJob(key, function (job) { return fetchClip(job, key, note); });
            } else if (note.from === 'user') {
                fail(key, GONE);
            } else {
                startJob(key, function (job) { return makeClip(job, key, textFor(message)); });
            }
        }

        /** Try again on an empty voice note, the chat's latest message: the same as Regenerate under it, which keeps this one as a swipe. */
        function askAgain(message) {
            const id = messages().length - 1;
            if (message !== messages()[id] || kit.replyRunning(kit.context())) return;
            kit.post('latestActionTapped', { messageId: id, sendDate: String(message[M.sendDate] || ''), action: 'regenerate' });
        }

        /** What the voice in use is given to read for the character's note [message], with the marks it can do. */
        function textFor(message) {
            const acting = services.acting();
            const text = message[M.text];
            return readAloud(spokenOf(message, text) || text, acting && Object.assign({ name: message[M.name] }, acting));
        }

        /** Runs [work] as the one job of note [key]. It puts the clip in [clips] and returns true, or the problem to show ([problems]). */
        function startJob(key, work) {
            const job = { requestId: null, isCancelled: false, controller: new AbortController() };
            jobs.set(key, job);
            draw();
            work(job).catch(function (e) {
                if (!job.isCancelled) kit.postError('Voice note audio failed: ' + (e && e.name));
                return problemOf(e);
            }).then(function (result) {
                if (job.isCancelled) return;
                jobs.delete(key);
                if (result !== true) {
                    fail(key, result);
                    return;
                }
                if (wanted === key && find(key)) play(key, clips.get(key));
                draw();
                keep(key);
            });
        }

        function cancelJob(key) {
            const job = jobs.get(key);
            jobs.delete(key);
            if (wanted === key) wanted = null;
            if (!job) return;
            job.isCancelled = true;
            job.controller.abort();
            const request = requests.get(job.requestId);
            if (!request) return;
            kit.post('voiceCancel', { requestId: job.requestId });
            request.end(null);
        }

        /** [fetch] that gives up after [ms], the body included, or with [controller]. */
        async function withLimit(controller, step, ms = FILE_LIMIT_MS) {
            const timer = setTimeout(function () { controller.abort(); }, ms);
            try {
                return await step(controller.signal);
            } finally {
                clearTimeout(timer);
            }
        }

        function putClip(key, clip) {
            dropClip(key);
            clips.set(key, Object.assign({ url: URL.createObjectURL(clip.blob), isMarked: false, isKept: false, isKeeping: false, isSaving: false }, clip));
        }

        function dropClip(key) {
            const clip = clips.get(key);
            if (!clip) return;
            clips.delete(key);
            // Its save is of no use anymore, and could be waited for a long time.
            if (clip.nextSave) clip.nextSave.stop();
            URL.revokeObjectURL(clip.url);
        }

        async function fetchClip(job, key, note) {
            const url = '/' + note.path.replace(/^\/+/, '');
            const blob = await withLimit(job.controller, async function (signal) {
                const response = await fetch(url, { signal: signal });
                if (response.status === 404) return null;
                if (!response.ok) throw new Error('Not fetched');
                return response.blob();
            }, FILE_LIMIT_MS + note.seconds * bytesPerSecond(note.path) / SLOWEST_BYTES_PER_MS);
            if (job.isCancelled) return false;
            if (blob === null) {
                jobs.delete(key);
                forgetAudio(key);
                return problems.get(key);
            }
            putClip(key, { from: note.from, blob: blob, seconds: note.seconds, wave: note.wave, by: note.by, path: note.path, isKept: true });
            return true;
        }

        async function makeClip(job, key, text) {
            const maker = service();
            if (maker === NO_SERVICE || !text) return FAILED;
            const work = function () { return makeWith(maker, job, key, text); };
            return maker === PHONE ? work() : kit.whileAsking(work);
        }

        async function makeWith(maker, job, key, text) {
            const made = await (maker === PHONE ? askApp(job, text) : services.make(text, chat.characterId, job.controller));
            if (job.isCancelled) return false;
            if (!made) return FAILED;
            let path = null;
            try {
                path = await upload(made.blob);
            } catch (e) {
                // It still plays from memory, and is saved with the next chance.
                if (!job.isCancelled) kit.postError('Voice note not uploaded: ' + (e && e.name));
            }
            if (job.isCancelled) {
                deleteFile(path);
                return false;
            }
            putClip(key, Object.assign({ from: 'character', path: path }, made));
            return true;
        }

        // ---- The app makes the audio

        /** Has the app read [text] in the open character's voice: `{ blob, seconds, wave, by }`, or null when it couldn't. */
        function askApp(job, text) {
            const id = job.requestId = 'voice-' + randomName();
            return new Promise(function (resolve) {
                const timer = setTimeout(function () {
                    kit.post('voiceCancel', { requestId: id });
                    end(null);
                }, MAKE_LIMIT_MS);
                function end(result) {
                    clearTimeout(timer);
                    requests.delete(id);
                    resolve(result);
                }
                requests.set(id, { pieces: [], end: end });
                kit.post('voiceMake', { requestId: id, characterId: chat.characterId, text: text });
            });
        }

        /** Adds piece number [index] (from 0) of the audio, Base64-encoded. True once it is kept; false when it isn't wanted anymore. */
        function voiceAudioPiece(requestId, index, base64) {
            const request = requests.get(requestId);
            if (!request || index !== request.pieces.length) return false;
            const bytes = bytesOf(base64);
            if (bytes) request.pieces.push(bytes);
            else request.end(null);
            return bytes !== null;
        }

        /** What [base64] stands for; null when it isn't any. */
        function bytesOf(base64) {
            try {
                return Uint8Array.from(atob(base64), function (c) { return c.charCodeAt(0); });
            } catch (e) {
                return null;
            }
        }

        /** The audio is complete, [about] it: `{ seconds, wave, by }`; or null, the app couldn't make it. */
        function voiceAudioDone(requestId, about) {
            const request = requests.get(requestId);
            if (!request) return;
            request.end(request.pieces.length > 0 && isAbout(about) ? {
                blob: new Blob(request.pieces, { type: V.audioType }), seconds: about.seconds, wave: about.wave, by: String(about.by),
            } : null);
        }

        // ---- Its file

        function randomName() {
            const letters = 'abcdefghijklmnopqrstuvwxyz0123456789';
            return Array.from(crypto.getRandomValues(new Uint8Array(8)), function (n) { return letters[n % letters.length]; }).join('');
        }

        /**
         * Saves [blob] in SillyTavern under a new name; its path. Throws when it can't, after [limit], or once [controller]
         * is aborted; what SillyTavern may have of it by then is deleted.
         */
        async function upload(blob, controller = new AbortController(), limit = FILE_LIMIT_MS + blob.size / SLOWEST_BYTES_PER_MS) {
            const name = V.fileStart + Date.now() + '-' + randomName() + (V.fileEnds[blob.type] || V.fileEnds[V.audioType]);
            const data = await window.__ttBase64Of(blob);
            const saving = withLimit(controller, async function (signal) {
                const response = await kit.postJson(kit.context(), V.uploadPath, { [V.fileName]: name, [V.fileData]: data }, signal);
                if (!response.ok) throw new Error('Not uploaded');
                const path = (await response.json())[V.filePath];
                if (!V.ownFile.test(path)) throw new Error('Unknown path');
                return path;
            }, limit);
            return saving.catch(function (e) {
                // SillyTavern may have it all the same; the next try has another name.
                deleteFile(V.folder + name);
                throw e;
            });
        }

        /** Deletes one of our files; nothing to do without a [path]. A failure only leaves the file behind. */
        function deleteFile(path) {
            if (!V.ownFile.test(path)) return;
            withLimit(new AbortController(), function (signal) {
                return kit.postJson(kit.context(), V.deletePath, { [V.filePath]: path }, signal);
            }).then(function (response) {
                if (!response.ok && response.status !== 404) kit.postError('Voice note file not deleted: ' + response.status);
            }).catch(function (e) { kit.postError('Voice note file not deleted: ' + (e && e.name)); });
        }

        // ---- Keeping it in the chat

        /**
         * Writes clip [key] into its message's mark; false when that message isn't there. Only right before the
         * chat is saved: from then on the saved chat may name the file, so leaving the chat doesn't delete it.
         */
        function markClip(key) {
            const clip = clips.get(key);
            const message = clip && clip.path && !kit.chatIncomplete() ? messageOf(key, clip) : null;
            if (!message) return false;
            clip.isMarked = true;
            const note = noteOf(message);
            if (!note || note.path !== clip.path) {
                const old = savedMark(message);
                setShownMark(message, keepBare(withSpoken(markFor(clip), spokenOf(message, message[M.text])), message));
                // The audio of the text it had before.
                if (old && old.path && old.path !== clip.path) deleteUnnamed(message, old.path);
                draw();
            }
            return true;
        }

        /** [clip]'s message. One of the user's comes back without its mark when the chat is read again before the mark was saved. */
        function messageOf(key, clip) {
            if (clip.from !== 'user') return find(key);
            return messages().find(function (message) { return !!message && message[M.isUser] && keyOf(message) === key; }) || null;
        }

        /** The user's voice note is in the chat as [message], not drawn yet: it gets its mark. */
        function takeOwn(message, about) {
            const clip = Object.assign({ from: 'user' }, about);
            setShownMark(message, markFor(clip));
            // SillyTavern's next save, of the message or else of the reply, has the mark, if it comes and works.
            clip.nextSave = kit.watchUpload(S.api.chatSaves[0], REPLY_WATCH_MS);
            putClip(keyOf(message), Object.assign(clip, { isMarked: true, isAwaited: true }));
        }

        /**
         * The reply to the user's voice note [path] is over. If nothing saved the mark, the page saves the chat itself. A
         * reply is no proof of a save: one that broke off stays in the page without one.
         */
        async function keepOwn(path) {
            const entry = Array.from(clips.entries()).find(function (one) { return one[1].path === path; });
            if (!entry) return;
            const clip = entry[1];
            // Held like a save: a chat opened before this is known would lose the mark.
            clip.isKept = clip.nextSave !== null && await kit.asChatSave(clip.nextSave.uploaded);
            clip.isAwaited = false;
            keep(entry[0]);
        }

        /** Tries again to keep what isn't kept yet: a save that failed or was given up. */
        function keepAll() {
            Array.from(clips.keys()).forEach(keep);
        }

        /**
         * Saves clip [key] for good: its file if it has none yet, the mark, then the chat, once nothing else is
         * being written. When that fails, the next reply or tap in this chat tries again. When the chat was
         * closed before that, the file is deleted.
         */
        async function keep(key) {
            const clip = clips.get(key);
            if (!clip || clip.isKept || clip.isKeeping || clip.isAwaited) return;
            const isHere = function () { return clips.get(key) === clip; };
            clip.isKeeping = true;
            try {
                if (!clip.path) clip.path = await upload(clip.blob);
                if (!await whenFree(isHere)) return;
                if (!markClip(key)) {
                    // Deleted, edited or swiped away.
                    if (messages().length > 0 && !isStillThere(key)) dropUnkept(key, clip);
                    return;
                }
                clip.isSaving = true;
                kit.noteChatWrite();
                clip.isKept = await window.__ttSaveChat(kit, Date.now() + SAVE_LIMIT_MS);
            } catch (e) {
                kit.postError('Voice note not kept: ' + (e && e.name));
            } finally {
                clip.isKeeping = false;
                clip.isSaving = false;
                if (!isHere() && !clip.isMarked) deleteFile(clip.path);
            }
        }

        /** The note is in the chat, but maybe as a swipe that isn't shown. */
        function isStillThere(key) {
            const parts = key.split('\n');
            const text = parts.slice(2).join('\n');
            return messages().some(function (message) {
                const swipes = message ? message[M.swipes] : null;
                return !!message && (message[M.text] === text || (Array.isArray(swipes) && swipes.indexOf(text) >= 0));
            });
        }

        function dropUnkept(key, clip) {
            if (player && player.key === key) stopPlaying();
            dropClip(key);
            // Its `keep` deletes the file at its end; without one running, here.
            if (!clip.isKeeping && !clip.isMarked) deleteFile(clip.path);
        }

        /** Nothing is written in the open chat, by SillyTavern or a reply. [script]: SillyTavern's script.js. */
        function isFree(script) {
            return !kit.replyRunning(kit.context()) && !kit.chatLoading() && !kit.chatIncomplete() && !script[S.isChatSaving];
        }

        /** True once a save of the open chat can't come between anything else; false when [isWanted] says no before that, or it takes too long. */
        async function whenFree(isWanted) {
            const script = await kit.scriptModule();
            const until = Date.now() + FREE_LIMIT_MS;
            while (isWanted() && Date.now() < until) {
                if (isFree(script)) return true;
                await new Promise(function (resolve) { setTimeout(resolve, POLL_MS); });
            }
            return false;
        }

        // ---- The open chat

        function onChatChanged() {
            const now = kit.openChat();
            if (!isSameChat(now, chat)) safely(leaveChat);
            chat = now;
            open.clear();
            safely(draw);
            // Read again: a mark that wasn't saved yet is gone from the page.
            keepAll();
        }

        function leaveChat() {
            quiet();
            Array.from(jobs.keys()).forEach(cancelJob);
            Array.from(clips.entries()).forEach(function (entry) {
                if (entry[1].isKept) dropClip(entry[0]);
                else dropUnkept(entry[0], entry[1]);
            });
            problems.clear();
            writing = null;
        }

        function onReady(ctx) {
            if (!isListening) {
                isListening = true;
                const events = ctx[S.context.eventSource];
                const names = ctx[S.context.eventTypes];
                events.on(names[S.events.generationStarted], onRequestStarted);
                events.on(names[S.events.characterMessageRendered], onReplyDrawn);
                events.on(names[S.events.chatChanged], onChatChanged);
                events.on(names[V.edited], onEdited);
                events.on(names[S.events.messageSent], function (id) { safely(function () { own.onMessageSent(id); }); });
            }
            onChatChanged();
            report();
            services.onReady(ctx);
        }

        // ---- Its look

        function el(tag, className, parent) {
            const element = document.createElement(tag);
            element.className = className;
            if (parent) parent.appendChild(element);
            return element;
        }

        function button(className, parent, onTap) {
            const element = el('button', className, parent);
            element.type = 'button';
            element.addEventListener('click', function () { safely(onTap); });
            return element;
        }

        /** Sets what differs only, so a screen reader's focus stays and nothing is drawn twice. */
        function change(element, name, value) {
            if (element.getAttribute(name) !== value) element.setAttribute(name, value);
        }

        function setTextOf(element, text) {
            if (element.textContent !== text) element.textContent = text;
        }

        function setIcon(element, name) {
            if (element.ttIcon === name) return;
            element.ttIcon = name;
            element.innerHTML = ICONS[name];
        }

        /** The parts of a voice note's row in [card], made at the first need. */
        function rowOf(card) {
            if (card.ttVoice) return card.ttVoice;
            const text = card.querySelector(V.messageText);
            const row = el('div', 'tt-voice');
            const parts = { row: row, key: null, text: text };
            parts.play = button('tt-voice-play', row, function () { tapPlay(parts.key); });
            parts.wave = el('div', 'tt-voice-wave', row);
            parts.bars = Array.from({ length: WAVE_BARS }, function () { return el('span', '', parts.wave); });
            parts.label = el('span', 'tt-voice-label', row);
            parts.label.setAttribute('role', 'status');
            parts.time = el('span', 'tt-voice-time', row);
            parts.arrow = button('tt-voice-arrow', row, function () { toggleText(parts.key); });
            setIcon(parts.arrow, 'arrow');
            parts.dots = el('div', 'tt-voice-dots');
            for (let i = 0; i < 3; i++) el('span', '', parts.dots);
            parts.none = el('div', 'tt-voice-none');
            parts.problem = el('div', 'tt-voice-problem');
            setIcon(el('span', 'tt-voice-problem-icon', parts.problem), 'problem');
            parts.reason = el('span', '', parts.problem);
            parts.help = el('div', 'tt-voice-help');
            parts.again = button('tt-voice-again', parts.help, function () { tapPlay(parts.key); });
            parts.again.textContent = 'Try again';
            parts.setUp = button('tt-voice-set-up', parts.help, function () { tapSetUp(parts.key); });
            text.before(row, parts.dots);
            parts.redo = el('div', 'tt-voice-redo');
            parts.fix = button('tt-voice-fix', parts.redo, function () { tapRedo('fix', parts.key); });
            parts.fix.textContent = 'Fix the text';
            parts.record = button('tt-voice-record', parts.redo, function () { tapRedo('again', parts.key); });
            parts.record.textContent = 'Record again';
            text.after(parts.none, parts.problem, parts.help, parts.redo);
            card.ttVoice = parts;
            return parts;
        }

        function toggleText(key) {
            if (!open.delete(key)) open.add(key);
            draw();
        }

        /** Fix the text or Record again under note [key]: the app asks for the rest. */
        function tapRedo(action, key) {
            const message = find(key);
            if (message) fixing.tap(action, message);
        }

        function lengthText(seconds) {
            const whole = Math.max(1, Math.round(seconds));
            return Math.floor(whole / 60) + ':' + String(whole % 60).padStart(2, '0');
        }

        /** [seconds] as TalkBack reads the estimate. */
        function aboutText(seconds) {
            const whole = Math.max(1, Math.round(seconds));
            const part = function (n, name) { return n === 0 ? [] : [n + ' ' + name + (n === 1 ? '' : 's')]; };
            return 'About ' + part(Math.floor(whole / 60), 'minute').concat(part(whole % 60, 'second')).join(' ');
        }

        /** The time of a note: its length, or for a character's without audio about how long it will be. */
        function drawTime(time, about, note, message) {
            const estimate = !about.seconds && note.from === 'character' ? words.secondsFor(message[M.text]) : null;
            setTextOf(time, about.seconds ? lengthText(about.seconds) : estimate ? '~' + lengthText(estimate) : '');
            if (estimate) {
                change(time, 'role', 'img');
                change(time, 'aria-label', aboutText(estimate));
            } else if (time.getAttribute('role')) {
                time.removeAttribute('role');
                time.removeAttribute('aria-label');
            }
        }

        /** Draws every message with a mark as a voice note, and takes the look off the others. */
        function draw() {
            const list = messages();
            // Edited, deleted or swiped away. An empty chat is only being read again.
            if (player && list.length > 0 && !find(player.key)) stopPlaying();
            document.querySelectorAll(S.dom.chat + ' ' + S.chatScreen.message).forEach(function (element) {
                const id = Number(element.getAttribute(S.chatScreen.messageIdAttr));
                const message = list[id];
                const isBeingWritten = isWritten(id, message);
                const note = isBeingWritten ? null : noteOf(message);
                const card = element.querySelector(S.chatScreen.messageCard);
                const hasText = !!card && card.querySelector(V.messageText) !== null;
                element.classList.toggle(WRITING_CLASS, isBeingWritten && hasText);
                element.classList.toggle(NOTE_CLASS, note !== null && hasText);
                if (hasText && isBeingWritten) rowOf(card);
                if (hasText && note) drawNote(element, rowOf(card), message, note, id);
            });
        }

        function drawNote(element, row, message, note, id) {
            const key = row.key = keyOf(message);
            const isWithoutWords = note.from === 'character' && isEmpty(message);
            const problem = isWithoutWords ? EMPTY : problems.get(key);
            const about = clips.get(key) || note;
            const isMaking = jobs.has(key);
            const isPlaying = player !== null && player.key === key;
            const isOpen = open.has(key) || problem !== undefined;
            element.classList.toggle(OPEN_CLASS, isOpen);
            change(row.row, 'data-state', isMaking ? 'making' : isWithoutWords ? 'wordless' : problem ? 'problem' : about.path || clips.has(key) ? 'ready' : 'empty');

            setIcon(row.play, isMaking ? 'making' : isPlaying && !player.isPaused ? 'pause' : 'play');
            change(row.play, 'aria-label', playLabel(message, isMaking, isPlaying && !player.isPaused));
            setTextOf(row.label, isMaking ? TEXTS.making : problem ? 'Voice note' : '');
            drawTime(row.time, about, note, message);
            change(row.arrow, 'aria-label', isOpen ? 'Hide text' : 'Show text');
            setTextOf(row.reason, problem ? textOf(problem) : '');
            row.help.hidden = !problem || problem === GONE || (isWithoutWords && id !== messages().length - 1);
            row.setUp.hidden = !canSetUp(problem);
            setTextOf(row.setUp, problem && problem.why === 'noKey' ? 'Add a key' : 'Check setup');
            row.problem.hidden = !problem;
            row.redo.hidden = !(isOpen && note.from === 'user');
            row.record.hidden = row.redo.hidden || fixing.replyTo(id) === undefined;
            drawEmotions(row, message, id, isOpen && !isWithoutWords && note.from === 'character');

            const played = isPlaying ? player.audio.currentTime / about.seconds * WAVE_BARS : 0;
            row.bars.forEach(function (bar, i) {
                const height = about.wave ? about.wave[i] : 0;
                if (bar.ttHeight !== height) bar.style.setProperty('--tt-bar', String(height / 100));
                bar.ttHeight = height;
                bar.classList.toggle('tt-played', i < played);
            });
        }

        /** Shows the marks of the character's note [message] in its text, or that it has none, when the user wants to see them and [isOpen]. */
        function drawEmotions(row, message, id, isOpen) {
            const extra = message[M.extra] || {};
            // Full SillyTavern shows the text as it is, and so does a translation.
            const isWanted = showsEmotions && isOpen && document.body.classList.contains(S.cleanClass) && !extra[V.displayText];
            const spoken = isWanted ? spokenOf(message, message[M.text]) : null;
            const shown = spoken ? words.withLabels(spoken, services.acting()) : null;
            const hasLabels = shown !== null && Object.keys(shown.labels).length > 0;
            row.none.hidden = !isWanted || hasLabels || !(spoken || isBare(message));
            setTextOf(row.none, row.none.hidden ? '' : spoken ? TEXTS.notForThisVoice : TEXTS.noEmotions);

            const isDrawn = row.text.querySelector('.' + EMOTION_CLASS) !== null;
            if (row.text.querySelector(S.chatScreen.editTextarea)) return;
            if (!hasLabels) {
                row.emotions = null;
                if (isDrawn) redraw(id, message);
            } else if (!row.emotions || row.emotions.text !== shown.text || (row.emotions.isDrawn && !isDrawn)) {
                redraw(id, Object.assign({}, message, { [M.extra]: Object.assign({}, extra, { [V.displayText]: shown.text }) }));
                // A text rule of the user's may have taken all of them out: that isn't tried again and again.
                row.emotions = { text: shown.text, isDrawn: putLabels(row.text, shown.labels) };
            }
        }

        /** Has SillyTavern draw the text of message [id] as [message] has it. */
        function redraw(id, message) {
            safely(function () { kit.context()[S.context.updateMessageBlock](id, message); });
        }

        /** Puts a label in the place of each stand-in in [element] that [labels] knows; false when there was none. */
        function putLabels(element, labels) {
            const texts = [];
            const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
            while (walker.nextNode()) texts.push(walker.currentNode);
            const isStandIn = function (part) { return Object.prototype.hasOwnProperty.call(labels, part); };
            return texts.filter(function (node) {
                const parts = node.data.split(/([\ue000-\uf8ff])/);
                if (!parts.some(isStandIn)) return false;
                node.replaceWith.apply(node, parts.filter(Boolean).map(function (part) {
                    if (!isStandIn(part)) return part;
                    const label = el('span', EMOTION_CLASS);
                    label.textContent = labels[part];
                    return label;
                }));
                return true;
            }).length > 0;
        }

        /** Whether a character's opened note shows the marks its text came with. The app sends it with every page load. */
        function setShowEmotions(isOn) {
            if (showsEmotions === (isOn === true)) return;
            showsEmotions = isOn === true;
            safely(function () { kit.keepReadingPlace(draw); });
        }

        function playLabel(message, isMaking, isPlaying) {
            if (isMaking) return 'Cancel';
            const whose = message[M.isUser] ? 'your' : String(message[M.name] || '') + "'s";
            return (isPlaying ? 'Pause ' : 'Play ') + whose + ' voice note';
        }

        return {
            actions: Object.assign({
                setVoiceService: setVoiceService,
                chooseServiceVoice: chooseServiceVoice,
                setAnswersInVoice: setAnswersInVoice,
                setShowEmotions: setShowEmotions,
                setTextService: setTextService,
                voiceAudioPiece: voiceAudioPiece,
                voiceAudioDone: voiceAudioDone,
                /** The user left Chat: nothing plays behind another screen. */
                stopVoiceNote: quiet,
            }, services.actions, own.actions, fixing.actions, hearing.actions),
            onReady: onReady,
            onDecorate: function () { safely(draw); },
            onFullSillyTavern: function () {
                safely(quiet);
                safely(draw);
            },
            onAppHidden: function () { safely(quiet); },
            beforeDelete: function (id) { return safely(function () { return own.beforeDelete(id); }); },
            writesChat: function () { return Array.from(clips.values()).some(function (clip) { return clip.isSaving; }); },
            /** For scene.js, whose path every voice note's request takes. */
            voiceNotes: {
                note: function () {
                    const acting = services.acting();
                    hasAskedForMarks = acting !== null;
                    const tone = !acting ? [] : [acting.directions ? '[' + set.textOf('tonePrompt') + ']' : SOUNDS_NOTE];
                    return ['[' + set.textOf('prompt') + ']'].concat(tone).join('\n');
                },
                isNext: isNext,
                isFromUser: isFromUser,
                isFromCharacter: isFromCharacter,
                begin: beginNote,
                take: takeNote,
                end: endNote,
            },
        };
    });
})();
