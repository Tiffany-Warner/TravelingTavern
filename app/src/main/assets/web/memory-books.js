// TravelingTavern bridge part for the Memory Books extension. Injected by the app just before
// bridge.js, which calls the factory below once with its kit (post, postError, context, openChat,
// memoryBooksOn, memoryBooksVersion, translate) and adds the returned actions to window.__ttBridge. Memory
// Books' names come only from window.__ttSelectors.memoryBooks (st-selectors.js).
//
// Memory preview: while Memory Books is installed and on, posts `memoryPreview` when its preview
// pop-up opens (with the chat open then: Memory Books shows a memory's preview only while the chat
// it was made for is open) and `memoryPreviewClosed` when it closes; `answerMemoryPreview` fills the pop-up's
// fields and presses its button, so Memory Books still does the saving, numbering and hiding.
//
// Memory jobs: Memory Books' Jobs drawer lists the open chat's jobs. Each change other than the
// elapsed time is posted as `memoryJobs` with that chat; `cancelMemoryJob` and `retryMemoryJob`
// press the drawer's own buttons.
//
// Memory Book: posts `memoryBooksState` (on or off) when SillyTavern is ready and `memoryBookChanged`
// after a lorebook save; `requestMemoryBook` answers with the open chat's book, its boundary and
// Memory Books' entries in it, `requestMemories` with one book's entries. `makeMemory` runs
// Memory Books' own command for the next memory or for chosen messages (always a user's tap).
//
// Chat display: `requestChatDisplay` / `setChatDisplay` read and save Memory Books' line where
// memories end, its jump button and its Clip button, saved with SillyTavern's settings save.
//
// Settings and profiles: `requestMemoryBooksSettings` answers `memoryBooksSettings` with the
// settings the app's Memory Books screen shows, the profiles (never an endpoint or API key) and the
// default; `setMemoryBooksSetting` and the profile actions (save, create, make default, delete)
// change Memory Books' own settings object by its own rules and save it with SillyTavern's settings
// save, as its panel does, then answer the same way.
//
// Summary prompts: `requestMemoryPrompts` answers `memoryPrompts` with Memory Books' summary prompts
// (name, text, the profiles using each), read fresh from its prompt file. `saveMemoryPrompt`,
// `copyMemoryPrompt` and `deleteMemoryPrompt` each read the file fresh, change one prompt and write
// it back whole; a file they can't read or don't recognise is never written. Every answer also carries
// the whole file as read, for the app's copy on the phone; `restoreMemoryPrompts` writes such a copy
// back the same way. Memory Books keeps its own copy until the page reloads, which the app does after
// a write.
//
// Busy check: `busy()` (Memory Books making a memory) and `onChange(fn)` (its next jobs change or
// lorebook save) let bridge.js hold a page reload until the memory is done.
//
// Choosing messages: `startPicking` takes taps on the chat's messages (posting `messagePicked`
// instead of SillyTavern's or the app's own tap), `showPicked` marks the range with `tt-` classes,
// and `stopPicking` removes every mark. Nothing in SillyTavern changes.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const MB = S.memoryBooks;
        const P = MB.preview;
        let observer = null;
        let lastId = 0;
        /** The preview the app was told about: `{ id, dialog, locked }`, or null. */
        let shown = null;

        function onReady(ctx) {
            reportState(ctx);
            startJobs(ctx);
            if (observer) return;
            Promise.all([kit.memoryBooksOn(), checkedVersion(MB.previewVersions)]).then(function (results) {
                if (!results[0] || !results[1] || observer || !document.body || typeof MutationObserver !== 'function') return;
                // Pop-ups are appended to the body itself; a closing one fires `close` (see show()).
                observer = new MutationObserver(check);
                observer.observe(document.body, { childList: true });
                check();
            }, function (e) {
                kit.postError('Memory Books check failed: ' + e);
            });
        }

        /**
         * True when the installed Memory Books is one of [versions] (a version, or a major.minor for its
         * patches). Any other version keeps its own UI: the app never drives what it doesn't know.
         */
        async function checkedVersion(versions) {
            const version = await kit.memoryBooksVersion();
            return versions.some(function (prefix) { return version === prefix || version.indexOf(prefix + '.') === 0; });
        }

        /** Reports the shown preview closing, then a newly open one. One at a time: the next waits for this one to close. */
        function check() {
            if (shown && !(shown.dialog.open && shown.dialog.isConnected)) closeShown();
            if (shown) return;
            const dialog = openPreview();
            const fields = dialog && controls(dialog);
            const chat = fields ? kit.openChat() : null;
            // Fields, buttons or the open chat missing: nothing is posted, and Memory Books' own pop-up stays in the chat.
            if (!chat) return;
            shown = { id: ++lastId, dialog: dialog, locked: isLocked(fields.title) };
            dialog.addEventListener('close', check);
            const preview = {
                id: shown.id,
                title: fields.title.value,
                content: fields.content.value,
                keywords: splitKeywords(fields.keywords.value),
                titleLocked: shown.locked,
                scene: sceneInfo(dialog, shown.locked),
                chat: chat,
            };
            if (shown.locked) preview.trackerName = trackerName(fields.title.value);
            kit.post('memoryPreview', preview);
        }

        function closeShown() {
            const closed = shown;
            shown = null;
            closed.dialog.removeEventListener('close', check);
            kit.post('memoryPreviewClosed', { id: closed.id });
        }

        function openPreview() {
            const dialogs = document.querySelectorAll(P.popup);
            for (let i = 0; i < dialogs.length; i++) {
                if (dialogs[i].open && dialogs[i].querySelector(P.content)) return dialogs[i];
            }
            return null;
        }

        /** The preview's three fields and the two buttons the app presses, or null when any is missing. */
        function controls(dialog) {
            const found = {
                title: dialog.querySelector(P.title),
                content: dialog.querySelector(P.content),
                keywords: dialog.querySelector(P.keywords),
                save: dialog.querySelector(P.save),
                cancel: dialog.querySelector(P.cancel),
            };
            return Object.keys(found).every(function (key) { return !!found[key]; }) ? found : null;
        }

        function isLocked(title) {
            return title.readOnly === true || title.disabled === true;
        }

        /** Memory Books' own split: commas, trimmed, empty ones dropped. */
        function splitKeywords(text) {
            return String(text || '').split(',').map(function (k) { return k.trim(); }).filter(function (k) { return k.length > 0; });
        }

        /**
         * The scene box's message range and profile; a part that doesn't read as expected is left out.
         * Memory Books checks that the three numbers are numbers, and its template shows a 0 as "?".
         */
        /** A tracker's name from its locked title: Memory Books' side prompt suffix dropped. */
        function trackerName(title) {
            const text = String(title || '');
            const suffix = MB.entry.trackerSuffix;
            return text.endsWith(suffix) ? text.slice(0, -suffix.length).trim() : text;
        }

        /**
         * The scene box's range and profile. A side prompt (tracker) preview, [locked], shows a fixed
         * placeholder as its profile, so none is given for it.
         */
        function sceneInfo(dialog, locked) {
            const lines = dialog.querySelectorAll(P.sceneLines);
            const info = {};
            const range = lines[0] ? /(\d+|\?)\s*-\s*(\d+|\?)\s*\((\d+|\?)/.exec(lines[0].textContent || '') : null;
            if (range) {
                info.start = sceneNumber(range[1]);
                info.end = sceneNumber(range[2]);
                info.count = sceneNumber(range[3]);
            }
            const profile = lines[1] ? /:\s*(.+)$/.exec((lines[1].textContent || '').trim()) : null;
            if (!locked && profile && profile[1].trim()) info.profile = profile[1].trim();
            return info;
        }

        function sceneNumber(text) {
            return text === '?' ? 0 : Number(text);
        }

        function setValue(field, value) {
            field.value = value;
            field.dispatchEvent(new Event('input', { bubbles: true }));
        }

        /**
         * Answers preview [id] the way the user's tap in the pop-up would: `save` writes [title] (unless
         * locked), [content] and [keywords] (joined with ", ") into its fields and presses Edit & Save;
         * `discard` presses Cancel. Answers `memoryPreviewResult`
         * tagged [requestId]: ok, or `gone` when that preview isn't open any more.
         */
        function answerMemoryPreview(requestId, id, action, title, content, keywords) {
            const current = shown && shown.id === id && shown.dialog.open ? shown : null;
            const fields = current && controls(current.dialog);
            if (!fields) {
                kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: 'gone' });
                return;
            }
            try {
                if (action === 'save') {
                    if (!current.locked) setValue(fields.title, String(title));
                    setValue(fields.content, String(content));
                    setValue(fields.keywords, (Array.isArray(keywords) ? keywords : []).map(String).join(', '));
                    fields.save.click();
                } else if (action === 'discard') {
                    fields.cancel.click();
                } else {
                    throw new Error('Unknown action ' + action);
                }
                kit.post('memoryPreviewResult', { requestId: requestId, ok: true });
            } catch (e) {
                kit.postError('answerMemoryPreview failed: ' + e, 'answerMemoryPreview');
                kit.post('memoryPreviewResult', { requestId: requestId, ok: false, error: 'failed' });
            }
        }

        // ---- Memory jobs

        const J = MB.jobs;
        let jobsRows = null;
        let jobsObserver = null;
        let drawerFinder = null;
        let jobsHooked = false;
        let jobLabels = null;
        let lastJobs = null;
        /** The open chat's jobs as last read from the drawer. */
        let currentJobs = [];
        /** Callbacks waiting for Memory Books' next jobs or lorebook change (a page reload waits on them). */
        let busyWaiters = [];

        function wakeBusyWaiters() {
            const waiting = busyWaiters;
            busyWaiters = [];
            waiting.forEach(function (fn) {
                try {
                    fn();
                } catch (e) {
                    kit.postError('Busy check failed: ' + e);
                }
            });
        }

        /**
         * True while Memory Books is making a memory: a job of the open chat making, waiting or in
         * review, or its own `isMemoryProcessing()` (its direct path, without jobs).
         */
        async function memoryBusy() {
            const active = currentJobs.some(function (job) { return ACTIVE_JOB_STATES.indexOf(job.state) >= 0; });
            return active || await isProcessing();
        }

        /** Follows the Jobs drawer while Memory Books is on and a checked version; again after each chat change. */
        function startJobs(ctx) {
            Promise.all([kit.memoryBooksOn(), checkedVersion(J.versions)]).then(async function (results) {
                if (!results[0] || !results[1] || typeof MutationObserver !== 'function') return;
                if (!jobLabels) jobLabels = await loadJobLabels();
                const events = ctx ? ctx[S.context.eventSource] : null;
                if (!jobsHooked && events && typeof events.on === 'function') {
                    jobsHooked = true;
                    // Memory Books redraws its drawer on the same event; read it once that has run.
                    events.on(ctx[S.context.eventTypes][S.events.chatChanged], function () { setTimeout(attachJobs, 0); });
                }
                attachJobs();
            }).catch(function (e) {
                kit.postError('Memory jobs check failed: ' + e);
            });
        }

        /** Memory Books' own labels in the page's language, through SillyTavern's `translate`. */
        async function loadJobLabels() {
            const t = function (pair) { return kit.translate(pair[0], pair[1]); };
            const L = J.labels;
            const found = await Promise.all([t(L.queued), t(L.canceled), t(L.memory), t(L.range)]);
            return { queued: found[0], canceled: found[1], memory: found[2], range: rangePattern(found[3]) };
        }

        /** The range line as a pattern: the template with its `{{start}}` and `{{end}}` as numbers. */
        function rangePattern(template) {
            const escaped = template.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
            return new RegExp('^' + escaped.replace('\\{\\{start\\}\\}', '(\\d+)').replace('\\{\\{end\\}\\}', '(\\d+)') + '$');
        }

        /**
         * Watches the drawer's rows. Memory Books makes the drawer during its own start, after
         * SillyTavern reports ready, so while it is missing the page is watched until it appears.
         */
        function attachJobs() {
            const rows = document.querySelector(J.rows);
            if (rows !== jobsRows) {
                if (jobsObserver) jobsObserver.disconnect();
                jobsObserver = null;
                jobsRows = rows;
                if (rows) {
                    jobsObserver = new MutationObserver(reportJobs);
                    jobsObserver.observe(rows, { childList: true, subtree: true });
                }
            }
            watchForDrawer(!rows);
            reportJobs();
        }

        /** While [missing], waits for the drawer to appear anywhere in the page; stops once it has. */
        function watchForDrawer(missing) {
            if (!missing) {
                if (drawerFinder) drawerFinder.disconnect();
                drawerFinder = null;
                return;
            }
            if (drawerFinder || !document.body) return;
            drawerFinder = new MutationObserver(function () {
                if (document.querySelector(J.rows)) attachJobs();
            });
            drawerFinder.observe(document.body, { childList: true, subtree: true });
        }

        /** Posts `memoryJobs` when the list changed in anything but the elapsed times. */
        function reportJobs() {
            if (jobsRows && !jobsRows.isConnected) {
                attachJobs();
                return;
            }
            const chat = kit.openChat();
            const jobs = jobsRows && chat ? readJobs(jobsRows) : [];
            settleScene(jobs).catch(function (e) { kit.postError('Scene clear failed: ' + e, 'clearScene'); });
            const shownChat = jobs.length ? chat : null;
            const key = JSON.stringify({
                chat: shownChat,
                jobs: jobs.map(function (job) { return Object.assign({}, job, { elapsed: undefined }); }),
            });
            if (key === lastJobs) return;
            lastJobs = key;
            currentJobs = jobs;
            kit.post('memoryJobs', { chat: shownChat, jobs: jobs });
            wakeBusyWaiters();
        }

        function readJobs(rows) {
            const jobs = [];
            rows.querySelectorAll(J.row).forEach(function (row) {
                const job = readJob(row);
                if (job) jobs.push(job);
            });
            return jobs;
        }

        /**
         * One row as `{ id, state, kind, title, start?, end?, elapsed?, error? }`, or null for a
         * completed or canceled job (also one stopped with Cancel, which Memory Books shows as failed),
         * or a row without a job id. State: making, waiting, review, failed.
         */
        function readJob(row) {
            const state = jobState(row);
            const holder = row.matches(J.jobId) ? row : row.querySelector(J.jobId);
            if (!state || !holder) return null;
            const title = textOf(row.querySelector(J.title));
            const job = { id: holder.getAttribute(J.jobIdAttr), state: state, kind: title === jobLabels.memory ? 'memory' : 'other', title: title };
            row.querySelectorAll(J.meta).forEach(function (meta) {
                const line = textOf(meta);
                const range = jobLabels.range.exec(line);
                const elapsed = J.elapsed.exec(line);
                if (range) {
                    job.start = Number(range[1]);
                    job.end = Number(range[2]);
                } else if (elapsed) {
                    job.elapsed = Number(elapsed[1] || 0) * 60 + Number(elapsed[2]);
                }
            });
            const error = textOf(row.querySelector(J.error));
            if (error) job.error = error;
            return job;
        }

        function jobState(row) {
            const status = textOf(row.querySelector(J.status));
            if (row.classList.contains(J.toneRunning)) return status === jobLabels.queued ? 'waiting' : 'making';
            if (row.classList.contains(J.toneAwaiting)) return 'review';
            if (row.classList.contains(J.toneFailed)) {
                const canceled = status === jobLabels.canceled || textOf(row.querySelector(J.error)).indexOf(J.cancelReason) >= 0;
                return canceled ? null : 'failed';
            }
            return null;
        }

        function textOf(element) {
            return element ? String(element.textContent || '').trim() : '';
        }

        /**
         * Presses the drawer's first button among [actions] for job [jobId], as a tap there would.
         * Answers `memoryJobResult` tagged [requestId]: ok, or `gone` when that job has no such button
         * any more (it finished, or its chat isn't open).
         */
        function pressJobButton(name, requestId, jobId, actions) {
            const rows = document.querySelector(J.rows);
            let button = null;
            actions.some(function (action) {
                const buttons = rows ? rows.querySelectorAll('[' + J.actionAttr + '="' + action + '"]') : [];
                for (let i = 0; i < buttons.length && !button; i++) {
                    if (buttons[i].getAttribute(J.jobIdAttr) === String(jobId)) button = buttons[i];
                }
                return !!button;
            });
            if (!button) {
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'gone' });
                return;
            }
            try {
                button.click();
                kit.post('memoryJobResult', { requestId: requestId, ok: true });
            } catch (e) {
                kit.postError(name + ' failed: ' + e, name);
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'failed' });
            }
        }

        /** Memory Books' Cancel for job [jobId]: it stops the job and saves nothing. */
        function cancelMemoryJob(requestId, jobId) {
            pressJobButton('cancelMemoryJob', requestId, jobId, [J.cancel]);
        }

        /** Memory Books' Retry for failed job [jobId]: Retry All for a memory job, Retry for other kinds. */
        function retryMemoryJob(requestId, jobId) {
            pressJobButton('retryMemoryJob', requestId, jobId, [J.retryAll, J.retry]);
        }

        // ---- Memory Book

        const E = MB.entry;
        const W = S.worldInfo;
        let bookHooked = false;

        /** Tells the app whether Memory Books is on, and from then on which books change. */
        function reportState(ctx) {
            kit.memoryBooksOn().then(function (on) {
                kit.post('memoryBooksState', { on: on === true });
                if (on === true) hookBookChanges(ctx);
            }, function () {
                kit.post('memoryBooksState', { on: false });
            });
        }

        /** Posts `memoryBookChanged` for each lorebook saved, once a second's worth of saves has settled. */
        function hookBookChanges(ctx) {
            const events = ctx ? ctx[S.context.eventSource] : null;
            if (bookHooked || !events || typeof events.on !== 'function') return;
            bookHooked = true;
            const changed = new Set();
            let timer = null;
            events.on(ctx[S.context.eventTypes][MB.bookChanged], function (name) {
                if (typeof name === 'string' && name) changed.add(name);
                clearTimeout(timer);
                // Memory Books moves the chat's boundary just after its save; wait for that too.
                timer = setTimeout(function () {
                    changed.forEach(function (book) { kit.post('memoryBookChanged', { name: book }); });
                    changed.clear();
                    wakeBusyWaiters();
                }, 1000);
            });
        }

        /** Runs [read] and posts its result as `memoryBook` tagged [requestId]; `failed` when it throws. */
        function answerBook(requestId, name, read) {
            read().then(function (result) {
                kit.post('memoryBook', Object.assign({ requestId: requestId }, result));
            }, function (e) {
                kit.postError(name + ' failed: ' + e, name);
                kit.post('memoryBook', { requestId: requestId, ok: false, error: 'failed' });
            });
        }

        /**
         * The Memory Book of character [characterId]'s chat [chatFile], which must be the open chat
         * (`notOpen` otherwise): its name (null when none), the mode, the boundary, the chat's length,
         * whether Memory Books is making a memory, its previews and overlap settings, the name
         * of the profile the chat's memories use and the book's Memory Books entries.
         */
        function requestMemoryBook(requestId, characterId, chatFile) {
            answerBook(requestId, 'requestMemoryBook', async function () {
                const chat = kit.openChat();
                if (!chat || chat.characterId !== characterId || chat.chatFile !== chatFile) return { ok: false, error: 'notOpen' };
                const ctx = kit.context();
                const own = (ctx[S.context.extensionSettings] || {})[MB.settingsKey] || {};
                const settings = own[MB.moduleSettings] || {};
                const metadata = ctx[S.context.chatMetadata] || {};
                const mine = metadata[MB.chatMetadataKey] || {};
                const manual = settings[MB.manualMode] === true;
                const name = manual ? manualBook(own, mine, characterId) : (metadata[W.chatMetadataKey] || null);
                const data = typeof name === 'string' && name ? await kit.readLorebook(name) : null;
                const profile = chatProfile(own, mine);
                return {
                    ok: true,
                    book: data ? name : null,
                    manual: manual,
                    boundary: Number.isInteger(mine[MB.boundary]) ? mine[MB.boundary] : null,
                    messageCount: (ctx[S.context.chat] || []).length,
                    processing: await isProcessing(),
                    previews: settings[MB.previews] === true,
                    overlapAllowed: settings[MB.allowOverlap] === true,
                    profile: profile && typeof profile.name === 'string' ? profile.name : null,
                    entries: data ? memoryEntries(data) : [],
                };
            });
        }

        /**
         * The profile the open chat's memories use, as Memory Books resolves it: the chat's own pick
         * ([mine]'s profile key) when that profile still exists, else the default, else the first.
         */
        function chatProfile(own, mine) {
            const profiles = Array.isArray(own[MB.profiles]) ? own[MB.profiles] : [];
            const key = mine[MB.chatProfileKey];
            const picked = typeof key === 'string' && key.trim()
                ? profiles.find(function (p) { return p && p[MB.profileKey] === key; })
                : null;
            if (picked) return picked;
            const index = own[MB.defaultProfile];
            return Number.isInteger(index) && index >= 0 && index < profiles.length ? profiles[index] : profiles[0];
        }

        /** Lorebook [name]'s Memory Books entries (`notFound` when it is gone). */
        function requestMemories(requestId, name) {
            answerBook(requestId, 'requestMemories', async function () {
                const data = await kit.readLorebook(name);
                return data ? { ok: true, book: name, entries: memoryEntries(data) } : { ok: false, error: 'notFound' };
            });
        }

        /** Manual mode's book: the character's lock wins over the chat's own pick. */
        function manualBook(own, mine, characterId) {
            const lock = (own[MB.locks] || {})[characterId];
            const locked = lock && typeof lock[MB.lockLorebook] === 'string' ? lock[MB.lockLorebook] : '';
            return locked || (typeof mine[MB.manualLorebook] === 'string' ? mine[MB.manualLorebook] : null);
        }

        /** Memory Books' own `isMemoryProcessing()`, from its running bundle; false when that can't be read. */
        async function isProcessing() {
            const script = document.querySelector(MB.bundleScript);
            if (!script || !script.src) return false;
            try {
                const module = await import(script.src);
                return typeof module[MB.processing] === 'function' && module[MB.processing]() === true;
            } catch (e) {
                return false;
            }
        }

        /**
         * Memory Books' entries in lorebook [data]: `{ uid, title, keys, content, disabled, kind,
         * start?, end?, chatId?, tier? }`, kind memory, summary, tracker or clip. Other entries are left out.
         */
        function memoryEntries(data) {
            const F = W.entry;
            return Object.values(data[W.entries] || {}).map(function (entry) {
                const title = String(entry[F.title] || '');
                const kind = entryKind(entry, title);
                if (!kind) return null;
                const item = {
                    uid: Number(entry[F.uid]),
                    title: title,
                    keys: Array.isArray(entry[F.keys]) ? entry[F.keys].map(String) : [],
                    content: String(entry[F.content] || ''),
                    disabled: entry[F.disabled] === true,
                    kind: kind,
                };
                if (Number.isInteger(entry[E.start])) item.start = entry[E.start];
                if (Number.isInteger(entry[E.end])) item.end = entry[E.end];
                if (typeof entry[E.chatId] === 'string' && entry[E.chatId]) item.chatId = entry[E.chatId];
                if (Number.isInteger(entry[E.tier])) item.tier = entry[E.tier];
                return item;
            }).filter(function (item) { return item !== null && Number.isInteger(item.uid); });
        }

        function entryKind(entry, title) {
            if (entry[E.summary] === true) return 'summary';
            if (entry[E.memory] === true) return 'memory';
            if (title.endsWith(E.trackerSuffix)) return 'tracker';
            if (title.endsWith(E.clipSuffix)) return 'clip';
            return null;
        }

        /**
         * Memory Books' `/scenememory start-end` when [start] and [end] are both message ids, else
         * `/nextmemory`. Answers `memoryJobResult` tagged [requestId] once the command has started:
         * Memory Books may still show its own pop-up in the page (no book, a long scene) before its
         * job starts. `failed` when the command isn't there or throws at once.
         */
        function makeMemory(requestId, start, end) {
            try {
                const parser = kit.context()[S.context.slashCommandParser];
                const scene = Number.isInteger(start) && Number.isInteger(end);
                const name = scene ? MB.commands.scene : MB.commands.next;
                const command = parser && parser.commands ? parser.commands[name] : null;
                if (!command || typeof command.callback !== 'function') throw new Error('No /' + name + ' command');
                const before = scene ? sceneRange() : null;
                const chatId = scene ? currentChatId() : null;
                Promise.resolve(command.callback({}, scene ? start + '-' + end : '')).then(function () {
                    if (scene) return sceneMade(start, end, before, chatId);
                }).catch(function (e) {
                    kit.postError('makeMemory failed: ' + e, 'makeMemory');
                });
                kit.post('memoryJobResult', { requestId: requestId, ok: true });
            } catch (e) {
                kit.postError('makeMemory failed: ' + e, 'makeMemory');
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'failed' });
            }
        }

        /** The open chat's scene range as Memory Books keeps it: `{ start, end }`, null parts when unset. */
        function sceneRange() {
            const ctx = kit.context();
            const meta = ctx && ctx[S.context.chatMetadata] ? ctx[S.context.chatMetadata][MB.chatMetadataKey] : null;
            const value = function (v) { return Number.isInteger(v) ? v : null; };
            return { start: value(meta && meta[MB.scene.start]), end: value(meta && meta[MB.scene.end]) };
        }

        function currentChatId() {
            const ctx = kit.context();
            return ctx && typeof ctx[S.context.getCurrentChatId] === 'function' ? ctx[S.context.getCurrentChatId]() : null;
        }

        /** The scene range Choose messages set, kept until the chat's jobs end: `{ start, end, chatId }`. */
        let pendingScene = null;

        /** Job states (as `readJob` names them) of a memory that isn't over yet. */
        const ACTIVE_JOB_STATES = ['making', 'waiting', 'review'];

        /**
         * After a memory made with `/scenememory start-end` (Choose messages). Memory Books keeps the
         * range, and its automatic memories refuse to run while it overlaps. With nothing queued or
         * running the memory is over (made directly, or refused), so it is cleared now; else it is
         * cleared once the Jobs drawer shows no making, waiting or review job (a job keeps its own copy
         * of the range). Never a range that was already set before the command ([before]).
         */
        async function sceneMade(start, end, before, chatId) {
            if (before && before.start === start && before.end === end) return;
            const scene = { start: start, end: end, chatId: chatId };
            if (await isProcessing()) {
                pendingScene = scene;
            } else {
                clearOwnScene(scene);
            }
        }

        /**
         * On each drawer change, from the jobs watcher: clears the pending range once no job of the
         * chat is making, waiting or in review. Memory Books redraws the drawer a moment after it
         * queues a job, so its own `isMemoryProcessing()` confirms first.
         */
        async function settleScene(jobs) {
            const scene = pendingScene;
            if (!scene) return;
            if (currentChatId() !== scene.chatId) {
                pendingScene = null;
                return;
            }
            const active = jobs.some(function (job) { return ACTIVE_JOB_STATES.indexOf(job.state) >= 0; });
            if (active || await isProcessing() || pendingScene !== scene) return;
            pendingScene = null;
            clearOwnScene(scene);
        }

        /**
         * Clears [scene] with Memory Books' own marker buttons, as its "Clear scene after memory"
         * would: only in the same chat and while the range is still the one the app set. A message
         * that isn't shown is left.
         */
        function clearOwnScene(scene) {
            const G = MB.scene;
            const now = sceneRange();
            if (currentChatId() !== scene.chatId || now.start !== scene.start || now.end !== scene.end) return;
            const startButton = markerButton(scene.start, G.startButton);
            const endButton = markerButton(scene.end, G.endButton);
            if (!startButton || !endButton) {
                kit.postError('Scene ' + scene.start + '-' + scene.end + ' not cleared: its messages are not shown', 'clearScene');
                return;
            }
            startButton.click();
            if (endButton.classList.contains(G.markerOn)) endButton.click();
        }

        /** Memory Books' marker [button] on message [id] while it is on; null otherwise. */
        function markerButton(id, button) {
            const C = S.chatScreen;
            const message = document.querySelector(MB.picking.chat + ' ' + C.message + '[' + C.messageIdAttr + '="' + id + '"]');
            const found = message ? message.querySelector(button) : null;
            return found && found.classList.contains(MB.scene.markerOn) ? found : null;
        }

        // ---- Chat display

        function moduleSettings(ctx) {
            const all = ctx && ctx[S.context.extensionSettings] ? ctx[S.context.extensionSettings][MB.settingsKey] : null;
            return all ? all[MB.moduleSettings] : null;
        }

        /** Memory Books' display settings as the app shows them: line, jump button, Clip button. */
        function displayOf(module) {
            const modes = MB.boundaryModes;
            const raw = module[MB.boundaryMode];
            const known = Object.keys(modes).some(function (k) { return modes[k] === raw; });
            const mode = known ? raw : modes.both;
            return {
                line: mode === modes.divider || mode === modes.both,
                jumpButton: mode === modes.button || mode === modes.both,
                clipButton: module[MB.clipButton] !== false,
            };
        }

        function postDisplay(requestId, module) {
            kit.post('chatDisplay', Object.assign({ requestId: requestId, ok: true }, displayOf(module)));
        }

        /** Answers `chatDisplay` tagged [requestId]: Memory Books' display settings, `ok` false without them. */
        function requestChatDisplay(requestId) {
            const module = moduleSettings(kit.context());
            if (module) postDisplay(requestId, module);
            else kit.post('chatDisplay', { requestId: requestId, ok: false });
        }

        /**
         * Saves the display settings the way Memory Books' panel does: [line] and [jumpButton] as its
         * boundary mode, [clipButton] as is, then SillyTavern's settings save. Its line and button
         * redraw at the next chat change; the Clip button turns on at the next reload. Answers like
         * `requestChatDisplay`.
         */
        function setChatDisplay(requestId, line, jumpButton, clipButton) {
            try {
                const ctx = kit.context();
                const module = moduleSettings(ctx);
                if (!module) throw new Error('No Memory Books settings');
                const modes = MB.boundaryModes;
                module[MB.boundaryMode] = line && jumpButton ? modes.both : line ? modes.divider : jumpButton ? modes.button : modes.off;
                module[MB.clipButton] = !!clipButton;
                ctx[S.context.saveSettingsDebounced]();
                postDisplay(requestId, module);
            } catch (e) {
                kit.postError('setChatDisplay failed: ' + e, 'setChatDisplay');
                kit.post('chatDisplay', { requestId: requestId, ok: false });
            }
        }

        // ---- Settings and profiles

        const G = MB.settings;
        const F = MB.profile;
        const PROFILE_FIELDS = ['name', 'api', 'model', 'temperature', 'prompt'];

        function hasOwn(object, name) {
            return Object.prototype.hasOwnProperty.call(object, name);
        }

        function ownSettings(ctx) {
            const all = ctx ? ctx[S.context.extensionSettings] : null;
            const own = all ? all[MB.settingsKey] : null;
            return own && typeof own === 'object' && own[MB.moduleSettings] && typeof own[MB.moduleSettings] === 'object' ? own : null;
        }

        function profileList(own) {
            if (!Array.isArray(own[MB.profiles])) own[MB.profiles] = [];
            return own[MB.profiles];
        }

        function connectionOf(profile) {
            const c = profile[F.connection];
            return c && typeof c === 'object' ? c : {};
        }

        /**
         * The phone settings by the app's names, as stored: the app checks each value's type and
         * limits itself. `hide` without its own value reads the old switches, as Memory Books does.
         */
        function phoneSettings(module) {
            const out = {};
            Object.keys(G.keys).forEach(function (name) {
                if (module[G.keys[name]] !== undefined) out[name] = module[G.keys[name]];
            });
            if (!module[G.keys.hide]) {
                out.hide = module[G.hideLegacyAll] ? G.hideModes.all : module[G.hideLegacyLast] ? G.hideModes.last : G.hideModes.none;
            }
            return out;
        }

        function knownApi(api) {
            return api === F.sameAsSillyTavern || api === F.custom || MB.providers.some(function (p) { return p[0] === api; });
        }

        /**
         * Why the app may not edit [profile]: `ownKey` (its own endpoint and API key), `boundConnection`
         * (a Custom connection bound to a SillyTavern connection profile), `unknown` (no key or name,
         * or a connection the app doesn't know), or null.
         */
        function readOnlyReason(profile) {
            const c = connectionOf(profile);
            if (typeof profile[MB.profileKey] !== 'string' || !profile[MB.profileKey] || typeof profile[F.name] !== 'string') return 'unknown';
            if (c[F.api] === F.ownKey) return 'ownKey';
            if (c[F.api] === F.custom && typeof c[F.boundProfile] === 'string' && c[F.boundProfile].trim()) return 'boundConnection';
            return knownApi(c[F.api]) ? null : 'unknown';
        }

        /** The profiles as the app shows them, with their index: never an endpoint or API key. */
        async function profilesView(own) {
            const builtinName = await kit.translate(F.builtinName[0], F.builtinName[1]);
            const out = [];
            profileList(own).forEach(function (p, index) {
                if (!p || typeof p !== 'object') return;
                const c = connectionOf(p);
                const item = {
                    index: index,
                    key: typeof p[MB.profileKey] === 'string' ? p[MB.profileKey] : '',
                    name: p[F.builtin] === true ? builtinName : String(p[F.name] || ''),
                    api: typeof c[F.api] === 'string' ? c[F.api] : '',
                    builtin: p[F.builtin] === true,
                    legacyPrompt: typeof p[F.legacyPrompt] === 'string' && p[F.legacyPrompt].trim() !== '',
                    readOnly: readOnlyReason(p),
                };
                if (typeof c[F.model] === 'string') item.model = c[F.model];
                if (typeof c[F.temperature] === 'number') item.temperature = c[F.temperature];
                if (typeof p[F.prompt] === 'string') item.prompt = p[F.prompt];
                out.push(item);
            });
            return out;
        }

        /** Everything the Memory Books screens show, plus [extra]; `notFound` without Memory Books' settings. */
        async function settingsState(extra) {
            const own = ownSettings(kit.context());
            if (!own) return { ok: false, error: 'notFound' };
            return Object.assign({
                ok: true,
                checked: await checkedVersion(G.versions),
                settings: phoneSettings(own[MB.moduleSettings]),
                profiles: await profilesView(own),
                defaultProfile: Number.isInteger(own[MB.defaultProfile]) ? own[MB.defaultProfile] : 0,
                providers: MB.providers.map(function (p) { return { api: p[0], name: p[1] }; }),
            }, extra || {});
        }

        /** Runs [read] and posts its result as `memoryBooksSettings` tagged [requestId]; `failed` when it throws. */
        function answerSettings(requestId, name, read) {
            Promise.resolve().then(read).then(function (result) {
                kit.post('memoryBooksSettings', Object.assign({ requestId: requestId }, result));
            }, function (e) {
                kit.postError(name + ' failed: ' + e, name);
                kit.post('memoryBooksSettings', { requestId: requestId, ok: false, error: 'failed' });
            });
        }

        /** Answers `memoryBooksSettings`: the phone settings, the profiles, the default and the provider list. */
        function requestMemoryBooksSettings(requestId) {
            answerSettings(requestId, 'requestMemoryBooksSettings', function () { return settingsState(); });
        }

        /**
         * Changes Memory Books' settings with [change] (on its settings object, the one its panel
         * changes), then SillyTavern's settings save, as its panel saves. [change] answers an error
         * name, or an object added to the answer. Refused (`unchecked`) on a version the app wasn't
         * checked with. Answers `memoryBooksSettings` with everything read again.
         */
        function writeSettings(requestId, name, change) {
            answerSettings(requestId, name, async function () {
                const ctx = kit.context();
                if (!ownSettings(ctx)) return { ok: false, error: 'notFound' };
                if (!(await checkedVersion(G.versions))) return { ok: false, error: 'unchecked' };
                const own = ownSettings(ctx);
                const result = own ? change(own, own[MB.moduleSettings]) : 'notFound';
                if (typeof result === 'string') return { ok: false, error: result };
                ctx[S.context.saveSettingsDebounced]();
                return settingsState(result);
            });
        }

        function validSetting(name, value) {
            if (G.switches.indexOf(name) >= 0) return typeof value === 'boolean';
            if (hasOwn(G.numbers, name)) return Number.isInteger(value) && value >= G.numbers[name][0] && value <= G.numbers[name][1];
            if (name === 'autoCount') return Object.values(G.autoCounts).indexOf(value) >= 0;
            if (name === 'hide') return Object.values(G.hideModes).indexOf(value) >= 0;
            return false;
        }

        /** Saves phone setting [name] (the app's name) as [value]; `invalid` for an unknown name or a value out of its limits. */
        function setMemoryBooksSetting(requestId, name, value) {
            writeSettings(requestId, 'setMemoryBooksSetting', function (own, module) {
                if (!hasOwn(G.keys, name) || !validSetting(name, value)) return 'invalid';
                module[G.keys[name]] = value;
                if (name === 'hide') {
                    delete module[G.hideLegacyAll];
                    delete module[G.hideLegacyLast];
                }
                return null;
            });
        }

        /** Profile [index] while it still has key [key] (the app's copy may be stale), else null. */
        function profileAt(own, index, key) {
            const p = Number.isInteger(index) ? profileList(own)[index] : null;
            return p && typeof p === 'object' && typeof key === 'string' && key !== '' && p[MB.profileKey] === key ? p : null;
        }

        /** The fields the app may change on [profile]: none when read-only, only the prompt on the built-in one. */
        function editableFields(profile) {
            if (readOnlyReason(profile)) return [];
            const fields = profile[F.builtin] === true ? ['prompt'] : PROFILE_FIELDS.slice();
            const legacy = typeof profile[F.legacyPrompt] === 'string' && profile[F.legacyPrompt].trim() !== '';
            return legacy ? fields.filter(function (f) { return f !== 'prompt'; }) : fields;
        }

        function validField(name, value) {
            switch (name) {
                case 'name': return typeof value === 'string' && value.trim() !== '';
                case 'api': return typeof value === 'string' && value !== F.ownKey && knownApi(value);
                case 'model': return typeof value === 'string';
                case 'temperature': return typeof value === 'number' && value >= F.temperatureRange[0] && value <= F.temperatureRange[1];
                case 'prompt': return typeof value === 'string';
                default: return false;
            }
        }

        /**
         * Puts the shown [fields] (any of name, api, model, temperature, prompt) into [profile];
         * every other field stays exactly as it was. `readOnly` when one isn't in [allowed],
         * `invalid` when one can't be saved; nothing changes then.
         */
        function applyFields(profile, fields, allowed) {
            const f = fields && typeof fields === 'object' ? fields : {};
            const given = PROFILE_FIELDS.filter(function (name) { return f[name] !== undefined; });
            if (Object.keys(f).some(function (name) { return PROFILE_FIELDS.indexOf(name) < 0; })) return 'invalid';
            if (given.some(function (name) { return allowed.indexOf(name) < 0; })) return 'readOnly';
            if (!given.every(function (name) { return validField(name, f[name]); })) return 'invalid';
            if (!profile[F.connection] || typeof profile[F.connection] !== 'object') profile[F.connection] = {};
            const c = profile[F.connection];
            if (f.name !== undefined) profile[F.name] = f.name.trim();
            if (f.api !== undefined) {
                c[F.api] = f.api;
                if (f.api !== F.custom) delete c[F.boundProfile];
            }
            if (f.model !== undefined) {
                const model = f.model.replace(F.modelForbidden, '').trim();
                if (model) c[F.model] = model;
                else delete c[F.model];
            }
            if (f.temperature !== undefined) c[F.temperature] = f.temperature;
            if (f.prompt !== undefined) profile[F.prompt] = f.prompt;
            return null;
        }

        /** A key like the ones Memory Books makes, not used by any profile in [list]. */
        function newProfileKey(list) {
            let key;
            do {
                key = F.keyPrefix + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 10);
            } while (list.some(function (p) { return p && p[MB.profileKey] === key; }));
            return key;
        }

        /** [name] as Memory Books makes a new profile's name: forbidden characters dropped, " (1)" … when taken. */
        function safeProfileName(name, list) {
            const taken = list.map(function (p) { return p ? p[F.name] : null; });
            const base = String(name || '').replace(F.nameForbidden, '').trim() || 'New Profile';
            let final = base;
            for (let n = 1; taken.indexOf(final) >= 0; n++) final = base + ' (' + n + ')';
            return final;
        }

        /**
         * Saves the shown [fields] of profile [index] (key [key]): every field the app doesn't show
         * stays. [makeDefault] also makes it the default. `gone` when the profile moved or went.
         */
        function saveMemoryBooksProfile(requestId, index, key, fields, makeDefault) {
            writeSettings(requestId, 'saveMemoryBooksProfile', function (own) {
                const profile = profileAt(own, index, key);
                if (!profile) return 'gone';
                const error = applyFields(profile, fields, editableFields(profile));
                if (error) return error;
                if (makeDefault === true) own[MB.defaultProfile] = index;
                return null;
            });
        }

        /**
         * A new profile copied from profile [index] (key [key]) with every field, a new key and
         * without the built-in mark, then the shown [fields] (only the name when the source is
         * read-only). Its name is made unique as Memory Books makes one. Answers with `created`, its index.
         */
        function createMemoryBooksProfile(requestId, index, key, fields, makeDefault) {
            writeSettings(requestId, 'createMemoryBooksProfile', function (own) {
                const source = profileAt(own, index, key);
                if (!source) return 'gone';
                const list = profileList(own);
                const copy = JSON.parse(JSON.stringify(source));
                delete copy[F.builtin];
                copy[MB.profileKey] = newProfileKey(list);
                const allowed = readOnlyReason(source) ? ['name'] : editableFields(copy);
                const error = applyFields(copy, fields, allowed);
                if (error) return error;
                copy[F.name] = safeProfileName(copy[F.name], list);
                list.push(copy);
                if (makeDefault === true) own[MB.defaultProfile] = list.length - 1;
                return { created: list.length - 1 };
            });
        }

        /** Makes profile [index] (key [key]) the default, as Memory Books' Set as Default does. */
        function setDefaultMemoryBooksProfile(requestId, index, key) {
            writeSettings(requestId, 'setDefaultMemoryBooksProfile', function (own) {
                if (!profileAt(own, index, key)) return 'gone';
                own[MB.defaultProfile] = index;
                return null;
            });
        }

        /**
         * Deletes profile [index] (key [key]) by Memory Books' rules: never the last profile or the
         * built-in one (`notAllowed`); the default moves to the first profile when it was this one,
         * and down one when it came after it. A chat that picked it falls back to the default.
         */
        function deleteMemoryBooksProfile(requestId, index, key) {
            writeSettings(requestId, 'deleteMemoryBooksProfile', function (own) {
                const profile = profileAt(own, index, key);
                if (!profile) return 'gone';
                const list = profileList(own);
                if (list.length <= 1 || profile[F.builtin] === true) return 'notAllowed';
                list.splice(index, 1);
                if (own[MB.defaultProfile] === index) own[MB.defaultProfile] = 0;
                else if (own[MB.defaultProfile] > index) own[MB.defaultProfile] -= 1;
                return null;
            });
        }

        // ---- Summary prompts

        const PR = MB.prompts;
        /** Prompt writes run one at a time, each on its own fresh read. */
        let promptWrites = Promise.resolve();

        function isPlainObject(value) {
            return !!value && typeof value === 'object' && !Array.isArray(value);
        }

        /**
         * True when [doc] is the shape Memory Books keeps. Anything else Memory Books itself would
         * replace with its built-ins, so the app never writes it back.
         */
        function validPromptFile(doc) {
            if (!isPlainObject(doc) || doc.version !== PR.version || !isPlainObject(doc[PR.overrides])) return false;
            const entries = doc[PR.overrides];
            return Object.keys(entries).every(function (key) {
                const item = entries[key];
                return isPlainObject(item) && typeof item[PR.text] === 'string' && item[PR.text].trim() !== ''
                    && (item[PR.name] === undefined || typeof item[PR.name] === 'string');
            });
        }

        /** Memory Books' prompt file read fresh from the server, or null when it can't be read or isn't its shape. */
        async function readPromptFile() {
            let response;
            try {
                response = await fetch(MB.promptsFile, { method: 'GET', cache: 'no-store', headers: kit.context()[S.context.getRequestHeaders]() });
            } catch (e) {
                return null;
            }
            if (!response.ok) return null;
            let doc;
            try {
                doc = JSON.parse(await response.text());
            } catch (e) {
                return null;
            }
            return validPromptFile(doc) ? doc : null;
        }

        /** Saves [doc] whole as Memory Books does (indented JSON, base64, SillyTavern's file upload); true when the server took it. */
        async function uploadPromptFile(doc) {
            const bytes = new TextEncoder().encode(JSON.stringify(doc, null, 2));
            let binary = '';
            bytes.forEach(function (b) { binary += String.fromCharCode(b); });
            const response = await fetch(PR.uploadPath, {
                method: 'POST',
                headers: kit.context()[S.context.getRequestHeaders](),
                body: JSON.stringify({ name: PR.fileName, data: btoa(binary) }),
            });
            return response.ok;
        }

        /** Profile names per prompt key: a profile uses its `preset`, unless an old custom prompt of its own wins. */
        async function promptUsers() {
            const own = ownSettings(kit.context());
            const users = {};
            if (!own) return users;
            const builtinName = await kit.translate(F.builtinName[0], F.builtinName[1]);
            profileList(own).forEach(function (p) {
                if (!p || typeof p !== 'object') return;
                const legacy = typeof p[F.legacyPrompt] === 'string' && p[F.legacyPrompt].trim() !== '';
                const key = p[F.prompt];
                if (legacy || typeof key !== 'string' || key === '') return;
                (users[key] = users[key] || []).push(p[F.builtin] === true ? builtinName : String(p[F.name] || ''));
            });
            return users;
        }

        /**
         * The prompts as Memory Books lists them: the file's entries, newest first, each with its
         * `text`, then every built-in without an entry (no `text`: the page can't read it). Each
         * says whether it is a `builtin` and which profiles use it (`usedBy`).
         */
        async function promptsView(doc) {
            const users = await promptUsers();
            const entries = doc[PR.overrides];
            const out = Object.keys(entries).map(function (key) {
                const item = entries[key];
                const named = typeof item[PR.name] === 'string' && item[PR.name].trim() !== '';
                return { key: key, item: item, named: named, created: Date.parse(item[PR.created]) || 0 };
            }).sort(function (a, b) {
                return b.created - a.created;
            });
            const view = [];
            for (const p of out) {
                const builtin = hasOwn(PR.builtins, p.key);
                const name = p.named ? p.item[PR.name] : builtin ? await kit.translate(PR.builtins[p.key][0], PR.builtins[p.key][1]) : p.key;
                view.push({ key: p.key, name: name, text: p.item[PR.text], builtin: builtin, usedBy: users[p.key] || [] });
            }
            for (const key of Object.keys(PR.builtins)) {
                if (hasOwn(entries, key)) continue;
                const name = await kit.translate(PR.builtins[key][0], PR.builtins[key][1]);
                view.push({ key: key, name: name, builtin: true, usedBy: users[key] || [] });
            }
            return view;
        }

        /** Runs [work] and posts its result as `memoryPrompts` tagged [requestId]; `failed` when it throws. */
        function answerPrompts(requestId, name, work) {
            Promise.resolve().then(work).then(function (result) {
                kit.post('memoryPrompts', Object.assign({ requestId: requestId }, result));
            }, function (e) {
                kit.postError(name + ' failed: ' + e, name);
                kit.post('memoryPrompts', { requestId: requestId, ok: false, error: 'failed' });
            });
        }

        /**
         * Answers `memoryPrompts` tagged [requestId]: every prompt with its text and users, read
         * fresh, and the whole file as read (`file`, the app's copy on the phone); `unreadable` when
         * the file can't be read or isn't Memory Books' shape.
         */
        function requestMemoryPrompts(requestId) {
            answerPrompts(requestId, 'requestMemoryPrompts', async function () {
                const doc = await readPromptFile();
                if (!doc) return { ok: false, error: 'unreadable' };
                return { ok: true, checked: await checkedVersion(PR.versions), prompts: await promptsView(doc), file: doc };
            });
        }

        /**
         * Changes the prompt file with [change], on the file read fresh just before, and writes it
         * back whole: every other entry and field stays exactly as read. [change] gets the entries
         * and the time now, and answers an error name or an object added to the answer. Nothing is
         * written when the version wasn't checked (`unchecked`), the file can't be read or isn't
         * Memory Books' shape (`unreadable`: a failed read never becomes a fresh file), or [change]
         * refuses. A written file answers `written` (Memory Books' copy in this page is now old),
         * with the file as written (`file`) and as read before the change (`before`).
         */
        function writePrompts(requestId, name, change) {
            answerPrompts(requestId, name, function () {
                const run = promptWrites.then(async function () {
                    if (!(await checkedVersion(PR.versions))) return { ok: false, error: 'unchecked' };
                    const doc = await readPromptFile();
                    if (!doc) return { ok: false, error: 'unreadable' };
                    // The file as read, before the change: the app checks it for a reset (MB54).
                    const before = JSON.parse(JSON.stringify(doc));
                    const result = change(doc[PR.overrides], new Date().toISOString());
                    if (typeof result === 'string') return { ok: false, error: result };
                    if (!(await uploadPromptFile(doc))) return { ok: false, error: 'failed' };
                    return Object.assign({ ok: true, checked: true, written: true, prompts: await promptsView(doc), file: doc, before: before }, result || {});
                });
                promptWrites = run.catch(function () {});
                return run;
            });
        }

        /** [value] trimmed when it is a string with more than spaces, else null. */
        function filled(value) {
            return typeof value === 'string' && value.trim() !== '' ? value.trim() : null;
        }

        /** A key for [name] as Memory Books makes one, not used by an entry or a built-in. */
        function newPromptKey(name, entries) {
            const base = name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').substring(0, PR.slugMax) || 'prompt';
            let key = base;
            for (let n = 2; hasOwn(entries, key) || hasOwn(PR.builtins, key); n++) key = base + '-' + n;
            return key;
        }

        /**
         * Saves prompt [key]'s [name] and [text] (both trimmed, neither empty: `invalid`); `gone` when
         * it has no entry. With [loadedText] (the text the editor opened with, and [loadedName] its
         * name), `changed` when the file's entry no longer has them: saved elsewhere since.
         */
        function saveMemoryPrompt(requestId, key, name, text, loadedText, loadedName) {
            writePrompts(requestId, 'saveMemoryPrompt', function (entries, now) {
                const newName = filled(name);
                const newText = filled(text);
                if (!newName || !newText) return 'invalid';
                if (typeof key !== 'string' || !hasOwn(entries, key)) return 'gone';
                const entry = entries[key];
                if (typeof loadedText === 'string' && (entry[PR.text] !== loadedText
                    || (filled(entry[PR.name]) && typeof loadedName === 'string' && entry[PR.name] !== loadedName))) {
                    return 'changed';
                }
                entries[key][PR.text] = newText;
                entries[key][PR.name] = newName;
                entries[key][PR.updated] = now;
                return null;
            });
        }

        /**
         * A new prompt with the text of prompt [key] (or [text], when filled), named [name] (Memory
         * Books' copy name when [name] is empty), under a new key; answers with `created`, its key.
         */
        function copyMemoryPrompt(requestId, key, name, text) {
            writePrompts(requestId, 'copyMemoryPrompt', function (entries, now) {
                if (typeof key !== 'string' || !hasOwn(entries, key)) return 'gone';
                const source = entries[key];
                const sourceName = typeof source[PR.name] === 'string' && source[PR.name].trim() ? source[PR.name] : key;
                const newName = filled(name) || sourceName + PR.copySuffix;
                const newKey = newPromptKey(newName, entries);
                const copy = {};
                copy[PR.name] = newName;
                copy[PR.text] = filled(text) || source[PR.text];
                copy[PR.created] = now;
                entries[newKey] = copy;
                return { created: newKey };
            });
        }

        /** Removes prompt [key]'s entry (a built-in then has its original text again); `gone` when it has none. */
        function deleteMemoryPrompt(requestId, key) {
            writePrompts(requestId, 'deleteMemoryPrompt', function (entries) {
                if (typeof key !== 'string' || !hasOwn(entries, key)) return 'gone';
                delete entries[key];
                return null;
            });
        }

        /**
         * Replaces every prompt in the file with those of [file] (the app's copy, a whole prompt
         * file), on the file read fresh, through the same checks and upload as every write;
         * `invalid` when [file] isn't Memory Books' shape.
         */
        function restoreMemoryPrompts(requestId, file) {
            writePrompts(requestId, 'restoreMemoryPrompts', function (entries) {
                if (!validPromptFile(file)) return 'invalid';
                const saved = file[PR.overrides];
                Object.keys(entries).forEach(function (key) { delete entries[key]; });
                Object.keys(saved).forEach(function (key) { entries[key] = saved[key]; });
                return null;
            });
        }

        // ---- Choosing messages

        const K = MB.picking;
        let picking = null;

        /** Takes taps on the chat's messages for the app; [firstLabel] / [lastLabel] tag the range's ends. */
        function startPicking(firstLabel, lastLabel) {
            stopPicking();
            const onTap = function (event) {
                const target = event.target;
                const message = target && typeof target.closest === 'function' ? target.closest(S.chatScreen.message) : null;
                if (!message || !message.closest(K.chat)) return;
                event.preventDefault();
                event.stopImmediatePropagation();
                const id = Number(message.getAttribute(S.chatScreen.messageIdAttr));
                if (Number.isInteger(id)) kit.post('messagePicked', { id: id });
            };
            picking = { onTap: onTap, labels: [String(firstLabel), String(lastLabel)], shown: null, observer: null };
            document.addEventListener('click', onTap, true);
            document.body.classList.add(K.mode);
            // Messages SillyTavern draws while picking (more loaded, a new one) get their marks too.
            const chat = document.querySelector(K.chat);
            if (chat && typeof MutationObserver === 'function') {
                picking.observer = new MutationObserver(function () { if (picking && picking.shown) mark(picking.shown); });
                picking.observer.observe(chat, { childList: true });
            }
        }

        /**
         * Marks messages [first]–[last] (either may be null): the ends with their tag, those between
         * highlighted, and every message inside one of [faded] (`[start, end]` pairs) faded.
         */
        function showPicked(first, last, faded) {
            if (!picking) return;
            picking.shown = { first: first, last: last, faded: Array.isArray(faded) ? faded : [] };
            mark(picking.shown);
        }

        function mark(shown) {
            document.querySelectorAll(K.chat + ' ' + S.chatScreen.message).forEach(function (element) {
                const id = Number(element.getAttribute(S.chatScreen.messageIdAttr));
                const isFirst = id === shown.first;
                const isLast = id === shown.last && shown.last !== shown.first;
                element.classList.toggle(K.first, isFirst);
                element.classList.toggle(K.last, isLast);
                element.classList.toggle(K.between, shown.first !== null && shown.last !== null && id > shown.first && id < shown.last);
                element.classList.toggle(K.faded, shown.faded.some(function (range) { return id >= range[0] && id <= range[1]; }));
                const card = element.querySelector(K.card);
                if (!card) return;
                if (isFirst || isLast) card.setAttribute(K.label, picking.labels[isFirst ? 0 : 1]);
                else card.removeAttribute(K.label);
            });
        }

        /** Ends picking: SillyTavern's own taps come back and every mark goes. */
        function stopPicking() {
            if (picking) {
                document.removeEventListener('click', picking.onTap, true);
                if (picking.observer) picking.observer.disconnect();
                picking = null;
            }
            document.body.classList.remove(K.mode);
            [K.first, K.last, K.between, K.faded].forEach(function (name) {
                document.querySelectorAll('.' + name).forEach(function (element) { element.classList.remove(name); });
            });
            document.querySelectorAll('[' + K.label + ']').forEach(function (element) { element.removeAttribute(K.label); });
        }

        return {
            actions: {
                requestChatDisplay: requestChatDisplay,
                setChatDisplay: setChatDisplay,
                requestMemoryBooksSettings: requestMemoryBooksSettings,
                setMemoryBooksSetting: setMemoryBooksSetting,
                saveMemoryBooksProfile: saveMemoryBooksProfile,
                createMemoryBooksProfile: createMemoryBooksProfile,
                setDefaultMemoryBooksProfile: setDefaultMemoryBooksProfile,
                deleteMemoryBooksProfile: deleteMemoryBooksProfile,
                requestMemoryPrompts: requestMemoryPrompts,
                saveMemoryPrompt: saveMemoryPrompt,
                copyMemoryPrompt: copyMemoryPrompt,
                deleteMemoryPrompt: deleteMemoryPrompt,
                restoreMemoryPrompts: restoreMemoryPrompts,
                startPicking: startPicking,
                showPicked: showPicked,
                stopPicking: stopPicking,
                makeMemory: makeMemory,
                answerMemoryPreview: answerMemoryPreview,
                cancelMemoryJob: cancelMemoryJob,
                retryMemoryJob: retryMemoryJob,
                requestMemoryBook: requestMemoryBook,
                requestMemories: requestMemories,
            },
            onReady: onReady,
            busy: memoryBusy,
            /** Calls [fn] once, at Memory Books' next jobs change or lorebook save. */
            onChange: function (fn) { busyWaiters.push(fn); },
        };
    });
})();
