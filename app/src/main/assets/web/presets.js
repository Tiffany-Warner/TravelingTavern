// TravelingTavern bridge part for Presets (Settings → Presets): SillyTavern's Chat Completion presets. Injected by
// the app before bridge.js, which calls the factory below once with its kit and adds the returned actions to
// window.__ttBridge. After app-prompts.js, whose settings save it uses. SillyTavern's names come only from
// window.__ttSelectors (st-selectors.js).
//
// A file from the phone comes in through character-import.js's pieces and is always added, under a free name. Its text
// rules (SillyTavern's regex scripts) stay off unless the user turned them on.
//
// Picking a preset here never changes the connection (API, model, address, key), which SillyTavern's own presets
// carry too. What counts as connection is SillyTavern's own list. Nothing here asks the model for anything.
//
// A preset's name and content are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** For the switch itself with the wait for the connection. Shorter than the app's own wait. */
    const PICK_LIMIT_MS = 18000;
    /** How much of it goes to the connection coming back. Without it the preset is in use all the same. */
    const RECONNECT_LIMIT_MS = 10000;
    /** For saving the copy, before the switch. */
    const COPY_LIMIT_MS = 18000;
    /** For the whole rename. Shorter than the app's own wait. */
    const RENAME_LIMIT_MS = 28000;
    const READ_LIMIT_MS = 14000;
    /** For adding a file, once the page has it. The app gives up on all of it after 2 minutes and then stops this too. */
    const ADD_LIMIT_MS = 118000;
    /** For turning text rules on or off. Shorter than the app's own wait. */
    const RULES_LIMIT_MS = 14000;
    const POST_DELAY_MS = 100;
    /** SillyTavern cuts a file's name at 255 bytes, without asking and also when that makes it another preset's. Leaves room for `.json` and the ending of its temporary file. */
    const NAME_LIMIT_BYTES = 235;
    /** How long after a pick SillyTavern's own notice about text rules may still come. */
    const NOTICE_WAIT_MS = 2000;
    const COPY_SUFFIX = ' (my changes)';
    /** The copy's name when the settings belong to no preset. */
    const COPY_NAME = 'My settings';

    function isObject(value) {
        return !!value && typeof value === 'object' && !Array.isArray(value);
    }

    function hasOwn(object, key) {
        return Object.prototype.hasOwnProperty.call(object, key);
    }

    /** Rejects when [promise] takes longer than [deadline]. */
    function until(deadline, promise) {
        let timer = null;
        const limit = new Promise(function (resolve, reject) {
            timer = setTimeout(function () { reject(new Error('Too late')); }, Math.max(0, deadline - Date.now()));
        });
        return Promise.race([promise, limit]).finally(function () { clearTimeout(timer); });
    }

    /** On Windows, names that differ only in capital letters are one file. */
    function sameFile(a, b) {
        return a.normalize('NFC').toLowerCase() === b.normalize('NFC').toLowerCase();
    }

    /** As SillyTavern compares a new name with the old one: neither capital letters nor accents count. */
    function sameButForMarks(a, b) {
        const plain = function (text) { return text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase(); };
        return plain(a) === plain(b);
    }

    const parts = window.__ttBridgeParts = window.__ttBridgeParts || [];
    parts.push(function (kit) {
        const S = window.__ttSelectors;
        const P = S.presets;
        const A = S.apiConnection;

        /** One pick or rename at a time. */
        let isRunning = false;
        /** SillyTavern's default prompts as they were at the start: it puts them in the settings themselves, where the user can edit them. */
        let defaultPrompts = [];
        /** The last rename, for [requestRenameOutcome]: what was typed and the name that made. */
        let lastRename = null;

        // ---- SillyTavern's presets, in the page and on the server

        function managerOf(ctx) {
            const manager = ctx[P.getManager](P.api);
            if (!manager) throw new Error('No preset manager');
            return manager;
        }

        function settingsOf(ctx) {
            return ctx[A.chatSettings];
        }

        /** The page's own copy of preset [name], as last saved; undefined when there is none. */
        function savedPreset(ctx, name) {
            const list = managerOf(ctx)[P.manager.list]();
            const names = list[P.manager.listNames];
            return hasOwn(names, name) ? list[P.manager.listPresets][names[name]] : undefined;
        }

        /**
         * The preset in use, or null when the settings name one that isn't there. The dropdown has to agree: a preset
         * that was added after the settings lost theirs, under the same name, was never applied.
         */
        function inUse(ctx) {
            const name = settingsOf(ctx)[P.inUse];
            const isThere = typeof name === 'string' && savedPreset(ctx, name) !== undefined;
            return isThere && managerOf(ctx)[P.manager.selectedName]() === name ? name : null;
        }

        /**
         * POSTs [body]; ends at [deadline] or when [signal] says so, also while the answer is read. The answer's
         * JSON, or null for a status that isn't 2xx.
         */
        async function send(ctx, path, body, deadline, signal) {
            const abort = new AbortController();
            const stop = function () { abort.abort(); };
            const timer = setTimeout(stop, Math.max(0, deadline - Date.now()));
            if (signal && signal.aborted) stop();
            if (signal) signal.addEventListener('abort', stop);
            try {
                const response = await kit.postJson(ctx, path, body, abort.signal);
                return response.ok ? await response.json() : null;
            } finally {
                clearTimeout(timer);
                if (signal) signal.removeEventListener('abort', stop);
            }
        }

        /** Every name in the page's list, in its order and exactly as saved: SillyTavern's own list of them loses double spaces. */
        function namesInPage() {
            return Array.from(document.querySelector(P.dropdown).options, function (option) { return option.textContent; });
        }

        /** Every preset on the server now: `{ names, texts }`, in the same order. Throws when they can't be read. */
        async function readServer(ctx, deadline) {
            const answer = await send(ctx, S.api.settings, {}, deadline);
            const names = answer && answer[P.serverNames];
            const texts = answer && answer[P.serverTexts];
            if (!Array.isArray(names) || !Array.isArray(texts) || names.length !== texts.length) throw new Error('Presets not read');
            return { names: names, texts: texts };
        }

        /** [name] as SillyTavern's server would write it; '' when nothing is left of it. */
        async function cleanName(ctx, name, deadline) {
            if (!name.trim()) return '';
            const answer = await send(ctx, P.cleanNamePath, { fileName: name.trim() }, deadline);
            if (!answer || typeof answer.fileName !== 'string') throw new Error('Name not checked');
            return withoutEnd(answer.fileName.trim());
        }

        /** [name] without the dots and spaces at its end, which SillyTavern leaves out of a file's name, also after cutting it. */
        function withoutEnd(name) {
            return name.replace(/[. ]+$/, '');
        }

        /** [name] with [ending], cut in front of it so that SillyTavern keeps all of it: it cuts file names by bytes. */
        function fitted(name, ending) {
            const letters = Array.from(name);
            const whole = function () { return withoutEnd(letters.join('')) + ending; };
            while (letters.length > 0 && new Blob([whole()]).size > NAME_LIMIT_BYTES) letters.pop();
            return whole();
        }

        /** [wanted], or with " (2)", " (3)" … when the server has a preset of that name. [names]: the ones it has, if read already. */
        async function freeName(ctx, wanted, deadline, names) {
            const base = await cleanName(ctx, wanted, deadline);
            if (!base) throw new Error('No name left');
            const taken = names || (await readServer(ctx, deadline)).names;
            let name = fitted(base, '');
            for (let n = 2; taken.some(function (other) { return sameFile(other, name); }); n++) name = fitted(base, ' (' + n + ')');
            return name;
        }

        function addToPage(ctx, name, preset) {
            const list = managerOf(ctx)[P.manager.list]();
            const names = list[P.manager.listNames];
            const presets = list[P.manager.listPresets];
            if (hasOwn(names, name)) {
                presets[names[name]] = preset;
                return;
            }
            presets.push(preset);
            names[name] = presets.length - 1;
            const option = document.createElement('option');
            option.value = String(presets.length - 1);
            option.textContent = name;
            document.querySelector(P.dropdown).appendChild(option);
        }

        function optionOf(ctx, name) {
            const value = String(managerOf(ctx)[P.manager.find](name));
            return Array.from(document.querySelector(P.dropdown).options).find(function (option) { return option.value === value; });
        }

        function removeFromPage(ctx, name) {
            const option = optionOf(ctx, name);
            if (option) option.remove();
            delete managerOf(ctx)[P.manager.list]()[P.manager.listNames][name];
        }

        /** Saves [preset] as [name], which the caller knows is free, and puts it in the page's list. The one in use stays. */
        async function saveUnselected(ctx, name, preset, deadline, signal) {
            const answer = await send(ctx, P.savePath, { apiId: P.api, name: name, preset: preset }, deadline, signal);
            if (!answer || typeof answer.name !== 'string' || !answer.name) throw new Error('Preset not saved');
            addToPage(ctx, answer.name, preset);
            return answer.name;
        }

        // ---- What is connection, and what is changed

        /** SillyTavern's list of what a preset holds. Throws when it can't tell what is connection. */
        async function presetKeys() {
            const keys = (await import(new URL(P.modulePath, location.href).href))[P.keys];
            const isUsable = isObject(keys) && Object.keys(keys).some(function (key) { return keys[key][P.keyIsConnection] === true; });
            if (!isUsable) throw new Error('No preset keys');
            return keys;
        }

        /** Takes everything out of [preset] that would change the connection. */
        function removeConnection(preset, keys) {
            Object.keys(keys).forEach(function (key) { if (keys[key][P.keyIsConnection]) delete preset[key]; });
            P.oldConnectionKeys.forEach(function (key) { delete preset[key]; });
        }

        function isSameValue(a, b) {
            if (typeof a !== 'number' && typeof b !== 'number') return JSON.stringify(a) === JSON.stringify(b);
            const isNumber = function (x) { return typeof x === 'number' || (typeof x === 'string' && x.trim() !== ''); };
            return isNumber(a) && isNumber(b) && Number(a) === Number(b);
        }

        /** SillyTavern itself lowered [now] to the highest the model allows, which its slider [selector] shows. */
        function isLowered(now, saved, selector) {
            const slider = selector ? document.querySelector(selector) : null;
            const max = slider ? Number(slider.max) : 0;
            return max > 0 && Number(now) === max && Number(saved) > max;
        }

        function samePrompt(a, b) {
            return Object.keys(P.promptFields).every(function (field) {
                const missing = P.promptFields[field];
                return isSameValue(a[field] ?? missing, b[field] ?? missing);
            });
        }

        /** Prompt [prompt] of the settings, which the preset doesn't have, was put there by SillyTavern. */
        function isAddedBySillyTavern(prompt) {
            if (prompt[P.promptMarker] || !prompt[P.promptText]) return true;
            return defaultPrompts.some(function (own) { return own[P.promptId] === prompt[P.promptId] && samePrompt(own, prompt); });
        }

        function byId(prompts) {
            const map = new Map(prompts.map(function (prompt) { return [prompt[P.promptId], prompt]; }));
            if (map.size !== prompts.length || map.has(undefined)) throw new Error('Prompts of an unknown shape');
            return map;
        }

        function samePrompts(now, saved) {
            const nowById = byId(now);
            const savedById = byId(saved);
            return saved.every(function (prompt) {
                const current = nowById.get(prompt[P.promptId]);
                return !!current && samePrompt(current, prompt);
            }) && now.every(function (prompt) { return savedById.has(prompt[P.promptId]) || isAddedBySillyTavern(prompt); });
        }

        /** The order and which prompts are on, without those that aren't in [prompts]: SillyTavern drops them. */
        function orderOf(preset) {
            const own = preset[P.promptOrder].find(function (list) { return String(list[P.orderCharacter]) === String(P.orderCharacterId); });
            if (!own) throw new Error('No prompt order');
            const prompts = Array.isArray(preset[P.prompts]) ? byId(preset[P.prompts]) : null;
            return own[P.order]
                .filter(function (entry) { return !prompts || prompts.has(entry[P.promptId]); })
                .map(function (entry) { return [entry[P.promptId], entry[P.promptIsOn] === true]; });
        }

        /** Whether [preset] replaces setting [key], under its own name or an old one. */
        function replaces(preset, key) {
            return hasOwn(preset, key) || Object.keys(P.oldKeys).some(function (old) { return P.oldKeys[old] === key && hasOwn(preset, old); });
        }

        /**
         * Whether switching from preset [saved] to [wanted] would lose something that is in [now] only: the
         * settings as a preset. Only what both presets have counts; the connection doesn't. What can't be told counts
         * as a change.
         */
        function wouldLoseChanges(keys, now, saved, wanted) {
            if (!isObject(saved)) return true;
            try {
                return Object.keys(keys).some(function (key) {
                    if (keys[key][P.keyIsConnection] || key === P.extensions || !hasOwn(saved, key) || !replaces(wanted, key)) return false;
                    if (key === P.prompts) return !samePrompts(now[key], saved[key]);
                    if (key === P.promptOrder) return JSON.stringify(orderOf(now)) !== JSON.stringify(orderOf(saved));
                    return !isSameValue(now[key], saved[key]) && !isLowered(now[key], saved[key], keys[key][P.keySelector]);
                });
            } catch (e) {
                return true;
            }
        }

        // ---- Picking one

        /** A preset's text rules as they are in the file, also those that are off in it. */
        function rulesOf(preset) {
            const extensions = isObject(preset) ? preset[P.extensions] : null;
            const scripts = isObject(extensions) ? extensions[P.scripts] : null;
            return Array.isArray(scripts) ? scripts : [];
        }

        /** How many of [preset]'s text rules aren't switched off in the file. */
        function countRules(preset) {
            return rulesOf(preset).filter(function (rule) { return isObject(rule) && !rule[P.scriptIsOff]; }).length;
        }

        /** Whether [name]'s text rules may run. */
        function areRulesOn(ctx, name) {
            const allowed = (ctx[S.context.extensionSettings] || {})[P.allowedList];
            const names = isObject(allowed) ? allowed[P.api] : null;
            return Array.isArray(names) && names.indexOf(name) >= 0;
        }

        /** Whether preset [name] changes text in the chat now, or would when it is used. */
        function hasRulesOn(ctx, name) {
            return name !== null && areRulesOn(ctx, name) && countRules(savedPreset(ctx, name)) > 0;
        }

        /**
         * Draws the open chat again, for text rules that began or stopped to count. Not while a message is being
         * written or edited: the next time the chat opens it is drawn anew anyway.
         */
        async function redrawChat() {
            try {
                const first = document.querySelector(S.dom.chat + ' ' + S.chatScreen.message);
                const index = first ? Number(first.getAttribute(S.chatScreen.messageIdAttr)) : NaN;
                const isInUse = kit.replyRunning(kit.context()) || kit.isEditingMessage() || kit.chatLoading() || kit.chatIncomplete();
                if (!Number.isInteger(index) || isInUse) return;
                await (await kit.scriptModule())[P.redraw]({ startIndex: index, fade: false });
            } catch (e) {
                kit.postError('Chat not redrawn: ' + (e && e.name));
            }
        }

        /**
         * Takes away SillyTavern's notice that the chat has to be reloaded for preset [name]'s text rules: the chat is
         * drawn anew here. Watches until a moment after the returned function is called.
         */
        function hideReloadNotice(name) {
            const T = S.toasts;
            const old = new WeakSet(document.querySelectorAll(T.info));
            const watcher = new MutationObserver(function () {
                document.querySelectorAll(T.info).forEach(function (notice) {
                    const title = notice.querySelector(T.title);
                    if (!old.has(notice) && title && title.textContent.indexOf("'" + name + "'") >= 0) notice.remove();
                });
            });
            watcher.observe(document.body, { childList: true, subtree: true });
            return function () { setTimeout(function () { watcher.disconnect(); }, NOTICE_WAIT_MS); };
        }

        /** SillyTavern would ask about a preset's text rules in a pop-up nobody sees. They stay as they were: on or off. */
        function noteRulesAsked(ctx, name, preset) {
            if (rulesOf(preset).length > 0) ctx[S.characterImport.accountStorage].setItem(P.askedKey + name, 'true');
        }

        /**
         * Selects preset [name] and resolves once SillyTavern has applied it, without what is connection. The user's
         * own setting for that is off only until then. The connection is also taken out of the copy SillyTavern
         * applies, so a switch that a slow listener holds past [deadline] can't bring it in later.
         */
        async function selectWithoutConnection(ctx, name, keys, deadline) {
            const manager = managerOf(ctx);
            const settings = settingsOf(ctx);
            const events = ctx[S.context.eventSource];
            const types = ctx[S.context.eventTypes];
            const value = manager[P.manager.find](name);
            const bound = settings[P.bindConnection];
            if (value === undefined || typeof bound !== 'boolean') throw new Error('Preset can\'t be selected');
            let applying = null;
            let isApplied = false;
            let onApplied = null;
            // The first to hear of the copy, and the last to touch it: SillyTavern saves some old presets from it.
            const onApplying = function (event) { if (event && event.presetName === name) applying = event.preset; };
            const onLastApplying = function () { if (applying) removeConnection(applying, keys); };
            const applied = new Promise(function (resolve) {
                onApplied = function () {
                    if (manager[P.manager.selectedName]() !== name) return;
                    settings[P.bindConnection] = bound;
                    isApplied = true;
                    resolve();
                };
            });
            events[S.context.listenFirst](types[P.applying], onApplying);
            events[S.context.listenLast](types[P.applying], onLastApplying);
            events[S.context.listenFirst](types[P.applied], onApplied);
            try {
                settings[P.bindConnection] = false;
                const selected = Promise.resolve(manager[P.manager.select](value)).then(function () { return applied; });
                await until(deadline, Promise.race([applied, selected]));
            } finally {
                settings[P.bindConnection] = bound;
                if (!isApplied) {
                    onLastApplying();
                    // A save in between may have the setting as it was for the switch.
                    ctx[S.context.saveSettingsDebounced]();
                }
                events.removeListener(types[P.applying], onApplying);
                events.removeListener(types[P.applying], onLastApplying);
                events.removeListener(types[P.applied], onApplied);
            }
        }

        /** Resolves once SillyTavern is connected, or after [ms]. */
        function whenConnected(ms) {
            return new Promise(function (resolve) {
                const ctx = kit.context();
                const events = ctx[S.context.eventSource];
                const name = ctx[S.context.eventTypes][S.model.statusChanged];
                let timer = null;
                const check = function () {
                    if (!kit.modelConnected(kit.context())) return;
                    end();
                };
                const end = function () {
                    clearTimeout(timer);
                    events.removeListener(name, check);
                    resolve();
                };
                events.on(name, check);
                timer = setTimeout(end, ms);
                check();
            });
        }

        /**
         * What SillyTavern does after a preset with a connection: the source stays the same, but the chat memory
         * and the temperature go down to what the model allows, and the connection is checked again.
         */
        async function settleModel(wasConnected, deadline) {
            document.querySelector(A.sourceSelect).dispatchEvent(new Event('change', { bubbles: true }));
            if (wasConnected) await whenConnected(Math.max(0, Math.min(RECONNECT_LIMIT_MS, deadline - Date.now())));
        }

        /** Saves the settings as they are now, without the connection, as a new preset. */
        async function saveCopy(ctx, openai, keys, current, deadline) {
            // Loaded first: once the copy is saved, nothing may make it count as failed.
            const rules = current === null ? null : await rulesModule();
            const name = await freeName(ctx, current === null ? COPY_NAME : current + COPY_SUFFIX, deadline);
            const copy = openai[P.currentAsPreset]();
            removeConnection(copy, keys);
            const saved = current === null ? null : savedPreset(ctx, current);
            if (saved && saved[P.extensions]) copy[P.extensions] = structuredClone(saved[P.extensions]);
            const savedAs = await saveUnselected(ctx, name, copy, deadline);
            noteRulesAsked(ctx, savedAs, copy);
            if (rules) setRules(rules, savedAs, rules[P.rulesAllowed](P.api, current));
        }

        function rulesModule() {
            return import(new URL(P.rulesPath, location.href).href);
        }

        /** Turns [name]'s text rules on or off. Off is said too: a deleted preset of that name may have left them on. */
        function setRules(rules, name, isOn) {
            rules[isOn ? P.allowRules : P.disallowRules](P.api, name);
        }

        async function isBusy(ctx) {
            return kit.replyRunning(ctx) || await kit.partWorking();
        }

        /** Why nothing can be done with the presets now, or null. */
        async function blocker(ctx) {
            if (ctx[S.model.mainApi] !== P.api) return 'failed';
            return await isBusy(ctx) ? 'busy' : null;
        }

        /** Null once preset [name] is in use, else why not. See [selectPreset]. */
        async function pick(name, changes) {
            const ctx = kit.context();
            const reason = await blocker(ctx);
            if (reason) return reason;
            const wanted = savedPreset(ctx, name);
            if (wanted === undefined) return 'failed';
            const current = inUse(ctx);
            if (current === name) return null;
            const keys = await presetKeys();
            const openai = await import(new URL(P.modulePath, location.href).href);
            const losesChanges = function () {
                return wouldLoseChanges(keys, openai[P.currentAsPreset](), current === null ? null : savedPreset(ctx, current), wanted);
            };
            if (changes !== 'drop' && losesChanges()) {
                if (changes !== 'keep') return 'unsaved';
                try {
                    const limit = Date.now() + COPY_LIMIT_MS;
                    await until(limit, saveCopy(ctx, openai, keys, current, limit));
                } catch (e) {
                    kit.postError('Preset copy not saved: ' + (e && e.name));
                    return 'copyFailed';
                }
                if (await isBusy(kit.context())) return 'busy';
            }
            const deadline = Date.now() + PICK_LIMIT_MS;
            const wasConnected = kit.modelConnected(kit.context());
            const changesText = hasRulesOn(ctx, current) || hasRulesOn(ctx, name);
            noteRulesAsked(ctx, name, wanted);
            const stopHiding = hideReloadNotice(name);
            try {
                await selectWithoutConnection(ctx, name, keys, deadline);
                await settleModel(wasConnected, deadline);
                if (changesText) await until(deadline, redrawChat()).catch(function () {});
            } finally {
                stopHiding();
            }
            return null;
        }

        // ---- Adding one from a file

        function parsePreset(text) {
            try {
                const preset = JSON.parse(text);
                return isObject(preset) ? preset : null;
            } catch (e) {
                return null;
            }
        }

        /**
         * Adds handed file [requestId] as a preset called [typed], or that with a number when it is taken by now.
         * Nothing is saved unless what counts as connection is known and taken out first. From `presetAdding` on it
         * may be on the server, so then only a clear no is `failed`.
         */
        async function add(requestId, size, typed, useRules) {
            const deadline = Date.now() + ADD_LIMIT_MS;
            const ctx = kit.context();
            const reason = await blocker(ctx);
            if (reason) return { error: reason };
            const file = await kit.handedFile().takeText(requestId, size);
            if (!file) return { error: 'incomplete' };
            const preset = parsePreset(file.text);
            if (!preset) return { error: 'notPreset' };
            const prepare = async function () {
                removeConnection(preset, await presetKeys());
                const rules = await rulesModule();
                const names = (await readServer(ctx, deadline)).names;
                return { rules: rules, names: names, name: await freeName(ctx, typed, deadline, names) };
            };
            const { rules, names, name } = await until(deadline, unlessStopped(file.signal, prepare()));
            // A deleted preset of that name may have left its rules on, also if the answer gets lost.
            setRules(rules, name, false);
            kit.post('presetAdding', { requestId: requestId, name: name, names: names });
            let answer = null;
            try {
                answer = await send(ctx, P.savePath, { apiId: P.api, name: name, preset: preset }, deadline, file.signal);
            } catch (e) {
                return { error: 'unsure' };
            }
            if (!answer || typeof answer.name !== 'string' || !answer.name) return { error: 'failed' };
            try {
                welcome(ctx, rules, answer.name, preset, useRules);
            } catch (e) {
                kit.postError('Preset not put in the list: ' + (e && e.name));
                return { error: 'unsure' };
            }
            return { name: answer.name };
        }

        /** Rejects as soon as [signal] stops it, so nothing else has to wait for what [promise] still does. */
        function unlessStopped(signal, promise) {
            const stopped = new Promise(function (resolve, reject) {
                const stop = function () { reject(new Error('Stopped')); };
                if (signal.aborted) stop();
                signal.addEventListener('abort', stop);
            });
            return Promise.race([promise, stopped]);
        }

        /** Puts [preset], new on the server as [name], in the page. SillyTavern's own question about its rules is answered. */
        function welcome(ctx, rules, name, preset, useRules) {
            addToPage(ctx, name, preset);
            noteRulesAsked(ctx, name, preset);
            setRules(rules, name, useRules);
        }

        /**
         * How an add without an answer ended: [before] are the names there were, [name] the new one's. Only that
         * one new name counts as added; others that are new are put in the list all the same.
         */
        async function findAdded(name, before, useRules) {
            const deadline = Date.now() + READ_LIMIT_MS;
            const ctx = kit.context();
            const server = await readServer(ctx, deadline);
            const added = server.names.filter(function (other) { return before.indexOf(other) < 0; });
            if (added.length === 0) return { error: 'nothing' };
            const rules = await until(deadline, rulesModule());
            added.forEach(function (other) {
                const preset = parsePreset(server.texts[server.names.indexOf(other)]);
                // While something else runs, another new name may be a rename that isn't over: its own end puts it in the list.
                if (preset && savedPreset(ctx, other) === undefined && (other === name || !isRunning)) addToPage(ctx, other, preset);
                if (preset && other === name) welcome(ctx, rules, other, preset, useRules);
            });
            return added.length === 1 && added[0] === name ? { name: name } : { error: 'unsure' };
        }

        // ---- Text rules of one that is there

        /** Null once preset [name]'s rules are on or off as asked, also in SillyTavern's saved settings; else why not, as they were before. */
        async function changeRules(name, isOn) {
            const deadline = Date.now() + RULES_LIMIT_MS;
            const ctx = kit.context();
            const reason = await blocker(ctx);
            if (reason) return reason;
            const preset = savedPreset(ctx, name);
            if (preset === undefined) return 'failed';
            const rules = await until(deadline, rulesModule());
            const wasOn = rules[P.rulesAllowed](P.api, name);
            if (wasOn === isOn) return null;
            noteRulesAsked(ctx, name, preset);
            setRules(rules, name, isOn);
            let isSaved = false;
            try {
                isSaved = await window.__ttSaveSettings(kit, deadline);
            } finally {
                if (!isSaved) setRules(rules, name, wasOn);
            }
            if (isSaved && inUse(kit.context()) === name) redrawChat();
            return isSaved ? null : 'failed';
        }

        // ---- Renaming one

        /**
         * Null once the preset has its new name, else why not. The new file is there, and read back, before anything
         * else changes, and the old one goes last. From the first save on, any doubt ends it with both files there:
         * `both` when that is certain, else `unsure`.
         */
        async function rename(oldName, typed) {
            const deadline = Date.now() + RENAME_LIMIT_MS;
            const ctx = kit.context();
            const reason = await blocker(ctx);
            if (reason) return reason;
            const name = await cleanName(ctx, typed, deadline);
            if (!name) return 'empty';
            if (sameButForMarks(name, oldName)) return 'same';
            const before = await readServer(ctx, deadline);
            const index = before.names.indexOf(oldName);
            if (index < 0) return 'failed';
            if (before.names.some(function (other) { return sameFile(other, name); })) return 'taken';
            const content = JSON.parse(before.texts[index]);
            lastRename = { typed: typed, name: name };
            try {
                return await moveTo(ctx, oldName, name, content, deadline);
            } catch (e) {
                kit.postError('Preset not renamed: ' + (e && e.name));
                return 'unsure';
            }
        }

        async function moveTo(ctx, oldName, name, content, deadline) {
            const answer = await send(ctx, P.savePath, { apiId: P.api, name: name, preset: content }, deadline);
            if (!answer || answer.name !== name) return 'unsure';
            const after = await readServer(ctx, deadline);
            const index = after.names.indexOf(name);
            if (index < 0 || JSON.stringify(JSON.parse(after.texts[index])) !== JSON.stringify(content)) return 'unsure';
            const rules = await until(deadline, rulesModule());
            const hadRulesOn = rules[P.rulesAllowed](P.api, oldName);
            const old = structuredClone(savedPreset(ctx, oldName));
            const keepOld = function () {
                // Not there when it was made on another page since this one was loaded.
                if (old !== undefined) addToPage(ctx, oldName, old);
                setRules(rules, oldName, hadRulesOn);
            };
            try {
                await until(deadline, tell(ctx, P.renaming, oldName, name));
                setRules(rules, name, hadRulesOn);
                if (old !== undefined) moveInPage(ctx, oldName, name);
                moveInProfiles(ctx, oldName, name);
                if (!await window.__ttSaveSettings(kit, deadline) || Date.now() >= deadline) {
                    keepOld();
                    return 'both';
                }
                if (!await remove(ctx, oldName, deadline)) {
                    keepOld();
                    return 'unsure';
                }
            } catch (e) {
                keepOld();
                throw e;
            }
            tell(ctx, P.renamed, oldName, name).catch(function () {});
            return null;
        }

        /** The last step: true once the server says the old file is gone. */
        async function remove(ctx, name, deadline) {
            const abort = new AbortController();
            const timer = setTimeout(function () { abort.abort(); }, Math.max(0, deadline - Date.now()));
            try {
                return (await kit.postJson(ctx, P.deletePath, { apiId: P.api, name: name }, abort.signal)).ok;
            } finally {
                clearTimeout(timer);
            }
        }

        async function tell(ctx, event, oldName, name) {
            await ctx[S.context.eventSource].emit(ctx[S.context.eventTypes][event], { apiId: P.api, oldName: oldName, newName: name });
        }

        /** The same entry under its new name, without selecting it again: that would drop unsaved changes. */
        function moveInPage(ctx, oldName, name) {
            const option = optionOf(ctx, oldName);
            const names = managerOf(ctx)[P.manager.list]()[P.manager.listNames];
            names[name] = names[oldName];
            delete names[oldName];
            if (option) option.textContent = name;
            const settings = settingsOf(ctx);
            if (settings[P.inUse] === oldName) settings[P.inUse] = name;
        }

        /** SillyTavern leaves the old name in connection profiles, which then pick the preset with the most similar one. */
        function moveInProfiles(ctx, oldName, name) {
            const manager = ctx[S.context.extensionSettings][A.profiles.settings];
            const profiles = manager && Array.isArray(manager[A.profiles.list]) ? manager[A.profiles.list] : [];
            profiles.forEach(function (profile) {
                if (profile[P.profileMode] === P.profileModeChat && profile[P.profilePreset] === oldName) profile[P.profilePreset] = name;
            });
        }

        // ---- For the app

        /** The presets with text rules that count: `{ name, count, on }` each. */
        function rulesInPage(ctx) {
            return namesInPage().map(function (name) {
                return { name: name, count: countRules(savedPreset(ctx, name)), on: areRulesOn(ctx, name) };
            }).filter(function (entry) { return entry.count > 0; });
        }

        /** Posts `presets`: the names, their text rules, the one in use (null when it no longer exists) and the API that is on. */
        function sendPresets() {
            try {
                const ctx = kit.context();
                const api = ctx ? ctx[S.model.mainApi] : null;
                // Before SillyTavern has read its settings there is no API yet.
                if (typeof api !== 'string' || !api) return;
                const option = document.querySelector(A.apiSelect + ' option:checked');
                kit.post('presets', {
                    isChatCompletion: api === P.api,
                    apiName: option ? option.textContent.trim() : api,
                    names: namesInPage(),
                    selected: inUse(ctx),
                    rules: rulesInPage(ctx),
                });
            } catch (e) {
                kit.postError('Presets not read: ' + (e && e.name));
            }
        }

        let timer = null;
        function scheduleSend() {
            clearTimeout(timer);
            timer = setTimeout(sendPresets, POST_DELAY_MS);
        }

        /**
         * Runs [action] unless another one runs, and answers `presetResult` tagged [requestId]. The action gives null
         * when it is done, its error, or `{ name }` or `{ error }`. The list goes out before.
         */
        async function answer(requestId, action) {
            let result = 'busy';
            if (!isRunning) {
                isRunning = true;
                try {
                    result = await action();
                } catch (e) {
                    kit.postError('Preset action failed: ' + (e && e.name));
                    result = 'failed';
                } finally {
                    isRunning = false;
                }
            }
            const fields = typeof result === 'string' ? { error: result } : result || {};
            sendPresets();
            kit.post('presetResult', Object.assign({ requestId: requestId, ok: !fields.error }, fields));
        }

        /**
         * Uses preset [name], leaving the connection as it is. [changes] says what to do with settings that were
         * changed and never saved: null answers `unsaved` with nothing changed, `keep` saves them as a new preset
         * first, `drop` lets them go. Else `busy`, `copyFailed` (nothing switched) or `failed`.
         */
        function selectPreset(requestId, name, changes) {
            answer(requestId, function () { return pick(name, changes); });
        }

        /** Gives preset [oldName] the name [typed]. Errors: `empty`, `same`, `taken`, `busy` or `failed` with nothing changed, `both`, `unsure`. */
        function renamePreset(requestId, oldName, typed) {
            answer(requestId, function () { return rename(oldName, typed); });
        }

        /**
         * How a rename that wasn't sure ended: reads the server's list, brings the page's in line and answers
         * `presetNames` tagged [requestId]: whether each of the two names is there. Not ok when it can't be read.
         */
        async function requestRenameOutcome(requestId, oldName, typed) {
            const result = { requestId: requestId, ok: false };
            try {
                const ctx = kit.context();
                const deadline = Date.now() + READ_LIMIT_MS;
                const name = lastRename && lastRename.typed === typed ? lastRename.name : await cleanName(ctx, typed, deadline);
                const server = await readServer(ctx, deadline);
                result.hasOld = server.names.indexOf(oldName) >= 0;
                result.hasNew = server.names.indexOf(name) >= 0;
                result.ok = true;
                if (!isRunning) matchPage(ctx, server, oldName, name);
            } catch (e) {
                kit.postError('Presets not read: ' + (e && e.name));
            }
            sendPresets();
            kit.post('presetNames', result);
        }

        function matchPage(ctx, server, oldName, name) {
            const index = server.names.indexOf(name);
            if (index >= 0 && savedPreset(ctx, name) === undefined) addToPage(ctx, name, JSON.parse(server.texts[index]));
            if (index >= 0 && server.names.indexOf(oldName) < 0 && inUse(ctx) !== oldName) removeFromPage(ctx, oldName);
        }

        /**
         * Adds the file that was handed over under [requestId], [size] bytes long, as a preset called [name], without
         * using it. [useRules]: whether its text rules may run. Posts `presetAdding` with the name it gets and the
         * names there are, right before it is sent. Then `presetResult` with its `name`, or `unsure` when it isn't known
         * whether it was saved. Nothing was saved: `incomplete`, `notPreset`, `busy` or `failed`.
         */
        async function addPreset(requestId, size, name, useRules) {
            await answer(requestId, function () { return add(requestId, size, name, useRules === true); });
            kit.handedFile().free(requestId);
        }

        /**
         * How an add that wasn't sure ended, see [findAdded]. Answers `presetResult`: its `name`, `nothing`, `unsure` or
         * `failed` (not read). Beside other actions: it also looks after a cancelled add, when the user goes on.
         */
        async function requestAddOutcome(requestId, name, before, useRules) {
            let result = { error: 'failed' };
            try {
                result = await findAdded(name, before, useRules === true);
            } catch (e) {
                kit.postError('Presets not read: ' + (e && e.name));
            }
            sendPresets();
            kit.post('presetResult', Object.assign({ requestId: requestId, ok: !result.error }, result));
        }

        /** Answers `presetRules` tagged [requestId]: preset [name]'s text rules as in its file, and whether they may run. */
        function requestPresetRules(requestId, name) {
            const result = { requestId: requestId, ok: false };
            try {
                const ctx = kit.context();
                const preset = savedPreset(ctx, name);
                if (preset !== undefined) Object.assign(result, { ok: true, rules: rulesOf(preset), on: areRulesOn(ctx, name) });
            } catch (e) {
                kit.postError('Text rules not read: ' + (e && e.name));
            }
            kit.post('presetRules', result);
        }

        /** Turns preset [name]'s text rules on or off; its file stays as it is. Errors: `busy` or `failed`, nothing changed. */
        function setPresetRules(requestId, name, isOn) {
            answer(requestId, function () { return changeRules(name, isOn === true); });
        }

        let isListening = false;
        function onReady(ctx) {
            sendPresets();
            if (isListening) return;
            isListening = true;
            const types = ctx[S.context.eventTypes];
            P.events.forEach(function (key) { if (types[key]) ctx[S.context.eventSource].on(types[key], scheduleSend); });
            import(new URL(P.promptsPath, location.href).href).then(function (module) {
                defaultPrompts = structuredClone(module[P.defaultPrompts].prompts);
            }).catch(function (e) { kit.postError('Default prompts not read: ' + (e && e.name)); });
        }

        return {
            onReady: onReady,
            actions: {
                requestPresets: sendPresets, selectPreset: selectPreset, renamePreset: renamePreset, requestRenameOutcome: requestRenameOutcome,
                addPreset: addPreset, requestAddOutcome: requestAddOutcome, requestPresetRules: requestPresetRules, setPresetRules: setPresetRules,
            },
        };
    });
})();
