// TravelingTavern bridge part for Real time (Chat → ⋮ → Real time). Injected by the app before bridge.js,
// which calls the factory below once with its kit and adds the returned actions to window.__ttBridge.
// SillyTavern's names come only from window.__ttSelectors (st-selectors.js).
//
// While it is on for a character, every reply's request gets one short hidden note with the day and time, and
// with how long the user was away. The note is worked out anew for each request, only ever in this page's memory,
// and taken away once the request is complete. The switches are saved in the character's card. Nothing here
// starts a reply.
//
// Time prompts: the user can change what the model is told to do with the time (app-prompts.js, which comes
// before this one). The times themselves are always worked out here.
//
// The note, the times, the zone and the card's data are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /**
     * What the model is told to do with the time, and with the time the user was away. Only here, so a better
     * text in a later version reaches everyone who kept it. SillyTavern fills in the `{{char}}` and `{{user}}` macros.
     */
    const ORIGINAL_PROMPTS = {
        time: 'Let the hour, the day and the season shape what {{char}} is doing and how they feel, and mention the time only when it comes up naturally.',
        away: "{{char}}'s life went on in between.",
    };
    /** The shape of the saved setting. One with a higher number comes from a newer app and is never written over. */
    const VERSION = 1;
    const HOUR_MS = 3600000;
    /** A shorter time away isn't mentioned. */
    const MIN_AWAY_HOURS = 3;

    // ---- The note's text

    /** What a clock in [zone] shows at [now] (ms), in English. Throws for a zone the browser doesn't know. */
    function clockIn(zone, now) {
        const parts = {};
        new Intl.DateTimeFormat('en-US', {
            timeZone: zone, weekday: 'long', year: 'numeric', month: 'long', day: 'numeric',
            hour: 'numeric', minute: '2-digit', hourCycle: 'h23',
        }).formatToParts(new Date(now)).forEach(function (part) { parts[part.type] = part.value; });
        const hour = Number(parts.hour) % 24;
        return {
            weekday: parts.weekday,
            date: parts.weekday + ', ' + parts.month + ' ' + parts.day + ', ' + parts.year,
            hour: hour,
            time: (hour % 12 || 12) + ':' + parts.minute.padStart(2, '0') + ' ' + (hour < 12 ? 'AM' : 'PM'),
        };
    }

    /** [clockIn] for the character: the user's own clock when they have no zone or an unknown one. */
    function characterClock(characterZone, userZone, now) {
        if (!characterZone) return clockIn(userZone, now);
        try {
            return clockIn(characterZone, now);
        } catch (e) {
            return clockIn(userZone, now);
        }
    }

    function partOfDay(hour) {
        if (hour < 5) return 'the middle of the night';
        if (hour < 12) return 'morning';
        if (hour < 17) return 'afternoon';
        return hour < 21 ? 'evening' : 'night';
    }

    /** [ms] in words, from 3 hours on; null for less. */
    function inWords(ms) {
        const hours = Math.floor(ms / HOUR_MS);
        const days = Math.floor(hours / 24);
        if (!(hours >= MIN_AWAY_HOURS)) return null;
        if (days < 1) return 'about ' + hours + ' hours';
        if (days < 2) return 'about a day';
        if (days < 14) return 'about ' + days + ' days';
        if (days < 60) return 'about ' + Math.floor(days / 7) + ' weeks';
        if (days < 365) return 'about ' + Math.floor(days / 30) + ' months';
        return 'more than a year';
    }

    /**
     * How long the user was away before their newest message, in words, or null: the time since the message
     * before it. Hidden messages have no part in that time. The user must have written before, hidden or not,
     * since a greeting can be weeks old. [readTime] gives a message's time in ms, NaN when it can't be read.
     */
    function timeAway(messages, now, readTime) {
        const M = window.__ttSelectors.message;
        const isShown = function (message) { return !!message && !message[M.isSystem]; };
        let newest = messages.length - 1;
        while (newest >= 0 && !(isShown(messages[newest]) && messages[newest][M.isUser])) newest--;
        let before = newest - 1;
        while (before >= 0 && !isShown(messages[before])) before--;
        if (before < 0 || !messages.slice(0, newest).some(function (message) { return !!message && message[M.isUser]; })) return null;
        const from = readTime(messages[before]);
        const to = readTime(messages[newest]);
        return from <= now && to <= now ? inWords(to - from) : null;
    }

    /**
     * The whole note. [facts]: `now` (ms), `userZone`, `characterZone` (null: the user's), `messages` with
     * `readTime` (see [timeAway]), `noticesAway`, and the two prompts `timePrompt` and `awayPrompt`.
     */
    function buildNote(facts) {
        const theirs = characterClock(facts.characterZone, facts.userZone, facts.now);
        const yours = clockIn(facts.userZone, facts.now);
        const away = facts.noticesAway ? timeAway(facts.messages, facts.now, facts.readTime) : null;
        const parts = ['Real time for {{char}}: ' + theirs.date + ' at ' + theirs.time + ', ' + partOfDay(theirs.hour) + '.'];
        if (theirs.date !== yours.date || theirs.time !== yours.time) parts.push('For {{user}} it is ' + yours.weekday + ' ' + yours.time + '.');
        if (away) parts.push(away.charAt(0).toUpperCase() + away.slice(1) + " passed before {{user}}'s newest message.", facts.awayPrompt);
        parts.push(facts.timePrompt);
        return '[' + parts.join(' ') + ']';
    }

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const N = S.realTime;
        const T = N.types;

        /** After this long a change is no longer written: the app has given up on it by then. */
        const WRITE_LIMIT_MS = 14000;
        /** The sheet's read waits at most this long for a change being saved. */
        const READ_WAIT_MS = 5000;
        /** A background request that isn't complete by then has failed: SillyTavern doesn't say so. */
        const QUIET_LIMIT_MS = 60000;

        let isListening = false;
        /** A reply's request is being put together, so its note is needed until that is complete. */
        let isReplyStarting = false;
        /** That request writes the user's message, not the character's: it gets no note. */
        let isForUser = false;
        /** When each background request being put together started. No reply gets a note meanwhile. */
        let quietStarts = [];
        /** The prompts as they were when the latest reply's request started: that reply keeps them. */
        let texts = ORIGINAL_PROMPTS;
        /** The end of the last change: two never run at once. */
        let last = Promise.resolve();

        function isObject(value) {
            return !!value && typeof value === 'object' && !Array.isArray(value);
        }

        const prompts = window.__ttAppPrompts(kit, { key: 'realTime', originals: ORIGINAL_PROMPTS });

        // ---- The setting in the card

        /** What [card] has saved, as it is: undefined when nothing. */
        function savedIn(card) {
            return N.setting.reduce(function (value, key) { return isObject(value) ? value[key] : undefined; }, card);
        }

        function isNewer(saved) {
            return isObject(saved) && Number(saved.v) > VERSION;
        }

        /** [saved] as this version of the app understands it; off when it is missing, damaged or newer. */
        function settingFrom(saved) {
            const own = isObject(saved) && saved.v === VERSION ? saved : {};
            const text = function (value) { return typeof value === 'string' && value ? value : null; };
            return { v: VERSION, on: own.on === true, zone: text(own.zone), city: text(own.city), away: own.away !== false };
        }

        function isSame(a, b) {
            return Object.keys(a).every(function (key) { return a[key] === b[key]; });
        }

        // ---- The note in the page

        function setNote(ctx, text) {
            // A page where it was never on stays as it is.
            if (!text && !ctx[N.prompts][N.key]) return;
            ctx[N.setPrompt](N.key, text, N.inChat, N.depth, false, N.system);
        }

        /** The note for a request that starts now, or '' for none. */
        function noteNow(ctx) {
            if (isForUser || ctx[S.context.groupId]) return '';
            const card = ctx[S.context.characters][ctx[S.context.characterId]];
            const setting = settingFrom(savedIn(card));
            if (!setting.on) return '';
            return buildNote({
                now: Date.now(),
                userZone: new Intl.DateTimeFormat().resolvedOptions().timeZone,
                characterZone: setting.zone,
                // A picture that was made isn't somebody who wrote.
                messages: (ctx[S.context.chat] || []).filter(function (message) { return !kit.isPicture(message); }),
                readTime: function (message) { return ctx[N.readTime](message[S.message.sendDate]).valueOf(); },
                noticesAway: setting.away,
                timePrompt: texts.time,
                awayPrompt: texts.away,
            });
        }

        /** Never throws, so a reply is never held up: without a note when it can't be worked out. */
        function showNote() {
            try {
                setNote(kit.context(), noteNow(kit.context()));
            } catch (e) {
                // The kind only: the message could quote what was read.
                kit.postError('Real time note failed: ' + (e && e.name));
                clearNote();
            }
        }

        function clearNote() {
            try {
                setNote(kit.context(), '');
            } catch (e) {
                kit.postError('Real time note not cleared: ' + (e && e.name));
            }
        }

        /** The prompts as they are now; the app's own when they can't be read, so the note is still sent. */
        function currentTexts() {
            try {
                return { time: prompts.textOf('time'), away: prompts.textOf('away') };
            } catch (e) {
                kit.postError('Time prompts not read: ' + (e && e.name));
                return ORIGINAL_PROMPTS;
            }
        }

        /** A background request may still be on its way to being complete. */
        function isQuietRunning() {
            const now = Date.now();
            quietStarts = quietStarts.filter(function (start) { return start <= now && now - start < QUIET_LIMIT_MS; });
            return quietStarts.length > 0;
        }

        function onRequestStarted(type, options, dryRun) {
            if (dryRun) return;
            if (type === T.quiet) {
                quietStarts.push(Date.now());
                clearNote();
                return;
            }
            isReplyStarting = true;
            isForUser = type === T.impersonate;
            texts = currentTexts();
            if (isQuietRunning()) clearNote(); else showNote();
        }

        /** The user's new message is in the chat now, so the time away is known. Not every one starts a reply. */
        function onMessageSent() {
            if (isReplyStarting && !isQuietRunning()) showNote();
        }

        /**
         * A request is complete, and has its note if it gets one. SillyTavern doesn't say whose request it is:
         * while a reply's and a background one are put together at once, neither gets a note from then on.
         */
        function onRequestBuilt(data, dryRun) {
            if (dryRun) return;
            if (isReplyStarting) isReplyStarting = false; else quietStarts.shift();
            clearNote();
        }

        function onRequestOver() {
            isReplyStarting = false;
            quietStarts = [];
            clearNote();
        }

        function onReady(ctx) {
            if (isListening) return;
            isListening = true;
            const events = ctx[S.context.eventSource];
            const names = ctx[S.context.eventTypes];
            events.on(names[N.requestStarted], onRequestStarted);
            events.on(names[S.events.messageSent], onMessageSent);
            events.on(names[N.requestBuilt], onRequestBuilt);
            events.on(names[N.stopped], onRequestOver);
            events.on(names[S.events.chatChanged], onRequestOver);
        }

        // ---- The sheet

        /** What [card] says about the character, where a city or country could be named. */
        function aboutIn(card) {
            const C = S.character;
            return [C.description, C.personality, C.scenario].map(function (key) { return card[key]; })
                .filter(function (text) { return typeof text === 'string' && text; }).join('\n');
        }

        /**
         * Reads character [characterId]'s card, after a change being saved if that is over soon, and answers
         * `realTime` tagged [requestId] with its setting; `isNewer`: saved by a newer version of the app, so it shows as off.
         * [fresh]: from the server, and `about` has the card's text too. Else the page's own copy, which the note uses,
         * without asking the server unless the page has no whole copy.
         */
        function requestRealTime(requestId, characterId, fresh) {
            const answer = { requestId: requestId, characterId: characterId, ok: false };
            const limit = new Promise(function (resolve) { setTimeout(resolve, READ_WAIT_MS); });
            Promise.race([last, limit])
                .then(function () {
                    const own = fresh ? null : kit.cardInPage(kit.context(), characterId);
                    return own && own[S.character.shallow] !== true ? own : kit.rereadCard(kit.context(), characterId);
                })
                .then(function (card) {
                    if (!card) return;
                    const saved = savedIn(card);
                    const setting = settingFrom(saved);
                    Object.assign(answer, { ok: true, isNewer: isNewer(saved), on: setting.on, zone: setting.zone, city: setting.city, away: setting.away });
                    if (fresh) answer.about = aboutIn(card);
                })
                .catch(function (e) { kit.postError('Real time not read: ' + (e && e.name)); })
                .then(function () { kit.post('realTime', answer); });
        }

        /** Null once [change] is saved in the card, else why not: `busy`, `notFound`, `newer` or `failed`. [signal] ends the writes. */
        async function save(characterId, change, deadline, signal) {
            const ctx = kit.context();
            const refusal = function () {
                if (kit.replyRunning(kit.context())) return 'busy';
                return Date.now() >= deadline ? 'failed' : null;
            };
            if (refusal()) return refusal();
            const card = await kit.rereadCard(ctx, characterId);
            if (!card) return 'notFound';
            if (isNewer(savedIn(card))) return 'newer';
            const setting = settingFrom(Object.assign(settingFrom(savedIn(card)), change));
            if (refusal()) return refusal();
            // A card in the old format would lose its other fields without this.
            await kit.prepareCard(ctx, characterId, {}, signal);
            if (refusal()) return refusal();
            const body = {};
            body[S.character.id] = characterId;
            kit.setCardValue(body, N.setting, setting);
            const response = await kit.postJson(ctx, S.api.characterMerge, body, signal);
            if (!response.ok) return 'failed';
            const saved = await kit.rereadCard(ctx, characterId);
            // Its form still has the old card, and would write that back with its next change.
            await kit.refreshOpenEditor(ctx, characterId);
            return saved && isSame(setting, settingFrom(savedIn(saved))) ? null : 'failed';
        }

        /**
         * Saves [change] (any of `on`, `away`, `zone` and `city`) in character [characterId]'s card and leaves
         * the rest of the setting and of the card as it is. Answers `realTimeResult` tagged [requestId]: ok once
         * the card, read again, has it. Always answers within WRITE_LIMIT_MS, so a request that hangs holds up nothing after it.
         */
        function setRealTime(requestId, characterId, change) {
            const deadline = Date.now() + WRITE_LIMIT_MS;
            const controller = new AbortController();
            let timer;
            const limit = new Promise(function (resolve) {
                timer = setTimeout(function () {
                    controller.abort();
                    resolve('failed');
                }, WRITE_LIMIT_MS);
            });
            const saving = last
                .then(function () { return save(characterId, change, deadline, controller.signal); })
                .catch(function (e) {
                    kit.postError('Real time not saved: ' + (e && e.name));
                    return 'failed';
                });
            last = Promise.race([saving, limit])
                .then(function (error) {
                    clearTimeout(timer);
                    kit.post('realTimeResult', Object.assign({ requestId: requestId, characterId: characterId, ok: error === null }, error ? { error: error } : {}));
                });
        }

        return {
            actions: { requestRealTime: requestRealTime, setRealTime: setRealTime },
            onReady: onReady,
        };
    });
})();
