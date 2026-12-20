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
            kit.post('memoryPreview', {
                id: shown.id,
                title: fields.title.value,
                content: fields.content.value,
                keywords: splitKeywords(fields.keywords.value),
                titleLocked: shown.locked,
                scene: sceneInfo(dialog),
                chat: chat,
            });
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
        function sceneInfo(dialog) {
            const lines = dialog.querySelectorAll(P.sceneLines);
            const info = {};
            const range = lines[0] ? /(\d+|\?)\s*-\s*(\d+|\?)\s*\((\d+|\?)/.exec(lines[0].textContent || '') : null;
            if (range) {
                info.start = sceneNumber(range[1]);
                info.end = sceneNumber(range[2]);
                info.count = sceneNumber(range[3]);
            }
            const profile = lines[1] ? /:\s*(.+)$/.exec((lines[1].textContent || '').trim()) : null;
            if (profile && profile[1].trim()) info.profile = profile[1].trim();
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
            const shownChat = jobs.length ? chat : null;
            const key = JSON.stringify({
                chat: shownChat,
                jobs: jobs.map(function (job) { return Object.assign({}, job, { elapsed: undefined }); }),
            });
            if (key === lastJobs) return;
            lastJobs = key;
            kit.post('memoryJobs', { chat: shownChat, jobs: jobs });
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
                Promise.resolve(command.callback({}, scene ? start + '-' + end : '')).catch(function (e) {
                    kit.postError('makeMemory failed: ' + e, 'makeMemory');
                });
                kit.post('memoryJobResult', { requestId: requestId, ok: true });
            } catch (e) {
                kit.postError('makeMemory failed: ' + e, 'makeMemory');
                kit.post('memoryJobResult', { requestId: requestId, ok: false, error: 'failed' });
            }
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
        };
    });
})();
