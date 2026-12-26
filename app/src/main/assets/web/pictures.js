// TravelingTavern bridge part for a picture in the chat (Chat → Scene → Picture). Injected by the app after
// picture-request.js, which has the texts and the requests, and before bridge.js, which calls the factory below once with
// its kit and adds the returned actions to window.__ttBridge. SillyTavern's names come only from window.__ttSelectors.
//
// One tap is at most one request to the chat AI, which describes the moment, and one to the picture service. Neither is
// ever sent again without another tap, also not after a reload. Then the picture is saved as a file in SillyTavern and
// added to the chat as a message of the character's, once no reply is written. One picture at a time.
//
// While it is made the page draws a card at the end of the chat. It is no message: SillyTavern doesn't know of it.
//
// The message's file has a type of our own. With SillyTavern's own type for pictures it would be sent to the chat AI.
//
// Prompts, descriptions, pictures, paths and what a service said are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** The shape of a picture message's mark, and of what is remembered over a reload. */
    const MARK_VERSION = 1;
    const KINDS = ['selfie', 'scene', 'other'];
    const MAX_DESCRIPTION = 2000;

    /** The chat AI's answer is short, but thinking counts too. */
    const MINIMUM_REPLY = 1000;
    const DESCRIBE_LIMIT_MS = 600000;
    const PORTRAIT_LIMIT_MS = 30000;
    const PICTURE_LIMIT_MS = 300000;
    const UPLOAD_LIMIT_MS = 120000;
    const SAVE_LIMIT_MS = 55000;
    const POLL_MS = 500;
    /** After this long the card says that it can take longer. */
    const SLOW_AFTER_MS = 60000;

    const PORTRAIT_SIDE = 1024;
    const PICTURE_SIDE = 2048;
    const JPEG_QUALITY = 0.9;

    const PICTURE_CLASS = 'tt-picture';
    const CARDS_ID = 'tt-picture-cards';
    const TYPING_ID = 'tt-typing';
    const STORE_KEY = 'tt-pictures';

    const PROBLEM_ICON = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M11 15h2v2h-2zm0-8h2v6h-2zm1-5a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm0 18a8 8 0 1 1 0-16 8 8 0 0 1 0 16z"/></svg>';
    const TEXTS = {
        describing: 'Looking at the moment…',
        making: 'Making the picture…',
        keepOpen: "This can take half a minute. Keep the app open until it's done.",
        slow: 'Still working. Some services take a few minutes.',
        refused: "The picture wasn't made.",
        noWords: "The service didn't say why.",
        mute: "Your SillyTavern can't pass on the reason. You can read it in SillyTavern's window on your computer.",
        mayCharge: 'Your picture service may charge for a new try.',
        lost: 'The connection dropped before the picture arrived.',
        late: "The picture didn't arrive in time.",
        unknown: 'The service may have made it and charged for it. Trying again can cost a second picture.',
        notKept: "The picture was made, but couldn't be saved in SillyTavern.",
        notDescribed: "Your chat AI didn't describe the moment.",
        gone: "This picture isn't on your SillyTavern anymore.",
        tryAgain: 'Try again',
        saveAgain: 'Try saving again',
        describeIt: 'Describe it yourself',
        stop: 'Stop',
    };

    (window.__ttBridgeParts = window.__ttBridgeParts || []).push(function (kit) {
        const S = window.__ttSelectors;
        const P = S.pictures;
        const C = S.chatScreen;
        const M = S.message;
        const requests = window.__ttPictureRequest;

        /**
         * The pictures that are made, waiting or failed, oldest first: `{ id, step, chat, name, user, kind, isInIt, profile, shows, … }`.
         * `step` is `describing`, `making`, `keeping` (it is there, and goes to SillyTavern), `waiting` (it is in
         * SillyTavern, and goes in its chat once that is open and free) or `failed`, with `problem`.
         */
        const jobs = [];
        /** A tap is being checked: nothing was asked yet. */
        let isStarting = false;
        /** The job whose question the chat AI hasn't answered yet, also when the user stopped it. */
        let asking = null;
        /** A picture message is being added and saved. */
        let isSaving = false;
        let isReady = false;
        /** What the app was told last. */
        let told = '';
        /** Run once when no picture is being made anymore. */
        let whenDone = [];

        function safely(run) {
            try {
                return run();
            } catch (e) {
                kit.postError('Picture: ' + (e && e.name));
                return null;
            }
        }

        function pause(ms) {
            return new Promise(function (resolve) { setTimeout(resolve, ms); });
        }

        function randomName() {
            const letters = 'abcdefghijklmnopqrstuvwxyz0123456789';
            return Array.from(crypto.getRandomValues(new Uint8Array(8)), function (n) { return letters[n % letters.length]; }).join('');
        }

        function isObject(value) {
            return !!value && typeof value === 'object' && !Array.isArray(value);
        }

        function messages() {
            const ctx = kit.context();
            return (ctx && ctx[S.context.chat]) || [];
        }

        function isSameChat(a, b) {
            return !!a && !!b && a.characterId === b.characterId && a.chatFile === b.chatFile;
        }

        function isHere(job) {
            return isSameChat(kit.openChat(), job.chat);
        }

        function isWanted(job) {
            return jobs.indexOf(job) >= 0;
        }

        /** A picture is being made. One that waits for a chat that isn't open doesn't hold up the next. */
        function isAtWork(job) {
            return job.step === 'waiting' ? isHere(job) : job.step !== 'failed';
        }

        /** A reload now would lose something: what is being made, or a finished picture that SillyTavern hasn't got yet. */
        function wouldBeLost(job) {
            return isAtWork(job) || !!job.picture;
        }

        // ---- Picture messages

        /** [message] is one of our pictures, or was made by a newer version of the app. */
        function isPicture(message) {
            const own = message && isObject(message[M.extra]) ? message[M.extra][S.scene.ownExtra] : null;
            return isObject(own) && isObject(own.picture);
        }

        function filesOf(message) {
            const media = message && isObject(message[M.extra]) ? message[M.extra][P.media] : null;
            return Array.isArray(media) ? media.filter(isObject) : [];
        }

        function hasFile(message, path) {
            return isPicture(message) && filesOf(message).some(function (file) { return file[P.mediaUrl] === path; });
        }

        function messageFor(job) {
            // The character may have been renamed since the tap.
            const name = kit.openChat().name;
            return {
                [M.name]: name,
                [M.isUser]: false,
                // Only a selfie is part of the story.
                [M.isSystem]: job.kind !== 'selfie',
                [M.sendDate]: new Date().toISOString(),
                [M.text]: requests.messageText(job.kind, job.shows, { char: name, user: job.user }),
                [M.extra]: {
                    [P.media]: [{ [P.mediaUrl]: job.path, [P.mediaType]: P.ownType, [P.mediaTitle]: job.shows, [P.mediaSource]: P.generated }],
                    [P.mediaDisplay]: P.gallery,
                    [P.mediaIndex]: 0,
                    [P.showsText]: false,
                    [S.scene.ownExtra]: { picture: { v: MARK_VERSION, kind: job.kind, portrait: job.hasPortrait } },
                },
            };
        }

        // ---- A tap

        /**
         * Makes a picture in character [characterId]'s chat [chatFile]. [wish]: `{ kind, description, isInIt, profileId }`; the
         * last three say what `other` shows, whether the character is in it, and the picture profile. Answers
         * `pictureResult` tagged [requestId]: ok once it is begun, however long it takes. Nothing is sent on `making` (another picture
         * is being made), `stale`, `loading`, `notLoaded`, `busy` or `notConnected` (as for a reply from the Scene sheet),
         * `memoryBusy` (Memory Books is making something) or `failed`.
         */
        function makePicture(requestId, characterId, chatFile, wish) {
            begin({ characterId: characterId, chatFile: chatFile }, isObject(wish) ? wish : {}).then(function (error) {
                kit.post('pictureResult', Object.assign({ requestId: requestId, ok: error === null }, error ? { error: error } : {}));
            });
        }

        /** Runs [start] with this tap as the only one; what it returns is why nothing was begun, null when it was. */
        async function onlyOne(start) {
            if (isStarting || jobs.some(isAtWork)) return 'making';
            isStarting = true;
            try {
                return await start();
            } catch (e) {
                kit.postError('Picture not begun: ' + (e && e.name));
                return 'failed';
            } finally {
                isStarting = false;
            }
        }

        function begin(chat, wish) {
            return onlyOne(async function () {
                const profiles = kit.pictureProfiles();
                const profile = profiles.find(wish.profileId);
                const description = String(wish.description || '').trim();
                if (KINDS.indexOf(wish.kind) < 0 || !profile || !await profiles.isSupported()) return 'failed';
                const isOwn = wish.kind === 'other';
                if (isOwn && (!description || description.length > MAX_DESCRIPTION)) return 'failed';
                const error = await refusalOnceLoaded(chat, !isOwn);
                if (error) return error;
                const open = kit.openChat();
                const job = {
                    id: randomName(), chat: chat, name: open.name, user: String(kit.context()[P.userName] || ''),
                    kind: wish.kind, isInIt: !isOwn || wish.isInIt === true, profile: profile, shows: isOwn ? description : '',
                };
                // A new try takes the place of what went wrong here before.
                jobs.filter(function (old) { return isHere(old) && isDroppable(old); }).forEach(remove);
                jobs.push(job);
                run(job);
                return null;
            });
        }

        /** Null when a picture can be begun in [chat] now. [describes]: the chat AI is asked first. Nothing waits between this and the caller. */
        async function refusalOnceLoaded(chat, describes) {
            const first = refusal(chat, describes);
            if (first) return first;
            await Promise.all([kit.scriptModule(), kit.popupModule()]);
            const isMemoryBusy = describes && await kit.partBusy().catch(function () { return false; });
            return refusal(chat, describes) || (isMemoryBusy ? 'memoryBusy' : null);
        }

        function refusal(chat, describes) {
            const error = kit.replies().refusal(chat);
            if (error && (error !== 'notConnected' || describes)) return error;
            // There is no moment to look at in a chat without messages.
            return messages().length === 0 ? 'busy' : null;
        }

        /** Does what is still to do for [job], each step once. */
        async function run(job) {
            try {
                job.problem = null;
                job.startedAt = Date.now();
                if (!job.shows && !await describe(job)) return;
                if (!await addPortrait(job)) return;
                const picture = await ask(job);
                if (!picture) return;
                await keep(job, picture);
            } catch (e) {
                kit.postError('Picture not made: ' + (e && e.name));
                if (!isWanted(job) || job.step === 'failed') return;
                if (job.step === 'describing') fail(job, { kind: 'notDescribed', facts: { error: 'failed' }, reason: [] });
                else fail(job, { kind: job.picture ? 'notKept' : job.isAsked ? 'unknown' : 'refused' });
            }
        }

        function goTo(job, step) {
            job.step = step;
            changed();
        }

        /** [problem]: `{ kind }`, a key of [linesOf], with what that needs. */
        function fail(job, problem) {
            job.problem = problem;
            job.failures = (job.failures || 0) + 1;
            job.count = null;
            goTo(job, 'failed');
        }

        function remove(job) {
            const at = jobs.indexOf(job);
            if (at >= 0) jobs.splice(at, 1);
            changed();
        }

        // ---- 1: the chat AI describes the moment

        /** Asks the chat AI, once; true when [job] has what the picture shows. */
        async function describe(job) {
            const drafts = kit.drafts();
            const ctx = kit.context();
            const events = ctx[S.context.eventSource];
            const stoppedEvent = ctx[S.context.eventTypes][S.draft.stoppedEvent];
            let isLate = false;
            let isStopped = false;
            const appStops = kit.appStops();
            const onStopped = function () { isStopped = true; };
            let page = null;
            const limit = setTimeout(function () {
                isLate = true;
                ctx[S.context.stopGeneration]();
            }, DESCRIBE_LIMIT_MS);
            // A Stop before SillyTavern has sent it does nothing there, so it is pressed until it counts.
            const stopper = setInterval(function () { if (!isWanted(job)) ctx[S.context.stopGeneration](); }, POLL_MS);
            events.on(stoppedEvent, onStopped);
            asking = job;
            goTo(job, 'describing');
            let answer = null;
            let facts = null;
            let quotaUsedUp = false;
            try {
                const script = await kit.scriptModule();
                page = drafts.watchPage(await kit.popupModule());
                if (!isWanted(job)) return false;
                answer = await ctx[P.askQuietly]({
                    [P.quietPrompt]: requests.momentPrompt({ char: job.name, user: job.user }),
                    [P.replyLength]: drafts.replyLength(ctx, script, MINIMUM_REPLY),
                });
            } catch (e) {
                quotaUsedUp = drafts.isQuotaError(ctx, e);
                facts = drafts.readError(ctx, e, page ? page.errorText() : null);
            } finally {
                clearTimeout(limit);
                clearInterval(stopper);
                events.removeListener(stoppedEvent, onStopped);
                if (page) page.end(quotaUsedUp);
                asking = null;
                kit.replyOver();
            }
            if (!isWanted(job)) return false;
            if (isLate) facts = { error: 'late' };
            else if (isStopped && kit.appInForeground() && kit.appStops() === appStops) {
                // SillyTavern's own Stop is the user's, too.
                remove(job);
                return false;
            } else if (isStopped) facts = { error: 'background' };
            else if (!facts) {
                job.shows = requests.momentIn(answer);
                if (job.shows) return true;
                facts = { error: 'empty' };
            }
            fail(job, { kind: 'notDescribed', facts: facts, reason: [] });
            return false;
        }

        /**
         * The app's words for why the chat AI didn't describe the moment, which it told with `pictureProblem` [id]: the
         * lines [reason] under the card's title.
         */
        function explainPicture(id, reason) {
            const job = jobs.find(function (one) { return one.id === id; });
            if (!job || !job.problem || job.problem.kind !== 'notDescribed' || !Array.isArray(reason)) return;
            job.problem.reason = reason.map(String);
            safely(draw);
        }

        // ---- 2: the portrait

        /** Reads the character's portrait when it goes along; false when that failed. */
        async function addPortrait(job) {
            job.hasPortrait = job.isInIt && job.profile.takesPortrait;
            goTo(job, 'making');
            if (!job.hasPortrait || job.portrait) return true;
            try {
                const controller = new AbortController();
                job.portrait = await window.__ttLimited(PORTRAIT_LIMIT_MS, controller, async function (signal) {
                    const url = S.fullAvatarPath + encodeURIComponent(job.chat.characterId);
                    const response = await fetch(url, { signal: signal, cache: 'no-cache' });
                    if (!response.ok) throw new Error('No portrait');
                    return 'data:image/jpeg;base64,' + await window.__ttBase64Of(await scaled(await response.blob(), PORTRAIT_SIDE));
                });
            } catch (e) {
                kit.postError('Portrait not read: ' + (e && e.name));
                if (isWanted(job)) fail(job, { kind: 'portrait' });
                return false;
            }
            return isWanted(job);
        }

        /** [blob], a picture, as a JPEG of at most [side] pixels on its long side. */
        async function scaled(blob, side) {
            const image = await createImageBitmap(blob);
            try {
                const scale = Math.min(1, side / Math.max(image.width, image.height));
                const canvas = document.createElement('canvas');
                canvas.width = Math.max(1, Math.round(image.width * scale));
                canvas.height = Math.max(1, Math.round(image.height * scale));
                const pen = canvas.getContext('2d');
                // JPEG has no see-through parts: without this they turn black.
                pen.fillStyle = '#ffffff';
                pen.fillRect(0, 0, canvas.width, canvas.height);
                pen.drawImage(image, 0, 0, canvas.width, canvas.height);
                const jpeg = await new Promise(function (resolve) { canvas.toBlob(resolve, 'image/jpeg', JPEG_QUALITY); });
                if (!jpeg) throw new Error('No picture');
                return jpeg;
            } finally {
                image.close();
            }
        }

        // ---- 3: the picture

        /** Asks the picture service, once; the picture as a blob, or null when there is none. */
        async function ask(job) {
            const byChatRoute = await kit.pictureProfiles().asksByChatRoute();
            if (!isWanted(job)) return null;
            const prompt = requests.picturePrompt({
                kind: job.kind, shows: job.shows, hasPortrait: job.hasPortrait, looks: '', style: job.profile.style, char: job.name, user: job.user,
            });
            const request = requests.requestFor(job.profile, prompt, job.hasPortrait ? job.portrait : null, byChatRoute);
            const controller = job.controller = new AbortController();
            // Written down first: after a reload nobody else knows that it was asked for.
            job.isAsked = true;
            store();
            let answer;
            try {
                answer = await window.__ttLimited(PICTURE_LIMIT_MS, controller, async function (signal) {
                    return requests.readAnswer(await kit.postJson(kit.context(), request.path, request.body, signal), request.path);
                });
            } catch (e) {
                answer = { isLost: true, isLate: controller.signal.aborted };
            } finally {
                job.controller = null;
            }
            if (!isWanted(job)) return null;
            if (answer.isLost) {
                fail(job, { kind: 'unknown', isLate: answer.isLate === true });
                return null;
            }
            const picture = answer.picture ? await pictureIn(answer.picture) : null;
            if (!isWanted(job)) return null;
            if (!picture) fail(job, { kind: 'refused', words: answer.words || null, isMute: answer.isMute === true });
            return picture;
        }

        /** The `data:` [url] as a JPEG to keep; null when it isn't a picture. */
        async function pictureIn(url) {
            try {
                const text = atob(url.slice(url.indexOf(',') + 1));
                const bytes = new Uint8Array(text.length);
                for (let i = 0; i < bytes.length; i++) bytes[i] = text.charCodeAt(i);
                return await scaled(new Blob([bytes], { type: url.slice(5, url.indexOf(';')) }), PICTURE_SIDE);
            } catch (e) {
                kit.postError('Picture not read: ' + (e && e.name));
                return null;
            }
        }

        // ---- 4: keeping it

        /** Saves [picture] as a file in SillyTavern, then puts it in its chat. From here on it is never thrown away. */
        async function keep(job, picture) {
            job.picture = picture;
            goTo(job, 'keeping');
            try {
                // The same name for every try, so a try that did arrive leaves no second file.
                job.file = job.file || P.fileStart + Date.now() + '-' + randomName();
                const data = await window.__ttBase64Of(picture);
                job.path = await window.__ttLimited(UPLOAD_LIMIT_MS, new AbortController(), async function (signal) {
                    const response = await kit.postJson(kit.context(), P.uploadPath, {
                        [P.uploadData]: data, [P.uploadFormat]: 'jpeg', [P.uploadFolder]: folderFor(job.name), [P.uploadName]: job.file,
                    }, signal);
                    const path = response.ok ? (await response.json())[P.uploadedPath] : null;
                    if (typeof path !== 'string' || !P.ownFile.test(path)) throw new Error('Not uploaded');
                    return path;
                });
            } catch (e) {
                kit.postError('Picture not uploaded: ' + (e && e.name));
                fail(job, { kind: 'notKept' });
                return;
            }
            job.picture = null;
            goTo(job, 'waiting');
            await add(job);
        }

        /** The character's folder: without the signs that SillyTavern's server doesn't find a file by. */
        function folderFor(name) {
            return name.replace(/[#%?]/g, '').trim() || 'TravelingTavern';
        }

        /** Nothing is written in the open chat, by SillyTavern or a reply. */
        function isFree(script) {
            const ctx = kit.context();
            return !kit.replyRunning(ctx) && !kit.chatLoading() && !kit.chatIncomplete() && !kit.isChatChanging() && !script[S.isChatSaving];
        }

        /** Adds [job]'s picture to its chat and saves that, once it is open and free. Closed before that: when it is open again. */
        async function add(job) {
            if (job.isAdding) return;
            job.isAdding = true;
            try {
                const script = await kit.scriptModule();
                while (isWanted(job) && isHere(job) && !isFree(script)) await pause(POLL_MS);
                // Looked at again right before: nothing waits from here until it is in the chat.
                if (!isWanted(job) || !isHere(job)) return;
                isSaving = true;
                const isNew = !messages().some(function (message) { return hasFile(message, job.path); });
                const id = isNew ? put(job) : -1;
                kit.noteChatWrite();
                const isSaved = await window.__ttSaveChat(kit, Date.now() + SAVE_LIMIT_MS);
                isSaving = false;
                if (isNew) await announce(job, id);
                if (!isWanted(job)) return;
                if (isSaved) remove(job);
                else if (isHere(job)) fail(job, { kind: 'notKept' });
            } catch (e) {
                kit.postError('Picture not added: ' + (e && e.name));
                if (isWanted(job)) fail(job, { kind: 'notKept' });
            } finally {
                isSaving = false;
                job.isAdding = false;
                changed();
            }
        }

        /** Adds the message at the end of the chat, in the page; its index. */
        function put(job) {
            const ctx = kit.context();
            const message = messageFor(job);
            messages().push(message);
            // The chat is past its greeting: the app may no longer put a newer one in its place.
            ctx[S.context.chatMetadata][S.chatMetadataTainted] = true;
            ctx[P.drawMessage](message);
            if (typeof ctx[P.scrollToMedia] === 'function') setTimeout(function () { safely(function () { ctx[P.scrollToMedia](); }); }, 100);
            return messages().length - 1;
        }

        /**
         * Tells SillyTavern's extensions of message [id], as SillyTavern's own picture extension does, but only after the save: one
         * of them may take minutes.
         */
        async function announce(job, id) {
            const ctx = kit.context();
            for (const name of [S.events.messageReceived, S.events.characterMessageRendered]) {
                if (!isHere(job) || !hasFile(messages()[id], job.path)) return;
                Promise.resolve(ctx[S.context.eventSource].emit(ctx[S.context.eventTypes][name], id, P.announcedAs))
                    .catch(function (e) { kit.postError('Picture not announced: ' + (e && e.name)); });
            }
        }

        // ---- Taps on the card

        /** Ends [job] at once. A picture that still comes is dropped; one that is there already is kept. */
        function stop(job) {
            if (job.step !== 'describing' && job.step !== 'making') return;
            const controller = job.controller;
            const isAsked = job.isAsked;
            remove(job);
            if (asking === job) kit.context()[S.context.stopGeneration]();
            if (controller) controller.abort();
            if (isAsked) kit.post('pictureStopped', {});
        }

        /** Another try, from the step that failed. */
        async function tryAgain(job) {
            const kind = job.problem && job.problem.kind;
            const error = await onlyOne(async function () {
                if (!isWanted(job) || job.step !== 'failed') return null;
                const describes = kind === 'notDescribed';
                const refused = describes ? await refusalOnceLoaded(job.chat, true) : null;
                if (refused) return refused;
                if (kind !== 'notKept') job.isAsked = false;
                if (kind !== 'notKept') run(job);
                else if (job.path) {
                    goTo(job, 'waiting');
                    add(job);
                } else keep(job, job.picture);
                return null;
            });
            if (error) kit.post('pictureRefused', { error: error });
        }

        function describeInstead(job) {
            remove(job);
            kit.post('pictureDescribe', {});
        }

        // ---- Over a reload

        /** Remembers what a reload mustn't lose: what was asked of a service, and pictures that aren't in their chat yet. */
        function store() {
            safely(function () {
                const kept = jobs.filter(function (job) {
                    return job.path || (job.isAsked && (job.step !== 'failed' || job.problem.kind === 'unknown' || job.problem.kind === 'notKept'));
                }).map(function (job) {
                    return {
                        id: job.id, chat: job.chat, name: job.name, user: job.user, kind: job.kind, isInIt: job.isInIt,
                        hasPortrait: job.hasPortrait, profile: job.profile, shows: job.shows, path: job.path || null,
                    };
                });
                if (kept.length > 0) sessionStorage.setItem(STORE_KEY, JSON.stringify({ v: MARK_VERSION, jobs: kept }));
                else sessionStorage.removeItem(STORE_KEY);
            });
        }

        /** After a reload nobody knows what became of a request: it is never sent again by itself. */
        function restore() {
            const text = sessionStorage.getItem(STORE_KEY);
            const saved = text ? JSON.parse(text) : null;
            if (!isObject(saved) || saved.v !== MARK_VERSION || !Array.isArray(saved.jobs)) return;
            saved.jobs.filter(function (job) { return isObject(job) && isObject(job.chat) && isObject(job.profile); }).forEach(function (job) {
                jobs.push(Object.assign({}, job, job.path ? { step: 'waiting' } : { step: 'failed', isAsked: true, count: null, problem: { kind: 'unknown' } }));
            });
        }

        // ---- What the app is told

        function tell() {
            const state = { isMaking: jobs.some(isAtWork), isDescribing: jobs.some(function (job) { return job.step === 'describing'; }) };
            const problem = jobs.filter(function (job) { return isHere(job) && job.step === 'failed' && job.problem.kind === 'notDescribed'; }).pop();
            const news = Object.assign(state, problem ? { problem: Object.assign({ id: problem.id, tries: problem.failures }, problem.problem.facts) } : {});
            const key = JSON.stringify([news.isMaking, news.isDescribing, problem ? problem.id + problem.failures : '']);
            if (key === told) return;
            told = key;
            kit.post('pictureState', news);
        }

        function changed() {
            store();
            safely(tell);
            safely(draw);
            if (jobs.some(wouldBeLost)) return;
            const waiting = whenDone;
            whenDone = [];
            waiting.forEach(function (next) { safely(next); });
        }

        // ---- The open chat

        /** A card that goes with the next message or when its chat closes. A picture that is there isn't one of them. */
        function isDroppable(job) {
            return job.step === 'failed' && job.problem.kind !== 'notKept';
        }

        function onChatChanged() {
            // One that failed while its chat was closed still has to be seen.
            jobs.filter(function (job) { return isDroppable(job) && job.count !== null && !isHere(job); }).forEach(remove);
            changed();
            jobs.filter(function (job) {
                return isHere(job) && job.path && (job.step === 'waiting' || job.step === 'failed');
            }).forEach(function (job) {
                if (job.step === 'failed') goTo(job, 'waiting');
                add(job);
            });
        }

        function dropOldCards() {
            if (kit.chatLoading() || kit.chatIncomplete()) return;
            const count = messages().length;
            jobs.filter(function (job) { return isDroppable(job) && isHere(job); }).forEach(function (job) {
                if (job.count === null || count < job.count) job.count = count;
                else if (count > job.count) remove(job);
            });
        }

        /** SillyTavern gives a character renamed there a new id. */
        function onCharacterRenamed(oldId, newId) {
            moveJobs(function (chat) { return chat.characterId === oldId; }, { characterId: newId });
        }

        function onChatRenamed(renamed) {
            const nameOf = function (file) { return String(file).replace(/\.jsonl$/, ''); };
            const old = { characterId: renamed[P.renamedCharacter], chatFile: nameOf(renamed[P.oldChatFile]) };
            moveJobs(function (chat) { return isSameChat(chat, old); }, { chatFile: nameOf(renamed[P.newChatFile]) });
        }

        /** The chats that [isTheirs] picks go by [change] now. */
        function moveJobs(isTheirs, change) {
            const theirs = jobs.filter(function (job) { return isTheirs(job.chat); });
            if (theirs.length === 0) return;
            theirs.forEach(function (job) { job.chat = Object.assign({}, job.chat, change); });
            onChatChanged();
        }

        function onReady(ctx) {
            if (!isReady) {
                isReady = true;
                const events = ctx[S.context.eventSource];
                const names = ctx[S.context.eventTypes];
                events.on(names[S.voiceServices.characterRenamed], function (oldId, newId) { safely(function () { onCharacterRenamed(oldId, newId); }); });
                events.on(names[P.chatRenamed], function (renamed) { safely(function () { onChatRenamed(renamed); }); });
                events.on(names[S.events.chatChanged], function () { safely(onChatChanged); });
                safely(restore);
            }
            told = '';
            onChatChanged();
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
        function setTextOf(element, text) {
            if (element.textContent !== text) element.textContent = text;
            if (element.hidden !== !text) element.hidden = !text;
        }

        /** What went wrong with [job]: `{ title, lines, again, describe }`. Everything is plain text. */
        function linesOf(job) {
            const problem = job.problem;
            switch (problem.kind) {
                case 'notDescribed': return { title: TEXTS.notDescribed, lines: problem.reason, again: TEXTS.tryAgain, describe: TEXTS.describeIt };
                case 'portrait': return { title: "Couldn't read " + job.name + "'s portrait.", lines: [], again: TEXTS.tryAgain };
                case 'notKept': return { title: TEXTS.notKept, lines: [], again: TEXTS.saveAgain };
                case 'unknown': return { title: problem.isLate ? TEXTS.late : TEXTS.lost, lines: [TEXTS.unknown], again: TEXTS.tryAgain };
                default: return {
                    title: TEXTS.refused,
                    lines: [problem.isMute ? TEXTS.mute : problem.words ? 'The service said: ' + problem.words : TEXTS.noWords, TEXTS.mayCharge],
                    again: TEXTS.tryAgain,
                };
            }
        }

        function cardOf(job) {
            if (job.card) return job.card;
            const root = el('div', 'tt-picture-job');
            const box = el('div', 'tt-picture-box', root);
            const head = el('div', 'tt-picture-head', box);
            const icon = el('span', 'tt-picture-icon', head);
            icon.innerHTML = PROBLEM_ICON;
            const title = el('div', 'tt-picture-title', head);
            title.setAttribute('role', 'status');
            const bar = el('div', 'tt-picture-bar', box);
            const lines = [el('div', 'tt-picture-line', box), el('div', 'tt-picture-line', box)];
            const row = el('div', 'tt-picture-buttons', box);
            job.card = {
                root: root, icon: icon, title: title, bar: bar, lines: lines,
                stop: button('tt-picture-button', row, function () { stop(job); }),
                again: button('tt-picture-button', row, function () { tryAgain(job); }),
                describe: button('tt-picture-button', row, function () { describeInstead(job); }),
            };
            setTextOf(el('div', 'tt-picture-name', root), job.name);
            return job.card;
        }

        function drawCard(job) {
            const card = cardOf(job);
            const problem = job.step === 'failed' ? linesOf(job) : null;
            const canStop = job.step === 'describing' || job.step === 'making';
            const age = Date.now() - (job.startedAt || 0);
            const isSlow = age >= SLOW_AFTER_MS;
            card.root.classList.toggle('tt-picture-failed', problem !== null);
            card.icon.hidden = problem === null;
            card.bar.hidden = problem !== null;
            setTextOf(card.title, problem ? problem.title : job.step === 'describing' ? TEXTS.describing : TEXTS.making);
            const lines = problem ? problem.lines : [isSlow ? TEXTS.slow : TEXTS.keepOpen];
            card.lines.forEach(function (line, i) { setTextOf(line, lines[i] || ''); });
            setTextOf(card.stop, canStop ? TEXTS.stop : '');
            setTextOf(card.again, problem ? problem.again : '');
            setTextOf(card.describe, problem && problem.describe ? problem.describe : '');
            if (problem === null && !isSlow && !job.slowTimer) {
                job.slowTimer = setTimeout(function () {
                    job.slowTimer = null;
                    safely(draw);
                }, SLOW_AFTER_MS - age + 50);
            }
            return card.root;
        }

        /** The cards at the end of the open chat, in front of the "…" card. */
        function drawCards() {
            const chat = document.querySelector(S.dom.chat);
            let box = document.getElementById(CARDS_ID);
            const wanted = chat ? jobs.filter(isHere).map(drawCard) : [];
            if (wanted.length === 0) {
                if (box) box.remove();
                return;
            }
            const isNew = !box;
            if (isNew) {
                box = document.createElement('div');
                box.id = CARDS_ID;
            }
            if (box.children.length !== wanted.length || wanted.some(function (card, i) { return box.children[i] !== card; })) {
                box.replaceChildren.apply(box, wanted);
            }
            const next = box.nextElementSibling;
            const isLast = box.parentElement === chat && (!next || (next.id === TYPING_ID && !next.nextElementSibling));
            if (!isLast) {
                const typing = document.getElementById(TYPING_ID);
                chat.insertBefore(box, typing && typing.parentElement === chat && typing === chat.lastElementChild ? typing : null);
            }
            if (isNew) chat.scrollTop = chat.scrollHeight;
        }

        /** Gives our picture messages their look, and takes it off the others. */
        function drawPictures() {
            const all = messages();
            document.querySelectorAll(S.dom.chat + ' ' + C.message).forEach(function (element) {
                const message = all[Number(element.getAttribute(C.messageIdAttr))];
                const isOurs = isPicture(message) && filesOf(message).length > 0;
                element.classList.toggle(PICTURE_CLASS, isOurs);
                if (!isOurs) return;
                const card = element.querySelector(C.messageCard);
                if (card && !card.querySelector('.tt-picture-gone')) el('div', 'tt-picture-gone', card).textContent = TEXTS.gone;
                const image = element.querySelector(P.image);
                const file = filesOf(message)[Number(message[M.extra][P.mediaIndex]) || 0] || filesOf(message)[0];
                const label = 'Picture from ' + String(message[M.name] || '') + ': ' + String(file[P.mediaTitle] || '');
                if (image && image.getAttribute('aria-label') !== label) image.setAttribute('aria-label', label);
            });
        }

        function draw() {
            drawPictures();
            drawCards();
        }

        return {
            actions: { makePicture: makePicture, explainPicture: explainPicture },
            onReady: onReady,
            onDecorate: function () {
                safely(dropOldCards);
                safely(draw);
            },
            /** The chat AI is asked: no reply can be asked for meanwhile. */
            isReplyStarting: function () { return asking !== null; },
            /** What runs is a question about the moment, not a reply. */
            isAskingQuietly: function () { return asking !== null; },
            writesChat: function () { return isSaving; },
            busy: function () { return jobs.some(wouldBeLost); },
            busyWith: 'picture',
            onChange: function (next) { whenDone.push(next); },
            /** A picture the user deletes before it was saved doesn't come back. */
            beforeDelete: function (id) {
                const message = messages()[id];
                jobs.filter(function (job) { return job.path && hasFile(message, job.path); }).forEach(remove);
                return null;
            },
            isPicture: isPicture,
        };
    });
})();
