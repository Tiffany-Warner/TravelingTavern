// TravelingTavern JS bridge — injected into SillyTavern by the app after every page load.
// Posts typed JSON messages to Kotlin through the `TravelingTavern` web message listener
// and exposes window.__ttBridge for Kotlin to call. SillyTavern names come only from
// window.__ttSelectors (st-selectors.js).
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const VERSION = 1;
    const READY_TIMEOUT_MS = 60000;
    const READY_POLL_MS = 250;
    /** Debounce for re-posting a list (characters, lorebooks, personas) after SillyTavern events. */
    const LIST_DEBOUNCE_MS = 300;
    const PREVIEW_MAX_CHARS = 200;
    const SETTLE_POLL_MS = 100;
    const SETTLE_MAX_MS = 2000;
    const S = window.__ttSelectors;
    const port = window.TravelingTavern;

    function post(type, payload) {
        if (!port) return;
        const message = Object.assign({ v: VERSION, type: type }, payload || {});
        try {
            port.postMessage(JSON.stringify(message));
        } catch (e) {
            // Nothing else to report to: the channel itself failed.
        }
    }

    /**
     * Reports an error. [source], optional: the command it belongs to, so Kotlin can end a wait on
     * its own command's error only (`selectCharacter`, `recentChats`).
     */
    function postError(message, source) {
        const payload = { message: String(message) };
        if (source) payload.source = source;
        post('error', payload);
    }

    /** How long the interrupt's save watch stays armed at most (the app waits far less). */
    const SAVE_WATCH_MAX_MS = 10000;
    let saveWatch = null;

    /** [url]'s path as in st-selectors.js (lower case, no trailing slash), or null. */
    function pathOf(url) {
        try {
            return new URL(url, location.href).pathname.toLowerCase().replace(/\/+$/, '');
        } catch (e) {
            return null;
        }
    }

    function isChatSave(entry) {
        return S.api.chatSaves.indexOf(pathOf(entry.name)) >= 0;
    }

    /** When the page asked for the chat save [entry] (performance.now()): compress-saves.js sends it a moment later. */
    function saveAskedAt(entry) {
        const saves = window.__ttCompressSaves;
        return saves ? saves.askedAt(entry.startTime) : entry.startTime;
    }

    /**
     * The chat save [entry] is over and was asked for at [from] or later. One the server answered with 415 isn't over:
     * compress-saves.js sends it once more, plain.
     */
    function isSaveSince(entry, from) {
        if (!isChatSave(entry) || (window.__ttCompressSaves && entry.responseStatus === 415)) return false;
        return saveAskedAt(entry) >= from;
    }

    /**
     * Calls [onSaved] once, when the page's own chat save request that was asked for after this call
     * has completed (any status), or never; disarms itself after [maxMs]. Returns the disarm
     * function, or null without PerformanceObserver.
     */
    function observeChatSave(onSaved, maxMs) {
        const armedAt = performance.now();
        return observeRequest(function (entry) { return isSaveSince(entry, armedAt); }, onSaved, maxMs);
    }

    /**
     * Calls [onDone] once, when a request that started after this call and whose resource entry
     * [matches] is over. With null as [maxMs] there is no limit, and [matches] looks at the start itself.
     * Passive: a PerformanceObserver on resource entries, so the lease's fetch wrapper stays the only one.
     */
    function observeRequest(matches, onDone, maxMs) {
        if (typeof PerformanceObserver !== 'function') return null;
        const armedAt = maxMs === null ? 0 : performance.now();
        let timer = null;
        const observer = new PerformanceObserver(function (list) {
            const isDone = list.getEntries().some(function (entry) {
                return entry.startTime >= armedAt && matches(entry);
            });
            if (!isDone) return;
            disarm();
            onDone();
        });
        function disarm() {
            observer.disconnect();
            clearTimeout(timer);
        }
        if (maxMs !== null) timer = setTimeout(disarm, maxMs);
        observer.observe({ type: 'resource' });
        return disarm;
    }

    /** The interrupt's save watch: posts `chatSaved` once its chat save has completed ([observeChatSave]). */
    function watchChatSave() {
        if (saveWatch) saveWatch();
        const disarm = observeChatSave(function () {
            saveWatch = null;
            post('chatSaved');
        }, SAVE_WATCH_MAX_MS);
        saveWatch = disarm && function () {
            disarm();
            saveWatch = null;
        };
    }

    /** How many requests of [whileAsking] are on their way. */
    let asking = 0;

    /**
     * Runs [work], which asks a service for something the user tapped for, or SillyTavern for an emotion, and answers what it answers. The app keeps its
     * process going meanwhile (`serviceRequest`): Android 15 cuts the connections of an app that is left, and the WebView
     * then sends the same request again on return, which a service may charge for twice.
     */
    async function whileAsking(work) {
        if (asking++ === 0) post('serviceRequest', { running: true });
        try {
            return await work();
        } finally {
            if (--asking === 0) post('serviceRequest', { running: false });
        }
    }

    function context() {
        return S.getContext();
    }

    /** POSTs [body] as JSON to the SillyTavern endpoint [path] with SillyTavern's request headers. [signal] can end it. */
    function postJson(ctx, path, body, signal) {
        return fetch(path, { method: 'POST', headers: ctx[S.context.getRequestHeaders](), body: JSON.stringify(body), signal: signal });
    }

    function eventName(ctx, key) {
        return ctx[S.context.eventTypes][key];
    }

    function characterList(ctx) {
        return ctx[S.context.characters] || [];
    }

    /** Index of the character whose avatar file is [id] in SillyTavern's list, or -1. */
    function characterIndex(ctx, id) {
        return characterList(ctx).findIndex(function (c) { return c && c[S.character.id] === id; });
    }

    function hasOwn(object, key) {
        return Object.prototype.hasOwnProperty.call(object, key);
    }

    /** SillyTavern's slash command [name] (its `callback` runs it); throws when it isn't registered. */
    function slashCommand(ctx, name) {
        const parser = ctx[S.context.slashCommandParser];
        const command = parser && parser.commands ? parser.commands[name] : null;
        if (!command) throw new Error('No /' + name + ' command');
        return command;
    }

    /**
     * [path] as an absolute URL that changes when the card file does. The app's image cache
     * keys on the URL, and a new picture keeps the same file name. The server ignores it.
     */
    function versionedUrl(path, changedAt) {
        const url = new URL(path, location.href);
        if (changedAt > 0) url.searchParams.set('tt_v', String(Math.floor(changedAt)));
        return url.href;
    }

    function toSummary(ctx, character) {
        const id = character[S.character.id];
        const thumbnail = ctx[S.context.getThumbnailUrl](S.thumbnailType, id);
        const changedAt = Number(character[S.character.changedAt]);
        return {
            id: id,
            name: character[S.character.name] || '',
            avatarUrl: versionedUrl(thumbnail, changedAt),
            fullAvatarUrl: versionedUrl(S.fullAvatarPath + encodeURIComponent(id), changedAt),
            hasGreeting: hasGreeting(character),
        };
    }

    /**
     * Whether SillyTavern starts a new chat of [character] with a greeting: `first_mes`, else the
     * first alternate greeting, as its getFirstMessage picks it. Null for a lazy-loaded
     * character, which doesn't have those fields.
     */
    function hasGreeting(character) {
        if (character[S.character.shallow] === true) return null;
        const first = character[S.character.firstMessage];
        if (typeof first === 'string' && first) return true;
        const data = character[S.character.data];
        const alternates = data ? data[S.character.alternateGreetings] : null;
        return Array.isArray(alternates) && typeof alternates[0] === 'string' && alternates[0] !== '';
    }

    /** SillyTavern's read of its character list, while it runs. It empties the list first and fills it when all of it arrived. */
    let charactersRead = null;

    /** How long opening a chat, or saving to a new character, waits at most for SillyTavern's character list. */
    const LIST_READ_WAIT_MS = 15000;

    /** Has SillyTavern read its character list from the server. Never throws. */
    function readCharacters(ctx) {
        if (!charactersRead) {
            charactersRead = Promise.resolve(ctx[S.context.getCharacters]())
                .catch(function (e) { postError('getCharacters failed: ' + e); })
                .finally(function () { charactersRead = null; });
        }
        return charactersRead;
    }

    /**
     * Has SillyTavern's list have character [id], for one made meanwhile: waits for a read that runs, or for the reply that is
     * written or saved (see sendCharacters), and then reads the list once if it isn't there. Ends after LIST_READ_WAIT_MS at the latest.
     */
    async function learnCharacter(id) {
        const until = performance.now() + LIST_READ_WAIT_MS;
        const isListed = function () { return characterIndex(context(), id) >= 0; };
        while (charactersRead || (!isListed() && (isReplyRunning(context()) || replyStarting()))) {
            if (performance.now() >= until) return;
            await delay(SWITCH_POLL_MS);
        }
        if (isListed()) return;
        await Promise.race([readCharacters(context()), delay(until - performance.now())]);
        sendCharacters(false);
    }

    /**
     * Posts `characters`. With [fromServer] (a pull to refresh), first has SillyTavern re-read
     * its list from the server, so changes made elsewhere (e.g. a new avatar on the desktop)
     * show up. Not during a reply: SillyTavern saves nothing while its list is empty, so a reply that ends
     * then would be lost. Reselecting the open character there doesn't reload its chat.
     */
    async function sendCharacters(fromServer) {
        const ctx = context();
        if (!ctx) return;
        if (fromServer === true && !isReplyRunning(ctx) && !replyStarting()) await readCharacters(ctx);
        // The read that runs posts the list at its end.
        if (charactersRead) return;
        const items = characterList(ctx)
            .filter(function (c) { return c && c[S.character.id]; })
            .map(function (c) { return toSummary(ctx, c); });
        post('characters', { items: items });
    }

    /**
     * One /api/chats/recent row → { characterId, chatFile, chatId, lastMessage, lastMessageAt, messageCount }.
     * chatId is the chat's own `integrity`: it stays when the file or the character is renamed. Null in an old chat.
     * messageCount is null when the row has no usable count, so the app shows the chat. `tainted`:
     * the chat got past its greeting, or began with a message of the user's own.
     */
    function toRecentChat(row) {
        const F = S.recentChat;
        const reported = row[F.messageCount];
        const count = typeof reported === 'number' && Number.isFinite(reported) ? reported : null;
        const text = typeof row[F.lastMessage] === 'string' ? row[F.lastMessage] : '';
        const at = Date.parse(row[F.lastMessageAt]);
        const metadata = row[F.metadata] || {};
        const id = metadata[S.chatMetadataIntegrity];
        return {
            characterId: row[F.characterId],
            chatFile: typeof row[F.chatFile] === 'string' ? row[F.chatFile] : null,
            chatId: typeof id === 'string' && id ? id : null,
            // An empty chat reports a placeholder text, not a message.
            lastMessage: count !== 0 && text ? text.slice(0, PREVIEW_MAX_CHARS) : null,
            lastMessageAt: isNaN(at) ? null : at,
            messageCount: count,
            tainted: metadata[S.chatMetadataTainted] === true,
        };
    }

    /** Posts `recentChats`: the chats SillyTavern's welcome screen lists, with last messages. */
    function sendRecentChats() {
        const ctx = context();
        if (!ctx) return;
        // One extra per character: the app drops untouched chats after the server's cut.
        const body = { max: S.api.recentChatsMax + characterList(ctx).length };
        body[S.recentChat.withMetadata] = true;
        postJson(ctx, S.api.recentChats, body)
            .then(function (response) {
                if (!response.ok) throw new Error('HTTP ' + response.status);
                return response.json();
            })
            .then(function (rows) {
                const items = (Array.isArray(rows) ? rows : [])
                    // Group chats have no single character avatar.
                    .filter(function (row) { return row && typeof row[S.recentChat.characterId] === 'string'; })
                    .map(toRecentChat);
                post('recentChats', { items: items });
            })
            .catch(function (e) {
                postError('Recent chats failed: ' + e, 'recentChats');
            });
    }

    // ---- World Info (lorebooks) -------------------------------------------------------

    const W = S.worldInfo;
    let worldInfoModule = null;

    /**
     * SillyTavern's own world-info.js module (the instance its UI uses). The URL must be
     * absolute: a script injected by the app has no base URL of its own (about:blank).
     */
    function worldInfo() {
        if (!worldInfoModule) worldInfoModule = import(new URL(W.modulePath, location.href).href);
        return worldInfoModule;
    }

    function lorebookNames(wi) {
        return (wi[W.module.names] || []).slice();
    }

    function powerUser(ctx) {
        return ctx[S.powerUser.context] || {};
    }

    /** Avatar file name without its extension — how world_info.charLore names a character. */
    function charLoreKey(avatar) {
        return String(avatar).replace(/\.[^/.]+$/, '');
    }

    /** The value at [path] (a list of keys) in [character]'s card; undefined when any step is missing. */
    function cardValue(character, path) {
        return path.reduce(function (value, key) {
            return value && typeof value === 'object' ? value[key] : undefined;
        }, character);
    }

    function primaryLorebook(character) {
        return cardValue(character, W.characterPrimary);
    }

    /**
     * name → { characterIds: [], primaryCharacterIds: [], personaNames: [] } for every character
     * and persona link. [characterIds] holds every tied character; [primaryCharacterIds] those of
     * them whose Primary Lorebook it is (saved in the card), the rest tie it as an Additional one.
     */
    function lorebookLinks(ctx, wi) {
        const links = {};
        function linksOf(name) {
            if (!links[name]) links[name] = { characterIds: [], primaryCharacterIds: [], personaNames: [] };
            return links[name];
        }
        const byCharLoreKey = {};
        characterList(ctx).forEach(function (c) {
            const id = c && c[S.character.id];
            if (!id) return;
            byCharLoreKey[charLoreKey(id)] = id;
            const primary = primaryLorebook(c);
            if (primary) {
                linksOf(primary).characterIds.push(id);
                linksOf(primary).primaryCharacterIds.push(id);
            }
        });
        const settings = wi[W.module.settings] || {};
        (settings[W.charLore] || []).forEach(function (row) {
            const id = row && byCharLoreKey[row[W.charLoreName]];
            if (!id) return;
            (row[W.charLoreBooks] || []).forEach(function (name) {
                const ids = linksOf(name).characterIds;
                if (ids.indexOf(id) < 0) ids.push(id);
            });
        });
        const PU = S.powerUser;
        const pu = powerUser(ctx);
        const personaNames = pu[PU.personaNames] || {};
        Object.entries(pu[PU.personaDescriptions] || {}).forEach(function (pair) {
            const name = pair[1] && pair[1][PU.personaLorebook];
            if (name) linksOf(name).personaNames.push(personaNames[pair[0]] || pair[0]);
        });
        const current = pu[PU.currentPersonaLorebook];
        // The current persona's link is mirrored here, possibly before it has a descriptor.
        if (current && linksOf(current).personaNames.length === 0) linksOf(current).personaNames.push('');
        return links;
    }

    function entryCount(data) {
        return data && data[W.entries] ? Object.keys(data[W.entries]).length : null;
    }

    function isPlainObject(value) {
        return value !== null && typeof value === 'object' && !Array.isArray(value);
    }

    /** The app's own `extensions` key of a loaded lorebook, if it is an object. */
    function appExtension(data) {
        const ext = data && data[W.extensions];
        const own = isPlainObject(ext) ? ext[W.appExtension] : undefined;
        return isPlainObject(own) ? own : null;
    }

    /** The stored picture of a loaded lorebook, as saved (the app checks its kind); null if none. */
    function pictureOf(data) {
        const own = appExtension(data);
        const picture = own ? own[W.picture] : undefined;
        return isPlainObject(picture) ? picture : null;
    }

    /**
     * A character picture's framing ({ left, top, right, bottom }: fractions of the picture, 0 to
     * 1), rounded so a save and its re-read compare equal; null for none or anything malformed.
     */
    function storedCrop(crop) {
        if (!isPlainObject(crop)) return null;
        const keys = ['left', 'top', 'right', 'bottom'];
        const values = keys.map(function (key) { return crop[key]; });
        const valid = values.every(function (v) { return typeof v === 'number' && isFinite(v) && v >= 0 && v <= 1; });
        if (!valid || values[0] >= values[2] || values[1] >= values[3]) return null;
        const rounded = {};
        keys.forEach(function (key, i) { rounded[key] = Math.round(values[i] * 10000) / 10000; });
        return rounded[keys[0]] < rounded[keys[2]] && rounded[keys[1]] < rounded[keys[3]] ? rounded : null;
    }

    /** Only the fields of a picture kind the app writes; null for anything else. */
    function storedPicture(picture) {
        if (!isPlainObject(picture)) return null;
        if (picture.type === 'character' && typeof picture.avatar === 'string' && picture.avatar) {
            const crop = storedCrop(picture.crop);
            return crop ? { type: 'character', avatar: picture.avatar, crop: crop } : { type: 'character', avatar: picture.avatar };
        }
        if (picture.type === 'image' && isOwnPhotoPath(picture.path)) {
            return { type: 'image', path: picture.path };
        }
        return null;
    }

    /**
     * Whether [path] is a photo the app uploaded: one plain file name in its own folder. Only such
     * paths are shown or deleted, so a lorebook file can't point the app at another address or file.
     */
    function isOwnPhotoPath(path) {
        const prefix = 'user/images/' + W.photoFolder + '/';
        return typeof path === 'string' && path.indexOf(prefix) === 0 &&
            /^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(path.slice(prefix.length));
    }

    /**
     * Lorebook [name]'s file as it is on the server, past SillyTavern's own loader: from 1.20 on that one converts old
     * entries and saves them a second later, which brings back a lorebook deleted meanwhile. Throws if it can't be read.
     */
    async function savedLorebook(ctx, name) {
        const response = await postJson(ctx, S.api.lorebook, { name: name });
        if (!response.ok) throw new Error('Lorebook HTTP ' + response.status);
        return response.json();
    }

    /** The app's own photo path stored in a loaded lorebook, or null (none, a character, or not the app's). */
    function photoPathOf(data) {
        const picture = storedPicture(pictureOf(data));
        return picture && picture.type === 'image' ? picture.path : null;
    }

    /**
     * The stored picture with only the fields the app writes (anything else in the file, a `url`
     * included, is dropped) and, for one of the app's own photos, its address on this server.
     */
    function pictureForApp(data) {
        const picture = storedPicture(pictureOf(data));
        return picture && picture.type === 'image'
            ? Object.assign({}, picture, { url: new URL(picture.path, location.href).href })
            : picture;
    }

    /**
     * The lorebook names saved on the server now (settings' `world_names`). Throws if the server
     * can't be read.
     */
    async function serverLorebookNames(ctx) {
        const response = await postJson(ctx, S.api.settings, {});
        if (!response.ok) throw new Error('Lorebook list HTTP ' + response.status);
        const names = (await response.json())[S.api.settingsWorldNames];
        if (!Array.isArray(names)) throw new Error('No lorebook list in settings');
        return names;
    }

    /**
     * Uploads the JPEG [dataUrl] into the app's photo folder; answers its stored path
     * (`user/images/tt-lorebooks/<file>`), or throws.
     */
    async function uploadPhoto(ctx, dataUrl) {
        const comma = typeof dataUrl === 'string' ? dataUrl.indexOf(',') : -1;
        if (comma < 0) throw new Error('Not a data URL');
        const response = await postJson(ctx, S.api.imageUpload, {
            image: dataUrl.slice(comma + 1),
            format: S.api.imageFormat,
            filename: 'tt-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8),
            ch_name: W.photoFolder,
        });
        if (!response.ok) throw new Error('Upload HTTP ' + response.status);
        const answered = (await response.json())[S.api.imageUploadPath];
        const path = typeof answered === 'string' ? answered.replace(/^\/+/, '') : null;
        if (!isOwnPhotoPath(path)) throw new Error('Unexpected upload path');
        return path;
    }

    /**
     * Deletes the app's photo at [path] unless a lorebook other than [except] still shows it (an
     * imported copy keeps the same path). Any lorebook that can't be read counts as using it. The
     * page's own copies stay as they are: one that is being saved would fall back to the version before.
     * Never throws: a photo left behind is only a stray file.
     */
    async function deletePhotoIfUnused(wi, path, except) {
        try {
            const ctx = context();
            if (!ctx || !isOwnPhotoPath(path)) return;
            await wi[W.module.updateList]();
            const others = lorebookNames(wi).filter(function (n) { return n !== except; });
            const paths = await Promise.all(others.map(function (n) {
                return savedLorebook(ctx, n).then(photoPathOf, function () { return path; });
            }));
            if (paths.indexOf(path) >= 0) return;
            const response = await postJson(ctx, S.api.imageDelete, { path: path });
            if (!response.ok && response.status !== 404) postError('Photo delete HTTP ' + response.status);
        } catch (e) {
            postError('Photo delete failed: ' + e);
        }
    }

    /**
     * Read, change, write: sets [wanted] (null removes it) on [name] freshly loaded from the server,
     * then re-reads it. Answers `{ result: 'ok' | 'notFound' | 'failed' | 'notSaved', oldPhoto }`:
     * `notSaved` only when the re-read shows the save didn't land; [oldPhoto] the app's photo path
     * before the change. Throws if the server can't be read.
     */
    async function savePicture(wi, name, wanted) {
        // A lorebook deleted elsewhere must not come back: SillyTavern reads a missing file as empty.
        await wi[W.module.updateList]();
        const data = await readLorebookFresh(name);
        if (!data) return { result: 'notFound', oldPhoto: null };
        const oldPhoto = photoPathOf(data);
        if (!writePicture(data, wanted)) return { result: 'failed', oldPhoto: oldPhoto };
        await wi[W.module.save](name, data, true);
        evict(wi, [name]);
        const saved = await wi[W.module.load](name);
        showInEditor(name);
        const ok = JSON.stringify(storedPicture(pictureOf(saved))) === JSON.stringify(wanted);
        return { result: ok ? 'ok' : 'notSaved', oldPhoto: oldPhoto };
    }

    /**
     * Sets [picture] (null removes it) in [data], changing only the app's own key in `extensions`:
     * every other top-level field and every other `extensions` key stay as loaded. False when
     * `extensions` holds something that isn't an object, which the app leaves alone.
     */
    function writePicture(data, picture) {
        if (data[W.extensions] === undefined && picture === null) return true;
        if (data[W.extensions] === undefined) data[W.extensions] = {};
        const ext = data[W.extensions];
        if (!isPlainObject(ext)) return false;
        const own = appExtension(data) || {};
        if (picture === null) delete own[W.picture]; else own[W.picture] = picture;
        if (Object.keys(own).length > 0) ext[W.appExtension] = own; else delete ext[W.appExtension];
        return true;
    }

    /** Drops cached copies so the next load reads the server (picks up desktop edits). */
    function evict(wi, names) {
        const cache = wi[W.module.cache];
        names.forEach(function (name) { if (cache && cache.has(name)) cache.delete(name); });
    }

    /** How long a lorebook that differs from the server's is taken for one that is still being saved. */
    const LOREBOOK_SAVE_WAIT_MS = 8000;
    const LOREBOOK_SAVE_POLL_MS = 1000;

    /**
     * Drops the page's copy of lorebook [name] once the server has the same. One that differs is most likely on its way there
     * (Memory Books, SillyTavern's editor), and reading the server's then would lose that change. After LOREBOOK_SAVE_WAIT_MS
     * it is dropped all the same, with false. Throws when the server's can't be read.
     */
    async function evictSaved(wi, name) {
        const cache = wi[W.module.cache];
        const until = performance.now() + LOREBOOK_SAVE_WAIT_MS;
        while (cache && cache.has(name)) {
            const own = JSON.stringify(cache.get(name));
            const isSaved = JSON.stringify(await savedLorebook(context(), name)) === own;
            if (!isSaved && performance.now() < until) {
                await delay(LOREBOOK_SAVE_POLL_MS);
                continue;
            }
            evict(wi, [name]);
            return isSaved;
        }
        return true;
    }

    /** The app's last change to a lorebook: the next one waits for it, or it would be made to the lorebook from before. */
    let lastLorebookChange = Promise.resolve();

    /** How long it waits: on a dead connection the one before may never end. [evictSaved] then still sees what isn't saved. */
    const LOREBOOK_CHANGE_WAIT_MS = 10000;

    /** Runs [change] after the ones before it. */
    function changeLorebook(change) {
        const mine = Promise.race([lastLorebookChange, delay(LOREBOOK_CHANGE_WAIT_MS)]).then(change);
        lastLorebookChange = mine.catch(function () {});
        return mine;
    }

    /**
     * Has SillyTavern's own editor read lorebook [name] again when it shows that one: its next save would otherwise
     * write the lorebook as it was before the app's change. Never throws, as the change is already saved.
     */
    function showInEditor(name) {
        try {
            context()[S.context.reloadLorebookEditor](name);
        } catch (e) {
            postError('Lorebook editor reload failed: ' + e);
        }
    }

    /** Names of new lorebooks that are being sent and may not be on the server's list yet, one per lorebook. */
    const onTheWay = [];

    /**
     * Keeps [name] taken while [send] saves a new lorebook under it. The server replaces a lorebook without asking, and
     * one that is still being sent can land on another made meanwhile.
     */
    async function whileOnTheWay(name, send) {
        onTheWay.push(name);
        try {
            return await send();
        } finally {
            onTheWay.splice(onTheWay.indexOf(name), 1);
        }
    }

    /**
     * The names a new lorebook can't have: the server's, and those on the way. The latter also from before the list was
     * asked for: one that arrives in between is in neither the list nor [onTheWay] afterwards. Throws when the list can't be read.
     */
    async function takenLorebookNames(ctx) {
        const before = onTheWay.slice();
        const onServer = await serverLorebookNames(ctx);
        return onServer.concat(before, onTheWay);
    }

    /**
     * Posts `lorebooks`: every lorebook with its entry count, global flag, links and stored
     * picture. With [fromServer], first re-reads the list and the lorebooks themselves from the server.
     */
    async function sendLorebooks(fromServer) {
        const ctx = context();
        if (!ctx) return;
        try {
            const wi = await worldInfo();
            if (fromServer) await wi[W.module.updateList]();
            const names = lorebookNames(wi);
            if (fromServer) {
                // One that can't be read shows as such below.
                await Promise.all(names.map(function (name) { return evictSaved(wi, name).catch(function () { evict(wi, [name]); }); }));
            }
            const global = wi[W.module.globalSelected] || [];
            const links = lorebookLinks(ctx, wi);
            const loaded = await Promise.all(names.map(function (name) {
                return wi[W.module.load](name).then(null, function () { return null; });
            }));
            const items = names.map(function (name, i) {
                const link = links[name] || { characterIds: [], primaryCharacterIds: [], personaNames: [] };
                return {
                    name: name,
                    entryCount: entryCount(loaded[i]),
                    global: global.indexOf(name) >= 0,
                    characterIds: link.characterIds,
                    primaryCharacterIds: link.primaryCharacterIds,
                    personaNames: link.personaNames,
                    picture: pictureForApp(loaded[i]),
                };
            });
            post('lorebooks', { items: items });
        } catch (e) {
            postError('Lorebooks failed: ' + e);
        }
    }

    function toEntry(entry) {
        const F = W.entry;
        const keys = Array.isArray(entry[F.keys]) ? entry[F.keys] : [];
        return {
            uid: Number(entry[F.uid]),
            title: typeof entry[F.title] === 'string' ? entry[F.title] : '',
            keys: keys.map(String),
            content: typeof entry[F.content] === 'string' ? entry[F.content] : '',
            enabled: entry[F.disabled] !== true,
            memory: entry[S.memoryBooks.entry.memory] === true,
        };
    }

    /** Whether what the app shows of an entry is the same in [a] and [b], both as [toEntry] makes them. */
    function isSameEntry(a, b) {
        const shown = function (entry) { return JSON.stringify([entry.title, entry.keys, entry.content, entry.enabled]); };
        return shown(a) === shown(b);
    }

    /** Entries in the order SillyTavern's editor shows them by default. */
    function sortedEntries(data) {
        const F = W.entry;
        return Object.values(data[W.entries] || {}).sort(function (a, b) {
            const ai = Number(a[F.displayIndex] ?? a[F.uid]);
            const bi = Number(b[F.displayIndex] ?? b[F.uid]);
            return ai - bi || Number(a[F.uid]) - Number(b[F.uid]);
        });
    }

    function postResult(requestId, ok, extra) {
        post('lorebookResult', Object.assign({ requestId: requestId, ok: ok }, extra || {}));
    }

    /** Runs [action] and answers [requestId]; anything thrown becomes `{ ok: false }`. */
    function answer(requestId, action) {
        Promise.resolve()
            .then(action)
            .catch(function (e) {
                postResult(requestId, false, { error: 'failed' });
                postError('Lorebook action failed: ' + e);
            });
    }

    /** [answer] for an [action] that changes a lorebook. */
    function answerChange(requestId, action) {
        answer(requestId, function () { return changeLorebook(action); });
    }

    /**
     * Removes [name] from every character's extra lorebooks, as SillyTavern's Delete button does.
     * Called only after the delete succeeded, so a failed delete keeps its character links
     * (SillyTavern 1.19.1 unlinks first).
     */
    function removeFromCharLore(ctx, wi, name) {
        const settings = wi[W.module.settings] || {};
        const rows = settings[W.charLore];
        if (!Array.isArray(rows)) return;
        let changed = false;
        for (let i = rows.length - 1; i >= 0; i--) {
            const books = rows[i][W.charLoreBooks];
            if (!Array.isArray(books) || books.indexOf(name) < 0) continue;
            const rest = books.filter(function (b) { return b !== name; });
            if (rest.length === 0) rows.splice(i, 1); else rows[i][W.charLoreBooks] = rest;
            changed = true;
        }
        if (changed) ctx[S.context.saveSettingsDebounced]();
    }

    /**
     * Deletes lorebook [name] as SillyTavern does, and answers whether it's gone. Its photo follows in the
     * background, if the app uploaded one and no other lorebook shows it.
     */
    async function removeLorebook(name) {
        const ctx = context();
        const wi = await worldInfo();
        const photo = photoPathOf(await savedLorebook(ctx, name).then(null, function () { return null; }));
        const deleted = await wi[W.module.remove](name) === true;
        // Unlink only once it's gone: a failed delete keeps the lorebook and its character links.
        if (deleted) removeFromCharLore(ctx, wi, name);
        sendLorebooks(false);
        if (deleted && photo) deletePhotoIfUnused(wi, photo, name);
        return deleted;
    }

    /** The Additional Lorebooks of the character whose charLore key is [key], as the page has them now. */
    function extraLorebooks(wi, key) {
        const rows = (wi[W.module.settings] || {})[W.charLore];
        const row = Array.isArray(rows) ? rows.find(function (r) { return r && r[W.charLoreName] === key; }) : null;
        const books = row ? row[W.charLoreBooks] : null;
        return Array.isArray(books) ? books.slice() : [];
    }

    /**
     * The merge-attributes body that clears [avatar]'s Primary Lorebook and deletes the card's
     * embedded copy (the context's unset constant deletes a key instead of setting it).
     */
    function primaryUntieBody(ctx, avatar) {
        const unset = (ctx[S.context.constants] || {})[S.context.constantsUnset];
        if (typeof unset !== 'string' || !unset) throw new Error('No unset constant');
        const body = { avatar: avatar };
        setCardValue(body, W.characterPrimary, '');
        setCardValue(body, W.characterBook, unset);
        return body;
    }

    /** Sets [value] at [path] (a list of keys) in [target], making the objects on the way. */
    function setCardValue(target, path, value) {
        const parent = path.slice(0, -1).reduce(function (object, key) {
            if (!isPlainObject(object[key])) object[key] = {};
            return object[key];
        }, target);
        parent[path[path.length - 1]] = value;
    }

    /**
     * Refills SillyTavern's character editor from the page's copy of [avatar]'s card when that is
     * the open character, without switching menus. Never throws: the card is already saved.
     */
    async function refreshOpenEditor(ctx, avatar) {
        try {
            const index = characterIndex(ctx, avatar);
            const open = context()[S.context.characterId];
            if (index < 0 || open === undefined || open === null || String(open) !== String(index)) return;
            const script = await scriptModule();
            script[S.selectSelectedCharacter](index, { switchMenu: false });
        } catch (e) {
            postError('Editor refresh failed: ' + e);
        }
    }

    /** The entries of the lorebook inside [card]; [] when it has none. */
    function cardLorebookEntries(card) {
        const book = cardValue(card, W.characterBook);
        return book && Array.isArray(book[W.entries]) ? book[W.entries] : [];
    }

    /** The lorebook inside [card] as one of SillyTavern's lorebooks, made from a copy. */
    function convertCardLorebook(ctx, card) {
        return convertBook(ctx, JSON.parse(JSON.stringify(cardValue(card, W.characterBook))));
    }

    /**
     * [book], in the format of a card's lorebook, as one of SillyTavern's. When entries share an id, or one
     * has none, all are numbered anew, in [book] itself: SillyTavern would keep only the last of each.
     */
    function convertBook(ctx, book) {
        const ids = book[W.entries].map(function (entry) { return entry[W.bookEntryId]; });
        const usable = ids.every(function (id) { return Number.isInteger(id) && id >= 0; }) && new Set(ids).size === ids.length;
        if (!usable) book[W.entries].forEach(function (entry, i) { entry[W.bookEntryId] = i; });
        return ctx[W.convertCharacterBook](book);
    }

    /** Long enough for a real name, short enough for a file name with a number after it. */
    const LOREBOOK_NAME_MAX = 80;

    /**
     * The name to save [card]'s own lorebook under: its name, or "<Name>'s Lorebook", with " (2)",
     * " (3)" … until none on the server or on the way has it. With [again], one on the server that already
     * is [converted] and no other character's Primary (an earlier try saved it) is the one:
     * `{ name, saved: true }`.
     */
    async function cardLorebookName(ctx, wi, card, converted, again) {
        const utils = await utilsModule();
        const own = cardValue(card, W.characterBook)[W.bookName];
        const wanted = (typeof own === 'string' && own.trim()) || card[S.character.name] + "'s Lorebook";
        const base = Array.from(String(await utils[W.sanitizeName](wanted))).slice(0, LOREBOOK_NAME_MAX).join('').trim() || 'Lorebook';
        const existing = await takenLorebookNames(ctx);
        for (let number = 1; ; number++) {
            const name = number === 1 ? base : base + ' (' + number + ')';
            const taken = existing.find(function (n) { return utils[W.sameName](n, name); });
            if (taken === undefined) return { name: name, saved: false };
            if (again && onTheWay.indexOf(taken) < 0 && await isEarlierCopy(ctx, wi, card, taken, converted)) return { name: taken, saved: true };
        }
    }

    /**
     * Whether an earlier try for [card] saved lorebook [name]: it is exactly [converted], and no other
     * character has it as Primary (the same card imported twice brings the same lorebook twice).
     */
    async function isEarlierCopy(ctx, wi, card, name, converted) {
        const primaryOf = (lorebookLinks(ctx, wi)[name] || {}).primaryCharacterIds || [];
        const isOthers = primaryOf.some(function (id) { return id !== card[S.character.id]; });
        return !isOthers && await isSavedAs(wi, name, converted);
    }

    /**
     * Saves [data] as lorebook [name] and throws unless the server took it: SillyTavern's save doesn't say when it
     * failed. The page then forgets its copy, or the next change would be made to what was never saved.
     */
    async function saveLorebook(wi, name, data) {
        const watch = watchUpload(S.api.lorebookSave);
        if (!watch) throw new Error('No PerformanceObserver');
        let isSaved = false;
        try {
            await wi[W.module.save](name, data, true);
            isSaved = await watch.uploaded();
        } finally {
            watch.stop();
            if (!isSaved) evict(wi, [name]);
        }
        if (!isSaved) throw new Error('Lorebook not saved');
        showInEditor(name);
    }

    /** Whether lorebook [name] on the server is exactly [data]. Throws when it can't be read: that isn't a no. */
    async function isSavedAs(wi, name, data) {
        evict(wi, [name]);
        const saved = await wi[W.module.load](name);
        if (!saved) throw new Error('Lorebook not read');
        return JSON.stringify(saved) === JSON.stringify(data);
    }

    /** How many entries lorebook [name] has on the server; SillyTavern's save doesn't say when it failed. */
    async function savedEntryCount(wi, name) {
        evict(wi, [name]);
        return entryCount(await wi[W.module.load](name));
    }

    /** The last run of addCardLorebook: a retry waits for it, so the two can't each save a copy. */
    let cardLorebookRun = Promise.resolve();

    /** Goes up when a run is replaced or no longer wanted: an older one then writes nothing more. */
    let cardLorebookNumber = 0;

    /**
     * Saves the lorebook inside character [id]'s card as a lorebook of its own, never over another one,
     * and makes it the card's Primary: a merge that writes only that link. [again]: an earlier try for
     * this card failed or got no answer, so a copy it saved is used. Throws unless the lorebook was read
     * back whole and the card has the link, or when [isWanted] says no before a write. Resolves the
     * lorebook's name.
     */
    async function addCardLorebook(id, again, isWanted) {
        const goOn = function () { if (!isWanted()) throw new Error('No longer wanted'); };
        goOn();
        const ctx = context();
        const wi = await worldInfo();
        const card = await rereadCard(ctx, id);
        if (!card || cardLorebookEntries(card).length === 0) throw new Error('No lorebook in the card');
        const converted = convertCardLorebook(ctx, card);
        const linked = again ? primaryLorebook(card) : null;
        // The earlier try got there after all, only its answer didn't arrive in time.
        if (linked && (await serverLorebookNames(ctx)).indexOf(linked) >= 0 && await isEarlierCopy(ctx, wi, card, linked, converted)) return linked;
        const target = await cardLorebookName(ctx, wi, card, converted, again);
        if (!target.saved) {
            goOn();
            await whileOnTheWay(target.name, async function () {
                await wi[W.module.save](target.name, converted, true);
                if (await savedEntryCount(wi, target.name) !== entryCount(converted)) throw new Error('Lorebook not saved');
            });
        }
        await wi[W.module.updateList]();
        const body = {};
        body[S.character.id] = id;
        setCardValue(body, W.characterPrimary, target.name);
        goOn();
        const response = await postJson(ctx, S.api.characterMerge, body);
        if (!response.ok) throw new Error('Card merge HTTP ' + response.status);
        if (primaryLorebook(await rereadCard(ctx, id)) !== target.name) throw new Error('Not linked');
        await refreshOpenEditor(ctx, id);
        return target.name;
    }

    /**
     * The open chat's lorebook as SillyTavern uses it: the name in its metadata when that
     * lorebook exists, else null (SillyTavern ignores a name it doesn't know).
     */
    function chatLorebook(ctx, wi) {
        const name = (ctx[S.context.chatMetadata] || {})[W.chatMetadataKey];
        return typeof name === 'string' && name && lorebookNames(wi).indexOf(name) >= 0 ? name : null;
    }

    /**
     * Sets the chat's lorebook in [metadata] to [name] (null deletes the key) and the chat
     * lorebook button's look to match, as SillyTavern's own chat lorebook popup does.
     */
    function writeChatLorebook(metadata, name) {
        if (name === null) delete metadata[W.chatMetadataKey]; else metadata[W.chatMetadataKey] = name;
        showChatLorebookButton(name !== null);
    }

    /** Marks SillyTavern's chat lorebook button as set or not, so full SillyTavern matches. */
    function showChatLorebookButton(isSet) {
        jq()(W.chatLorebookButton).toggleClass(W.chatLorebookSetClass, isSet);
    }

    /** True when Memory Books is installed and turned on. Rejects when SillyTavern's extension list can't be read. */
    async function memoryBooksOn() {
        const MB = S.memoryBooks;
        const extensions = await import(new URL(MB.extensionsModulePath, location.href).href);
        const found = extensions[MB.findExtension](MB.folder);
        return !!found && found.enabled === true;
    }

    /** The installed Memory Books' manifest version, or '' when it can't be read. */
    async function memoryBooksVersion() {
        const MB = S.memoryBooks;
        const extensions = await import(new URL(MB.extensionsModulePath, location.href).href);
        const manifest = typeof extensions[MB.getManifest] === 'function' ? extensions[MB.getManifest](MB.folder) : null;
        return manifest && typeof manifest.version === 'string' ? manifest.version : '';
    }

    /**
     * True when Memory Books is installed, turned on and in Automatic mode, the mode that saves
     * memories into the chat's lorebook. False if SillyTavern's extension list can't be read.
     */
    async function memoryBooksUsesChatLorebook(ctx) {
        const MB = S.memoryBooks;
        try {
            if (!(await memoryBooksOn())) return false;
            const own = (ctx[S.context.extensionSettings] || {})[MB.settingsKey];
            const settings = own ? own[MB.moduleSettings] : null;
            return !(settings && settings[MB.manualMode] === true);
        } catch (e) {
            postError('Memory Books check failed: ' + e);
            return false;
        }
    }

    /** True when the page's open chat is character [characterId]'s chat [chatFile]. */
    function isOpenChat(ctx, characterId, chatFile) {
        return !!ctx && !!characterId && currentCharacterId(ctx) === characterId && currentChatFile(ctx) === chatFile;
    }

    const lorebookActions = {
        requestLorebooks: function () {
            sendLorebooks(true);
        },

        /** Posts `lorebookEntries` for [name], read fresh from the server. */
        requestLorebook: function (requestId, name) {
            answer(requestId, async function () {
                const data = await readLorebook(name);
                if (!data) {
                    postResult(requestId, false, { error: 'notFound' });
                    return;
                }
                post('lorebookEntries', { requestId: requestId, entries: sortedEntries(data).map(toEntry) });
                // Replies read the page's copy, so that one becomes the server's too.
                await evictSaved(await worldInfo(), name).catch(function () {});
            });
        },

        /**
         * Creates an empty lorebook; answers with the exact name SillyTavern saved it under
         * (its sanitized file name). Never guesses from which names are new: lorebooks made
         * on the desktop meanwhile would look new too. The name is checked against the server's
         * list first, not this page's: SillyTavern's own check uses the page's list, and a
         * lorebook made in another page since it loaded would be saved over with an empty one.
         * Answers `exists` for a name already there, `failed` (nothing created) if the list
         * can't be read.
         */
        createLorebook: function (requestId, name) {
            answer(requestId, async function () {
                const ctx = context();
                if (!ctx) {
                    postResult(requestId, false, { error: 'failed' });
                    return;
                }
                const wi = await worldInfo();
                const utils = await utilsModule();
                const saved = await utils[W.sanitizeName](name);
                const existing = await takenLorebookNames(ctx);
                if (existing.some(function (n) { return utils[W.sameName](n, saved); })) {
                    postResult(requestId, false, { error: 'exists' });
                    return;
                }
                const created = await whileOnTheWay(saved, async function () {
                    // SillyTavern checks its own list again before it saves: bring it up to date too.
                    await wi[W.module.updateList]();
                    return wi[W.module.create](name, { interactive: false });
                });
                if (!created) {
                    postResult(requestId, false, { error: 'exists' });
                    return;
                }
                const names = lorebookNames(wi);
                const found = [saved, name].find(function (n) { return names.indexOf(n) >= 0; });
                postResult(requestId, found !== undefined, found !== undefined ? { name: found } : { error: 'failed' });
                sendLorebooks(false);
            });
        },

        /** Deletes the lorebook, then its photo (if the app uploaded one and no other lorebook shows it). */
        deleteLorebook: function (requestId, name) {
            answer(requestId, async function () {
                const deleted = await removeLorebook(name);
                postResult(requestId, deleted, deleted ? {} : { error: 'failed' });
            });
        },

        /** Turns a lorebook on or off for every chat, through SillyTavern's own global list control. */
        setLorebookGlobal: function (requestId, name, enabled) {
            answer(requestId, async function () {
                const wi = await worldInfo();
                const index = lorebookNames(wi).indexOf(name);
                const select = document.querySelector(W.globalSelect);
                const option = select && index >= 0 ? select.querySelector('option[value="' + index + '"]') : null;
                if (!option) {
                    postResult(requestId, false, { error: 'notFound' });
                    return;
                }
                option.selected = enabled === true;
                select.dispatchEvent(new Event('change', { bubbles: true }));
                const isGlobal = (wi[W.module.globalSelected] || []).indexOf(name) >= 0;
                postResult(requestId, isGlobal === (enabled === true));
            });
        },

        /**
         * Ties lorebook [name] to character [characterId] as one of its Additional Lorebooks
         * ([tied] true) or unties it, with SillyTavern's own charSetAuxWorlds. The new list is
         * worked out from the page's current settings, never sent by the app. Never touches the
         * card's Primary Lorebook. Answers `notFound` for a character or lorebook the page doesn't
         * have, `failed` while the Create character form is open (the call would only change its
         * draft) or when the list afterwards doesn't show the change. Settings save 1 s later
         * (debounced, not awaited), as the global switch does.
         */
        setCharacterLorebook: function (requestId, characterId, name, tied) {
            answer(requestId, async function () {
                const ctx = context();
                const wi = await worldInfo();
                if (!ctx || ctx[S.context.menuType] === S.context.menuTypeCreate) {
                    postResult(requestId, false, { error: 'failed' });
                    return;
                }
                const known = characterIndex(ctx, characterId) >= 0;
                if (!known || lorebookNames(wi).indexOf(name) < 0) {
                    postResult(requestId, false, { error: 'notFound' });
                    return;
                }
                const key = charLoreKey(characterId);
                const current = extraLorebooks(wi, key);
                const has = current.indexOf(name) >= 0;
                const next = tied !== true ? current.filter(function (b) { return b !== name; })
                    : has ? current : current.concat([name]);
                await wi[W.module.setAuxBooks](key, next);
                // Only this book is checked: SillyTavern also trims and de-duplicates the rest of the list.
                const ok = (extraLorebooks(wi, key).indexOf(name) >= 0) === (tied === true);
                postResult(requestId, ok, ok ? {} : { error: 'failed' });
                sendLorebooks(false);
            });
        },

        /**
         * Unties lorebook [name] as character [characterId]'s Primary Lorebook, dropping the card's
         * embedded copy of it in the same write, as SillyTavern's own Primary dropdown does: a copy
         * left behind would make the desktop offer to import it over the lorebook. Reads the card
         * fresh first and answers `failed` with nothing written when its Primary is no longer [name]
         * (`notFound` for a character the page doesn't have). After the write the card is read again
         * and, if it is the open character, its hidden editor is refilled, so a later save from that
         * form can't write the old values back. `ok` only once the fresh card has neither.
         */
        untiePrimaryLorebook: function (requestId, characterId, name) {
            answer(requestId, async function () {
                const ctx = context();
                if (!ctx) {
                    postResult(requestId, false, { error: 'failed' });
                    return;
                }
                const card = await rereadCard(ctx, characterId);
                if (!card) {
                    postResult(requestId, false, { error: 'notFound' });
                    return;
                }
                if (primaryLorebook(card) !== name) {
                    // The re-read refreshed the page's copy: send the list so the app shows the new Primary.
                    sendLorebooks(false);
                    postResult(requestId, false, { error: 'failed' });
                    return;
                }
                const response = await postJson(ctx, S.api.characterMerge, primaryUntieBody(ctx, characterId));
                if (!response.ok) throw new Error('Card merge HTTP ' + response.status);
                // The write landed: whatever happens next, the app gets the fresh list.
                try {
                    const saved = await rereadCard(ctx, characterId);
                    await refreshOpenEditor(ctx, characterId);
                    const ok = !!saved && !primaryLorebook(saved) && cardValue(saved, W.characterBook) === undefined;
                    postResult(requestId, ok, ok ? {} : { error: 'failed' });
                } finally {
                    sendLorebooks(false);
                }
            });
        },

        /** addCardLorebook for character [characterId], one at a time; answers with the lorebook's name. */
        addCardLorebook: function (requestId, characterId, again) {
            const number = ++cardLorebookNumber;
            const isWanted = function () { return number === cardLorebookNumber; };
            cardLorebookRun = cardLorebookRun
                .then(function () { return addCardLorebook(characterId, again === true, isWanted); })
                .then(function (name) { postResult(requestId, true, { name: name }); }, function () {
                    postResult(requestId, false, { error: 'failed' });
                    // Without the reason: a parse error can quote the card.
                    postError('Adding the card\'s lorebook failed');
                })
                .then(function () { sendLorebooks(false); });
        },

        /** The user no longer wants the card's lorebook: a run that still goes on writes nothing more. */
        stopCardLorebook: function () { cardLorebookNumber++; },

        /**
         * Posts `chatLorebook` for character [characterId]'s chat [chatFile]: its lorebook (null for
         * none) and whether Memory Books saves memories into it. `notFound` unless that is the
         * page's open chat.
         */
        requestChatLorebook: function (requestId, characterId, chatFile) {
            Promise.resolve()
                .then(async function () {
                    const ctx = context();
                    if (!isOpenChat(ctx, characterId, chatFile)) {
                        post('chatLorebook', { requestId: requestId, ok: false, error: 'notFound' });
                        return;
                    }
                    const wi = await worldInfo();
                    const memoryBooks = await memoryBooksUsesChatLorebook(ctx);
                    post('chatLorebook', { requestId: requestId, ok: true, name: chatLorebook(ctx, wi), memoryBooks: memoryBooks });
                })
                .catch(function (e) {
                    post('chatLorebook', { requestId: requestId, ok: false, error: 'failed' });
                    postError('Chat lorebook read failed: ' + e);
                });
        },

        /**
         * Sets lorebook [name] as character [characterId]'s chat [chatFile]'s lorebook (null removes
         * it), as SillyTavern's chat lorebook popup does: the metadata key, the button's look, then
         * saveMetadata(). That save swallows its errors, so the answer is `ok` only when the chat
         * save request that follows answers 2xx; otherwise the old value goes back (if the chat is
         * still open) and the answer is `failed`. `busy` while a reply generates or isn't saved,
         * `loading` while the chat is being read (the save writes the whole chat); `notFound` unless that chat is
         * the page's open chat; `failed` when [name] is no longer a lorebook the page has.
         */
        setChatLorebook: function (requestId, characterId, chatFile, name) {
            answer(requestId, async function () {
                const before = chatWriteRefusal();
                if (before) {
                    postResult(requestId, false, { error: before });
                    return;
                }
                const wi = await worldInfo();
                const ctx = context();
                const next = typeof name === 'string' && name ? name : null;
                if (!isOpenChat(ctx, characterId, chatFile)) {
                    postResult(requestId, false, { error: 'notFound' });
                    return;
                }
                if (next !== null && lorebookNames(wi).indexOf(next) < 0) {
                    // The lorebook was deleted meanwhile; the list the app gets drops it.
                    postResult(requestId, false, { error: 'failed' });
                    return;
                }
                // Asked again: the lorebook code may have loaded for a while, and from here nothing waits.
                const refused = chatWriteRefusal();
                if (refused) {
                    postResult(requestId, false, { error: refused });
                    return;
                }
                const metadata = ctx[S.context.chatMetadata];
                const had = hasOwn(metadata, W.chatMetadataKey);
                const previous = metadata[W.chatMetadataKey];
                const watch = watchUpload(S.api.chatSaves[0], CHAT_SAVE_WATCH_MAX_MS);
                if (!watch) throw new Error('No PerformanceObserver');
                noteChatWrite();
                writeChatLorebook(metadata, next);
                let saved = false;
                try {
                    await ctx[S.context.saveMetadata]();
                    saved = await watch.uploaded();
                } finally {
                    watch.stop();
                    if (!saved && context()[S.context.chatMetadata] === metadata) {
                        // Back to exactly what the file still has, so the page and the file agree.
                        if (had) metadata[W.chatMetadataKey] = previous; else delete metadata[W.chatMetadataKey];
                        showChatLorebookButton(chatLorebook(context(), wi) !== null);
                    }
                }
                postResult(requestId, saved, saved ? {} : { error: 'failed' });
            });
        },

        /**
         * Saves title, keys, content and enabled into an entry ([entry].uid null = a new one),
         * leaving every other field as SillyTavern has it. Answers with the entry's uid once the server has it.
         * [loaded]: the entry as the app read it, or null. `changed`, with nothing written, when the server's is another one by now.
         */
        saveLorebookEntry: function (requestId, name, entry, loaded) {
            answerChange(requestId, async function () {
                const wi = await worldInfo();
                const data = await readLorebookFresh(name);
                const isNew = entry.uid === null || entry.uid === undefined;
                const target = !data ? null : isNew ? wi[W.module.createEntry](name, data) : data[W.entries][entry.uid];
                if (!target) {
                    postResult(requestId, false, { error: 'notFound' });
                    return;
                }
                // One that is already as wanted was saved by a try whose answer got lost.
                if (loaded && !isSameEntry(toEntry(target), loaded) && !isSameEntry(toEntry(target), entry)) {
                    postResult(requestId, false, { error: 'changed' });
                    return;
                }
                const F = W.entry;
                target[F.title] = String(entry.title);
                target[F.keys] = entry.keys.map(String);
                target[F.content] = String(entry.content);
                target[F.disabled] = entry.enabled !== true;
                await saveLorebook(wi, name, data);
                postResult(requestId, true, { uid: Number(target[F.uid]) });
            });
        },

        /** [loaded] and `changed` as in saveLorebookEntry. */
        deleteLorebookEntry: function (requestId, name, uid, loaded) {
            answerChange(requestId, async function () {
                const wi = await worldInfo();
                const data = await readLorebookFresh(name);
                const target = data ? data[W.entries][uid] : null;
                if (target && loaded && !isSameEntry(toEntry(target), loaded)) {
                    postResult(requestId, false, { error: 'changed' });
                    return;
                }
                const deleted = data ? await wi[W.module.removeEntry](data, uid, { silent: true }) : false;
                if (deleted === true) await saveLorebook(wi, name, data);
                postResult(requestId, deleted === true, deleted === true ? {} : { error: 'notFound' });
            });
        },

        /**
         * Deletes the entries [uids] of lorebook [name] in one save, on the lorebook freshly loaded from
         * the server: everything else in the file stays, and so does an entry that isn't in [uids].
         * `ok` only once a fresh re-read shows them gone (SillyTavern's save doesn't report failures).
         */
        clearLorebookEntries: function (requestId, name, uids) {
            answerChange(requestId, async function () {
                const wi = await worldInfo();
                // A lorebook deleted elsewhere must not come back: SillyTavern reads a missing file as empty.
                await wi[W.module.updateList]();
                const data = await readLorebookFresh(name);
                if (!data) {
                    postResult(requestId, false, { error: 'notFound' });
                    return;
                }
                for (const uid of uids) await wi[W.module.removeEntry](data, uid, { silent: true });
                await wi[W.module.save](name, data, true);
                evict(wi, [name]);
                const saved = await wi[W.module.load](name);
                showInEditor(name);
                const left = saved && saved[W.entries];
                const ok = !!left && !uids.some(function (uid) { return hasOwn(left, uid); });
                postResult(requestId, ok, ok ? {} : { error: 'failed' });
            });
        },

        /**
         * Sets the lorebook's picture ([picture] null removes it): read, change, write on the
         * lorebook freshly loaded from the server, with SillyTavern's own load and save. `ok` only
         * once a fresh re-read shows the new value (SillyTavern's save doesn't report failures).
         */
        setLorebookPicture: function (requestId, name, picture) {
            answer(requestId, async function () {
                const wanted = picture === null ? null : storedPicture(picture);
                // Photos come only through setLorebookPhoto, which uploads them first.
                if (picture !== null && (!wanted || wanted.type !== 'character')) {
                    postResult(requestId, false, { error: 'failed' });
                    return;
                }
                const wi = await worldInfo();
                const saved = await changeLorebook(function () { return savePicture(wi, name, wanted); });
                const ok = saved.result === 'ok';
                postResult(requestId, ok, ok ? {} : { error: saved.result === 'notFound' ? 'notFound' : 'failed' });
                sendLorebooks(false);
                // The replaced or removed photo goes only once the change is saved.
                if (ok && saved.oldPhoto) await deletePhotoIfUnused(wi, saved.oldPhoto, name);
            });
        },

        /**
         * Sets a photo ([dataUrl], a JPEG `data:` URL the app has already shrunk) as the lorebook's
         * picture: uploads it into the app's photo folder, then saves it as setLorebookPicture does.
         * The new file is deleted again if the re-read shows it wasn't saved; the old photo only
         * once it was.
         */
        setLorebookPhoto: function (requestId, name, dataUrl) {
            answer(requestId, async function () {
                const ctx = context();
                const wi = await worldInfo();
                // Nothing is uploaded for a lorebook that is gone.
                await wi[W.module.updateList]();
                if (!ctx || lorebookNames(wi).indexOf(name) < 0) {
                    postResult(requestId, false, { error: ctx ? 'notFound' : 'failed' });
                    return;
                }
                const path = await uploadPhoto(ctx, dataUrl);
                const saved = await changeLorebook(function () { return savePicture(wi, name, { type: 'image', path: path }); });
                const ok = saved.result === 'ok';
                postResult(requestId, ok, ok ? {} : { error: saved.result === 'notFound' ? 'notFound' : 'failed' });
                sendLorebooks(false);
                // Only a save that surely didn't land drops the new file; a failed re-read keeps it.
                if (!ok) await deletePhotoIfUnused(wi, path, name);
                else if (saved.oldPhoto && saved.oldPhoto !== path) await deletePhotoIfUnused(wi, saved.oldPhoto, name);
            });
        },

        /** Posts `tokenCount` for [text] with SillyTavern's current tokenizer. */
        countTokens: function (requestId, text) {
            const ctx = context();
            if (!ctx) return;
            Promise.resolve(ctx[S.context.getTokenCountAsync](String(text)))
                .then(function (count) { post('tokenCount', { requestId: requestId, count: Number(count) || 0 }); })
                .catch(function (e) { postError('Token count failed: ' + e); });
        },
    };

    // ---- Personas -----------------------------------------------------------------------

    const P = S.personas;
    const PERSONA_PREVIEW_MAX_CHARS = 300;
    let personasModule = null;
    /**
     * Part of every persona picture URL. SillyTavern keeps no change time for persona pictures
     * and an upload keeps the file name, so this changes on a refresh and after an upload.
     */
    let personaPictureVersion = Date.now();

    /** SillyTavern's own personas.js module (the instance its UI uses), by absolute URL. */
    function personasApi() {
        if (!personasModule) personasModule = import(new URL(P.modulePath, location.href).href);
        return personasModule;
    }

    function personaNames(ctx) {
        return powerUser(ctx)[S.powerUser.personaNames] || {};
    }

    function personaDescriptor(ctx, id) {
        return (powerUser(ctx)[P.descriptions] || {})[id] || {};
    }

    function textField(object, key) {
        return typeof object[key] === 'string' ? object[key] : '';
    }

    function toPersona(ctx, id, active, maxDescription) {
        const descriptor = personaDescriptor(ctx, id);
        const thumbnail = ctx[S.context.getThumbnailUrl](P.thumbnailType, id);
        const description = textField(descriptor, P.descriptor.description);
        return {
            avatarId: id,
            name: String(personaNames(ctx)[id] || ''),
            title: textField(descriptor, P.descriptor.title),
            description: maxDescription ? description.slice(0, maxDescription) : description,
            pictureUrl: versionedUrl(thumbnail, personaPictureVersion),
            isActive: id === active,
            isDefault: powerUser(ctx)[P.defaultPersona] === id,
        };
    }

    /** When this page last changed persona settings itself (its save to the server may still be pending). */
    let lastPersonaWriteAt = 0;
    /** How many personas are being saved right now ([writePersona]). */
    let personaWrites = 0;
    const PERSONA_SYNC_SETTLE_MS = S.api.settingsSaveDelayMs * 5;
    /**
     * Set by the app (`setExtensionReported`) once this load's `leaseInfo` reports the desktop
     * extension. Starts false on every page load: not reported yet counts as no extension.
     */
    let extensionReported = false;

    function replaceContents(target, source) {
        Object.keys(target).forEach(function (key) { delete target[key]; });
        Object.assign(target, source);
    }

    /**
     * Copies the server's saved personas, descriptions and default into this page. The page
     * reads settings once, at load, and SillyTavern saves the whole settings file from the
     * page's copy, so a stale page would erase personas made elsewhere (the desktop) the next
     * time it saves. Skipped while this page saves a persona, and right after its own change, until
     * the debounced save has reached the server. Best effort: on failure the page keeps its copy.
     * Off once the app says the lease's `leaseInfo` reported the desktop extension
     * ([extensionReported]): every page that writes then loaded holding the lease.
     */
    async function syncPersonaSettings(ctx) {
        if (extensionReported) return;
        if (personaWrites > 0 || Date.now() - lastPersonaWriteAt < PERSONA_SYNC_SETTLE_MS) return;
        try {
            const response = await postJson(ctx, S.api.settings, {});
            if (!response.ok) throw new Error('HTTP ' + response.status);
            const body = await response.json();
            const saved = JSON.parse(body[S.api.settingsJson] || '{}')[S.api.settingsPowerUser];
            if (!saved || typeof saved[S.powerUser.personaNames] !== 'object') throw new Error('No personas in settings');
            const settings = powerUser(ctx);
            [S.powerUser.personaNames, P.descriptions].forEach(function (key) {
                const source = saved[key] && typeof saved[key] === 'object' ? saved[key] : {};
                if (settings[key] && typeof settings[key] === 'object') replaceContents(settings[key], source);
                else settings[key] = Object.assign({}, source);
            });
            if (typeof saved[P.defaultPersona] === 'string') settings[P.defaultPersona] = saved[P.defaultPersona];
            else delete settings[P.defaultPersona];
        } catch (e) {
            postError('Persona sync failed: ' + e);
        }
    }

    /** Refreshes persona settings from the server, then posts `personas`. */
    async function syncAndSendPersonas(refreshPictures) {
        const ctx = context();
        if (!ctx) return;
        await syncPersonaSettings(ctx);
        await sendPersonas(refreshPictures);
    }

    /** Posts `personas`. [refreshPictures] makes the app load every picture again. */
    async function sendPersonas(refreshPictures) {
        const ctx = context();
        if (!ctx) return;
        try {
            const api = await personasApi();
            if (refreshPictures) personaPictureVersion = Date.now();
            const active = api[P.module.active];
            const items = Object.keys(personaNames(ctx)).map(function (id) {
                return toPersona(ctx, id, active, PERSONA_PREVIEW_MAX_CHARS);
            });
            post('personas', { items: items });
        } catch (e) {
            postError('Personas failed: ' + e);
        }
    }

    let personasTimer = null;
    function schedulePersonas() {
        clearTimeout(personasTimer);
        personasTimer = setTimeout(function () { sendPersonas(false); }, LIST_DEBOUNCE_MS);
    }

    function postPersonaResult(requestId, ok, extra) {
        post('personaResult', Object.assign({ requestId: requestId, ok: ok }, extra || {}));
    }

    /**
     * Runs [action] for an existing persona [id] and answers [requestId]: `notFound` if there is
     * no such persona, `failed` if [action] throws or returns false, else ok plus what it returns.
     * Persona settings are refreshed from the server first; [writes] marks a change.
     */
    function answerPersona(requestId, id, action, writes) {
        Promise.resolve()
            .then(async function () {
                const ctx = context();
                if (!ctx) return { notFound: true };
                await syncPersonaSettings(ctx);
                if (!hasOwn(personaNames(ctx), id)) return { notFound: true };
                if (writes === true) lastPersonaWriteAt = Date.now();
                return action(ctx);
            })
            .then(function (result) {
                if (result && result.notFound) postPersonaResult(requestId, false, { error: 'notFound' });
                else if (result === false) postPersonaResult(requestId, false, { error: 'failed' });
                else postPersonaResult(requestId, true, result && typeof result === 'object' ? result : {});
                sendPersonas(false);
            })
            .catch(function (e) {
                postPersonaResult(requestId, false, { error: 'failed' });
                postError('Persona action failed: ' + e);
            });
    }

    /**
     * Runs SillyTavern's own /persona-* command callback with raw [args]: not through the
     * parser, so `{{user}}`, quotes and pipes in a description are saved as typed.
     */
    function personaCommand(ctx, name, args) {
        const command = slashCommand(ctx, name);
        return Promise.resolve(command.callback(args, ''));
    }

    /** How long SillyTavern's settings, which hold the personas, may take to be saved. With a picture's upload still below the app's own wait. */
    const PERSONA_SAVE_LIMIT_MS = 30000;

    /**
     * Runs the /persona-* command [name], which says it worked before anything is saved. Answers with the `id`
     * it returned, `isPictureSaved` (true without a picture) and `isSaved`: the server has the persona's texts.
     */
    async function writePersona(ctx, name, args) {
        const watch = args.avatar ? watchUpload(P.pictureUploadPath) : null;
        if (args.avatar && !watch) throw new Error('Cannot watch the picture upload');
        personaWrites++;
        try {
            const id = await personaCommand(ctx, name, args);
            const isPictureSaved = !watch || await watch.uploaded();
            const isSaved = !!id && await window.__ttSaveSettings(partKit, Date.now() + PERSONA_SAVE_LIMIT_MS);
            return { id: id, isPictureSaved: isPictureSaved, isSaved: isSaved };
        } finally {
            personaWrites--;
            if (watch) watch.stop();
        }
    }

    /**
     * The last new persona whose texts weren't saved although its picture file is on the server: `id`, `name`,
     * `descriptor` and `hasPicture` (its own, not SillyTavern's). SillyTavern lists such a file as an unnamed persona, so
     * the next try uses it again.
     */
    let unsavedPersona = null;

    /** Nobody has made a persona of the file [id] meanwhile: it isn't listed, or as SillyTavern lists a file without one. */
    function isPersonaFileFree(ctx, id) {
        const descriptor = personaDescriptor(ctx, id);
        return !hasOwn(personaNames(ctx), id) || (personaNames(ctx)[id] === P.unnamed &&
            !textField(descriptor, P.descriptor.title) && !textField(descriptor, P.descriptor.description));
    }

    /** [unsavedPersona], if the persona of [args] can use its file: never one with a picture for a persona without. */
    function reusablePersona(ctx, args) {
        const left = unsavedPersona;
        return left && (args.avatar || !left.hasPicture) && isPersonaFileFree(ctx, left.id) ? left : null;
    }

    /** Takes persona [id] out of the page's settings; its picture file stays. Answers with what was there. */
    function takePersonaOut(ctx, id) {
        const descriptions = powerUser(ctx)[P.descriptions] || {};
        const taken = { id: id, name: personaNames(ctx)[id], descriptor: descriptions[id] };
        delete personaNames(ctx)[id];
        delete descriptions[id];
        return taken;
    }

    /**
     * A new persona, as [writePersona] answers. One whose texts weren't saved is taken out of the page again, or a
     * second try would make two; that try goes on with the first one's picture file ([unsavedPersona]).
     */
    async function addPersona(ctx, args) {
        const left = reusablePersona(ctx, args);
        if (left) takePersonaOut(ctx, left.id);
        const before = Object.keys(personaNames(ctx));
        let made = null;
        try {
            if (left) {
                personaNames(ctx)[left.id] = left.name;
                powerUser(ctx)[P.descriptions][left.id] = left.descriptor;
                made = await writePersona(ctx, P.commands.update, Object.assign({}, args, { persona: left.id }));
            } else {
                made = await writePersona(ctx, P.commands.create, args);
            }
            if (left && made.isSaved) unsavedPersona = null;
            return made;
        } finally {
            if (!made || !made.isSaved) {
                Object.keys(personaNames(ctx)).filter(function (id) { return before.indexOf(id) < 0; }).forEach(function (id) {
                    const taken = takePersonaOut(ctx, id);
                    if (!made || made.id !== id) return;
                    const hasPicture = (!!args.avatar && made.isPictureSaved) || (!!left && left.hasPicture);
                    unsavedPersona = Object.assign(taken, { hasPicture: hasPicture });
                });
                // The server may have it although its answer was lost: this makes it match the page again.
                ctx[S.context.saveSettingsDebounced]();
            }
        }
    }

    /** Command arguments for the fields present in [fields]: name, title, description, picture (data URL). */
    function personaArgs(fields) {
        const args = {};
        ['name', 'title', 'description'].forEach(function (key) {
            if (typeof fields[key] === 'string') args[key] = fields[key];
        });
        if (typeof fields.picture === 'string' && fields.picture) {
            args.avatar = fields.picture;
            // No crop popup: the server crops and resizes to SillyTavern's avatar size.
            args.avatarPromptResize = 'false';
        }
        return args;
    }

    /**
     * Runs [change], which SillyTavern may save in the open chat, once that chat is there
     * ([whenChatLoaded]'s limit; false when it didn't arrive, or with [isForThisChat] when another chat
     * is open by then, and then it never runs). No re-read starts before its save.
     */
    async function asChatWrite(isForThisChat, change) {
        const asked = openChatRef();
        if (refusesChatWrite(context())) await whenChatLoaded();
        if (refusesChatWrite(context())) return false;
        const now = openChatRef();
        if (isForThisChat && asked && !(now && now.characterId === asked.characterId && now.chatFile === asked.chatFile)) return false;
        chatWrites++;
        try {
            return await change();
        } finally {
            chatWrites--;
            noteChatWrite();
        }
    }

    const personaActions = {
        /** With [refreshPictures] (the Personas screen opening), persona settings are re-read from the server too. */
        requestPersonas: function (refreshPictures) {
            if (refreshPictures === true) syncAndSendPersonas(true);
            else sendPersonas(false);
        },

        /**
         * Switches to persona [id] the way a click in SillyTavern's list does. With
         * [lockToChat] it is then locked to the open chat. Without, SillyTavern's auto-lock
         * setting is held off, so the open chat's lock never changes. Either can save the open chat
         * (the lock, a new greeting), so it waits for one that is being read ([asChatWrite]).
         */
        selectPersona: function (requestId, id, lockToChat) {
            answerPersona(requestId, id, async function (ctx) {
                const api = await personasApi();
                return asChatWrite(lockToChat === true, async function () {
                    if (lockToChat === true) {
                        await api[P.module.select](id);
                        await api[P.module.setLock](true, 'chat');
                        return true;
                    }
                    const settings = powerUser(ctx);
                    const autoLock = settings[P.autoLock];
                    settings[P.autoLock] = false;
                    try {
                        await api[P.module.select](id);
                    } finally {
                        settings[P.autoLock] = autoLock;
                    }
                    return true;
                });
            }, true);
        },

        /** Answers with `persona`: [id]'s full name, title and description. */
        requestPersona: function (requestId, id) {
            answerPersona(requestId, id, async function (ctx) {
                const api = await personasApi();
                return { persona: toPersona(ctx, id, api[P.module.active], 0) };
            });
        },

        /**
         * Creates a persona from [fields] without selecting it; answers with its avatar id once the server has it, and
         * `pictureSaved` false when only its picture didn't arrive.
         */
        createPersona: function (requestId, fields) {
            Promise.resolve()
                .then(async function () {
                    const args = Object.assign(personaArgs(fields || {}), { select: 'false' });
                    if (!args.name || !args.name.trim()) throw new Error('No name');
                    const ctx = context();
                    await syncPersonaSettings(ctx);
                    lastPersonaWriteAt = Date.now();
                    return addPersona(ctx, args);
                })
                .then(function (made) {
                    if (made.isSaved) {
                        personaPictureVersion = Date.now();
                        postPersonaResult(requestId, true, { avatarId: made.id, pictureSaved: made.isPictureSaved });
                    } else {
                        postPersonaResult(requestId, false, { error: 'failed' });
                    }
                    sendPersonas(false);
                })
                .catch(function (e) {
                    postPersonaResult(requestId, false, { error: 'failed' });
                    postError('Create persona failed: ' + e);
                });
        },

        /** Saves only the fields present in [fields]; every other persona field stays as it is. `ok` once the server has all of them. */
        savePersona: function (requestId, id, fields) {
            answerPersona(requestId, id, async function (ctx) {
                const args = Object.assign(personaArgs(fields || {}), { persona: id });
                const saved = await writePersona(ctx, P.commands.update, args);
                if (args.avatar) personaPictureVersion = Date.now();
                return saved.id === id && saved.isPictureSaved && saved.isSaved;
            }, true);
        },

        /** SillyTavern's own delete, including its cleanup of the default and the chat lock (saved in the open chat). */
        deletePersona: function (requestId, id) {
            answerPersona(requestId, id, async function (ctx) {
                return asChatWrite(false, async function () {
                    const deleted = await personaCommand(ctx, P.commands.remove, { persona: id, silent: 'true' });
                    if (unsavedPersona && unsavedPersona.id === id) unsavedPersona = null;
                    return String(deleted) === 'true';
                });
            }, true);
        },

        /**
         * Makes [id] the default persona, or removes it as default. No exported SillyTavern
         * function does this for a persona that isn't active; this is what its own toggle
         * does after the confirmation popup.
         */
        setDefaultPersona: function (requestId, id, isDefault) {
            answerPersona(requestId, id, async function (ctx) {
                const settings = powerUser(ctx);
                if (isDefault === true) settings[P.defaultPersona] = id;
                else if (settings[P.defaultPersona] === id) delete settings[P.defaultPersona];
                ctx[S.context.saveSettingsDebounced]();
                return true;
            }, true);
        },
    };

    /** The command arguments for the text fields present in [fields], exactly as typed. */
    function characterArgs(fields) {
        const args = {};
        Object.keys(S.characterFieldArgs).forEach(function (field) {
            if (typeof fields[field] === 'string') args[S.characterFieldArgs[field]] = fields[field];
        });
        return args;
    }

    /** How long a new character waits for SillyTavern's list to have it. It exists either way. */
    const CREATED_LIST_WAIT_MS = 5000;

    /**
     * Creates a character with the request of SillyTavern's own /char-create, without selecting it, and has
     * SillyTavern read its list again. Answers `characterResult` tagged [requestId] with the new avatar key, and
     * `pictureSaved` false when the character is there but its picture's upload failed. `noAnswer` when nobody
     * knows whether it was created, as the connection was lost meanwhile.
     */
    function createCharacter(requestId, fields) {
        Promise.resolve()
            .then(async function () {
                const f = fields || {};
                if (typeof f.name !== 'string' || !f.name.trim()) throw new Error('No name');
                const ctx = context();
                const id = await sendNewCharacter(ctx, f);
                const isPictureSaved = typeof f.picture !== 'string' || !f.picture || await uploadPortrait(ctx, id, f.picture);
                await Promise.race([learnCharacter(id), delay(CREATED_LIST_WAIT_MS)]);
                post('characterResult', { requestId: requestId, ok: true, avatar: id, pictureSaved: isPictureSaved });
            })
            .catch(function (e) {
                post('characterResult', { requestId: requestId, ok: false, error: e && e.isUnanswered ? 'noAnswer' : 'failed' });
                postError('Create character failed: ' + e);
            });
    }

    /** Sends the text [fields] as a new character. Resolves its avatar key; an error marked `isUnanswered`: it may exist. */
    async function sendNewCharacter(ctx, fields) {
        const body = {};
        Object.keys(S.characterCreate.fields).forEach(function (field) {
            if (typeof fields[field] === 'string') body[S.characterCreate.fields[field]] = fields[field];
        });
        body[S.characterCreate.fields.name] = fields.name.trim();
        const unanswered = function (e) { throw Object.assign(new Error('No answer: ' + e), { isUnanswered: true }); };
        const response = await postJson(ctx, S.characterCreate.path, body).catch(unanswered);
        if (!response.ok) throw new Error('Create HTTP ' + response.status);
        const id = await response.text().catch(unanswered);
        if (!id) throw new Error('No avatar key');
        return id;
    }

    /** Uploads [picture] (a data URL) as the portrait of [id], a character that was just created. Resolves whether it is there. */
    async function uploadPortrait(ctx, id, picture) {
        const K = S.characterCreate;
        try {
            const bytes = Uint8Array.from(atob(picture.slice(picture.indexOf(',') + 1)), function (c) { return c.charCodeAt(0); });
            const form = new FormData();
            form.append(K.picture, new Blob([bytes]), 'avatar.png');
            form.append(K.pictureOf, id);
            const headers = ctx[S.context.getRequestHeaders]({ [K.withoutContentType]: true });
            const response = await fetch(S.characterUpdate.avatarUploadPath, { method: 'POST', headers: headers, body: form });
            // A deleted character of the same name can have left its picture in the browser's cache.
            if (response.ok) fetch(ctx[S.context.getThumbnailUrl](S.thumbnailType, id), { cache: 'reload' }).catch(function () {});
            return response.ok;
        } catch (e) {
            postError('Portrait upload failed: ' + e);
            return false;
        }
    }

    function findCharacter(ctx, id) {
        const index = characterIndex(ctx, id);
        return index < 0 ? undefined : characterList(ctx)[index];
    }

    /**
     * Re-reads character [id]'s card from the server with SillyTavern's own getOneCharacter, which
     * replaces the page's copy (the list may hold only a shallow one). Resolves the fresh card, or
     * null when the page has no such character. getOneCharacter fails silently, so this throws when
     * the page's entry wasn't replaced. The open character keeps the chat that is on screen: SillyTavern
     * saves an opened chat's name in the card last, and until then the server names the one before, where
     * the next save would go.
     */
    async function rereadCard(ctx, id) {
        const before = findCharacter(ctx, id);
        if (!before) return null;
        await ctx[S.context.getOneCharacter](id);
        const after = findCharacter(ctx, id);
        if (!after || after === before) throw new Error('Card not re-read');
        const replaced = newestCard(before);
        if (replaced !== after) replacedBy.set(replaced, after);
        const now = context();
        if (currentCharacterId(now) === id) {
            const onScreen = settledChatFile(now) || replaced[S.character.chatFile];
            if (onScreen) after[S.character.chatFile] = onScreen;
        }
        return after;
    }

    /** Each card that [rereadCard] took out of SillyTavern's list, and the one it put there. */
    const replacedBy = new WeakMap();

    /** The card in [card]'s place after the reads that ended meanwhile. SillyTavern names a chat it opens only in that one. */
    function newestCard(card) {
        let newest = card;
        while (replacedBy.has(newest)) newest = replacedBy.get(newest);
        return newest;
    }

    /**
     * The open character's chat file, as last announced. Null while a chat is still being opened, or when what was
     * announced last is another character's: then only the card in SillyTavern's list names the open one.
     */
    function settledChatFile(ctx) {
        const isSettled = !chatLoading(ctx) && !chatAnnouncing(ctx) && appState.characterId === currentCharacterId(ctx);
        return isSettled ? appState.chatFile : null;
    }

    /** [card]'s text fields under the app's names, all as text; '' for one that is missing. */
    function cardFields(card) {
        const C = S.character;
        const text = function (value) { return typeof value === 'string' || typeof value === 'number' ? String(value) : ''; };
        const at = function (path) { return text(cardValue(card, path)); };
        const tags = card[C.tags];
        return {
            name: text(card[C.name]),
            description: text(card[C.description]),
            firstMessage: text(card[C.firstMessage]),
            personality: text(card[C.personality]),
            scenario: text(card[C.scenario]),
            reminder: at(C.reminder),
            reminderDepth: at(C.reminderDepth),
            reminderFrom: at(C.reminderFrom),
            startInstructions: at(C.startInstructions),
            endInstructions: at(C.endInstructions),
            // As the desktop shows them.
            notes: at(C.notes) || text(card[C.oldNotes]),
            tags: Array.isArray(tags) ? tags.map(text).filter(Boolean).join(', ') : text(tags),
            madeBy: at(C.madeBy),
            version: at(C.version),
            exampleChats: text(card[C.exampleChats]),
            otherGreetings: otherGreetings(card),
            lorebookEntries: cardLorebookEntries(card).length,
        };
    }

    /** [card]'s other greetings: [] when it has none, null when they aren't a list of texts (never to be written over). */
    function otherGreetings(card) {
        const list = cardValue(card, [S.character.data, S.character.alternateGreetings]);
        if (list === undefined || list === null) return [];
        return Array.isArray(list) && list.every(function (text) { return typeof text === 'string'; }) ? list : null;
    }

    /**
     * Reads character [id]'s card fresh from the server with SillyTavern's own getOneCharacter
     * (which also refreshes the page's copy), and answers `characterCard` tagged [requestId] with
     * its text fields ('' for one the card doesn't have), its other greetings and the number of
     * entries in the card's own lorebook. getOneCharacter
     * fails silently, so a read counts only when it replaced the page's entry.
     */
    function requestCharacterCard(requestId, id) {
        Promise.resolve()
            .then(function () { return rereadCard(context(), id); })
            .then(function (card) {
                if (!card) {
                    post('characterCard', { requestId: requestId, ok: false, error: 'notFound' });
                    return;
                }
                post('characterCard', Object.assign({ requestId: requestId, ok: true }, cardFields(card)));
            })
            .catch(function (e) {
                post('characterCard', { requestId: requestId, ok: false, error: 'failed' });
                postError('Character card failed: ' + e);
            });
    }

    /** How long after /char-update returns its picture upload's resource entry may still arrive. */
    const AVATAR_UPLOAD_WAIT_MS = 2000;
    /** The upload watch disarms itself after this long, past the app's 20 s wait (a hung command). */
    const UPLOAD_WATCH_MAX_MS = 25000;
    /**
     * The chat lorebook's save watch stays armed this long: a long chat over a slow link can take a
     * while to save, and a save it misses would put the old book back in the page while the file
     * has the new one. Below the app's own wait for the answer.
     */
    const CHAT_SAVE_WATCH_MAX_MS = 55000;

    function isSameOriginPath(url, path) {
        try {
            const u = new URL(url, location.href);
            return u.origin === location.origin && u.pathname.toLowerCase().replace(/\/+$/, '') === path;
        } catch (e) {
            return false;
        }
    }

    /**
     * Watches for the first [path] request that starts from now on. Passive (a PerformanceObserver
     * on resource entries, like the save watch), so the lease's fetch wrapper stays the only one.
     * `uploaded()` resolves true once that request answered 2xx, false on any other status, a
     * network error (status 0) or no entry within AVATAR_UPLOAD_WAIT_MS; `stop()` disarms it, and
     * it disarms itself after [maxMs] (UPLOAD_WATCH_MAX_MS by default). `isDone()`: the request has
     * ended. Null when the page has no PerformanceObserver.
     * Fails closed: a WebView older than Chrome 109 has no `responseStatus`, so every upload
     * there counts as failed.
     */
    function watchUpload(path, maxMs) {
        if (typeof PerformanceObserver !== 'function') return null;
        const armedAt = performance.now();
        let status = null;
        let onStatus = null;
        const observer = new PerformanceObserver(function (list) {
            list.getEntries().forEach(function (entry) {
                if (status !== null || entry.startTime < armedAt || !isSameOriginPath(entry.name, path)) return;
                if (isChatSave(entry) && !isSaveSince(entry, armedAt)) return;
                status = entry.responseStatus || 0;
                if (onStatus) onStatus();
            });
        });
        observer.observe({ type: 'resource' });
        const cap = setTimeout(stop, maxMs || UPLOAD_WATCH_MAX_MS);
        function stop() {
            clearTimeout(cap);
            observer.disconnect();
        }
        function uploaded() {
            return new Promise(function (resolve) {
                let timer = null;
                function finish() {
                    clearTimeout(timer);
                    stop();
                    resolve(status !== null && status >= 200 && status < 300);
                }
                if (status !== null) {
                    finish();
                    return;
                }
                onStatus = finish;
                timer = setTimeout(finish, AVATAR_UPLOAD_WAIT_MS);
            });
        }
        return { uploaded: uploaded, stop: stop, isDone: function () { return status !== null; } };
    }

    /** Whether [card]'s file is a V1 card; null when the page's copy doesn't say (lazy-loaded). */
    function isOldFormat(card) {
        const raw = card ? card[S.character.rawCard] : null;
        return typeof raw === 'string' ? JSON.parse(raw)[S.character.spec] === undefined : null;
    }

    /**
     * What has to be on character [id]'s card before /char-update writes [fields], in one merge:
     * - a V1 card gets the V2 mark and its whole `data` as SillyTavern serves it, or the fields the
     *   update doesn't send would be lost (see S.character.spec). Written from a fresh read only
     * - when the notes are cleared, the V1 notes go too, or the desktop would show those again
     * Most updates need neither and write nothing here. Throws when it can't read or write, so the
     * caller stops before the update. [signal] ends the write.
     */
    async function prepareCard(ctx, id, fields, signal) {
        const C = S.character;
        let card = findCharacter(ctx, id);
        // Only a V1 card can become V2, so a copy that already is V2 needs no fresh read.
        if (isOldFormat(card) !== false) card = await rereadCard(ctx, id);
        if (!card) throw new Error('No character');
        const body = {};
        if (isOldFormat(card)) {
            body[C.spec] = C.v2Spec;
            body[C.specVersion] = C.v2SpecVersion;
            body[C.data] = card[C.data];
        }
        if (fields.notes === '' && card[C.oldNotes]) body[C.oldNotes] = '';
        if (Object.keys(body).length === 0) return;
        body[C.id] = id;
        const response = await postJson(ctx, S.api.characterMerge, body, signal);
        if (!response.ok) throw new Error('Card merge HTTP ' + response.status);
    }

    /**
     * After a rename: gives the page [id]'s new name when it is the open character, so its next
     * reply uses it (the page keeps the name it opened the chat with). Never throws: the card is
     * already saved, and the name is right again once the chat is opened anew.
     */
    async function useNewName(id) {
        try {
            const script = await scriptModule();
            const ctx = context();
            if (currentCharacterId(ctx) === id) script[S.setCharacterName](findCharacter(ctx, id)[S.character.name]);
        } catch (e) {
            postError('New name not used in the open chat: ' + e);
        }
    }

    /** After a rename to [newName]: SillyTavern leaves the pictures under [oldName], where the gallery then looks too. Never throws. */
    function keepOldName(id, oldName, newName) {
        try {
            partKit.pictureProfiles().keepOldName(id, oldName, newName);
        } catch (e) {
            postError('Old name not kept: ' + (e && e.name));
        }
    }

    /** After a rename: SillyTavern leaves the expression pictures under [oldName], too. Never throws; the rename doesn't wait for it. */
    function keepExpressions(id, oldName) {
        try {
            const pictures = parts.map(function (part) { return part.expressionPictures; }).find(Boolean);
            if (pictures) pictures.keepAfterRename(id, oldName);
        } catch (e) {
            postError('Expression pictures not kept: ' + (e && e.name));
        }
    }

    /**
     * Updates character [id] with SillyTavern's own /char-update callback (not through the parser,
     * so `{{char}}`, quotes and pipes are saved as typed), sending only the text fields in [fields]
     * and `picture` (a `data:image/…` URL), with no crop popup; [prepareCard] goes first. A new
     * name changes only the card, never its file, and a blank one is refused. Answers
     * `characterResult` tagged [requestId]: ok only when SillyTavern returned [id] itself and, with
     * a picture, its upload answered 2xx (a failed upload only toasts).
     */
    function updateCharacter(requestId, id, fields) {
        const K = S.characterUpdate;
        const f = fields || {};
        const renames = typeof f.name === 'string';
        let oldName = '';
        let watch = null;
        Promise.resolve()
            .then(function () {
                if (typeof id !== 'string' || !id) throw new Error('No character');
                if (renames && !f.name.trim()) throw new Error('No name');
                return prepareCard(context(), id, f);
            })
            .then(function () {
                const card = findCharacter(context(), id);
                if (renames && card) oldName = card[S.character.name];
                const command = slashCommand(context(), K.command);
                const args = characterArgs(f);
                args[K.args.char] = id;
                args[K.args.avatarPromptResize] = 'false';
                if (typeof f.picture === 'string' && f.picture) {
                    watch = watchUpload(K.avatarUploadPath);
                    if (!watch) throw new Error('Cannot watch the picture upload');
                    args[K.args.avatar] = f.picture;
                }
                return command.callback(args, '');
            })
            .then(function (avatar) {
                if (avatar !== id) throw new Error('Not updated');
                // Before the picture's outcome: the new name is on the card either way.
                if (!renames) return null;
                keepOldName(id, oldName, f.name);
                return useNewName(id).then(function () { keepExpressions(id, oldName); });
            })
            .then(function () {
                return watch ? watch.uploaded() : true;
            })
            .then(function (uploaded) {
                if (!uploaded) throw new Error('Picture not uploaded');
                post('characterResult', { requestId: requestId, ok: true, avatar: id });
                // An untouched open chat of this character gets the new greeting, as on the desktop.
                refreshUntouchedGreeting(id, false);
            })
            .catch(function (e) {
                if (watch) watch.stop();
                post('characterResult', { requestId: requestId, ok: false, error: 'failed' });
                postError('Update character failed: ' + e);
            });
    }

    /**
     * Replaces character [id]'s other greetings with [greetings] (a list of texts), the one field
     * /char-update can't write: a merge that carries nothing else, after [prepareCard]. Answers
     * `characterResult` tagged [requestId]: ok only when the card, read again, holds exactly that
     * list. An untouched open chat of the character then gets the new greetings too.
     */
    function saveOtherGreetings(requestId, id, greetings) {
        Promise.resolve()
            .then(async function () {
                if (typeof id !== 'string' || !id) throw new Error('No character');
                if (!Array.isArray(greetings)) throw new Error('No list');
                await learnCharacter(id);
                const ctx = context();
                await prepareCard(ctx, id, {});
                const body = {};
                body[S.character.id] = id;
                setCardValue(body, [S.character.data, S.character.alternateGreetings], greetings);
                const response = await postJson(ctx, S.api.characterMerge, body);
                if (!response.ok) throw new Error('Card merge HTTP ' + response.status);
                const saved = otherGreetings(await rereadCard(ctx, id));
                const same = !!saved && saved.length === greetings.length &&
                    saved.every(function (text, i) { return text === greetings[i]; });
                if (!same) throw new Error('Not saved');
                post('characterResult', { requestId: requestId, ok: true, avatar: id });
                refreshUntouchedGreeting(id, false);
            })
            .catch(function (e) {
                post('characterResult', { requestId: requestId, ok: false, error: 'failed' });
                postError('Save other greetings failed: ' + e);
            });
    }

    /**
     * Deletes character [id] (avatar file name), its picture and all of its chats with SillyTavern's
     * own deleteCharacter, the function the desktop's Delete ends in. The page's chat is closed
     * first: after one delete SillyTavern is left in its "temporary chat" state, where the next
     * deleteCharacter would wait on a confirm popup in the hidden page. Answers `characterResult`
     * tagged [requestId]: ok only when SillyTavern returned true and its re-read list no longer has
     * [id]; `notFound` (not in the page's list), `busy` (a reply generating or not yet saved:
     * closing the chat then would lose it), `loading` (the open chat is being read), else `failed`.
     */
    function deleteCharacter(requestId, id) {
        function answer(ok, error) {
            post('characterResult', ok
                ? { requestId: requestId, ok: true, avatar: id }
                : { requestId: requestId, ok: false, error: error });
        }
        function isListed() {
            const ctx = context();
            return !!ctx && characterIndex(ctx, id) >= 0;
        }
        if (typeof id !== 'string' || !id || !isListed()) {
            answer(false, 'notFound');
            return;
        }
        const refused = chatWriteRefusal();
        if (refused) {
            answer(false, refused);
            return;
        }
        scriptModule()
            .then(function (script) {
                return script[S.closeCurrentChat]().then(function (closed) {
                    if (closed !== true) return 'busy';
                    const options = {};
                    options[S.deleteCharacterOptions.deleteChats] = true;
                    return script[S.deleteCharacter](id, options).then(function (deleted) {
                        return deleted === true && !isListed() ? 'ok' : 'failed';
                    });
                });
            })
            .then(function (outcome) {
                if (outcome === 'ok') answer(true); else answer(false, outcome);
            })
            .catch(function (e) {
                postError('Delete character failed: ' + e);
                answer(false, 'failed');
            });
    }

    function sendLists() {
        sendCharacters();
        sendRecentChats();
        sendLorebooks(false);
        sendPersonas(false);
    }

    let charactersTimer = null;
    function scheduleCharacters() {
        clearTimeout(charactersTimer);
        charactersTimer = setTimeout(sendLists, LIST_DEBOUNCE_MS);
    }

    let lorebooksTimer = null;
    function scheduleLorebooks() {
        clearTimeout(lorebooksTimer);
        lorebooksTimer = setTimeout(function () { sendLorebooks(false); }, LIST_DEBOUNCE_MS);
    }

    /** Avatar file name of the open character, or null (no character, or a group chat). */
    function currentCharacterId(ctx) {
        const index = ctx[S.context.characterId];
        const character = index === undefined ? undefined : characterList(ctx)[index];
        return character ? character[S.character.id] : null;
    }

    /**
     * Calls [done] once the message list has stopped moving: SillyTavern keeps growing and
     * scrolling a long chat (images, long messages) for a while after drawing it, and the
     * WebView shows blank tiles until it catches up. Gives up waiting after SETTLE_MAX_MS.
     */
    function whenChatSettled(done) {
        const chat = document.querySelector(S.dom.chat);
        const started = Date.now();
        let previous = null;
        function check() {
            requestAnimationFrame(function () {
                const current = chat ? chat.scrollTop + ':' + chat.scrollHeight : '';
                if (current === previous || Date.now() - started > SETTLE_MAX_MS) {
                    done();
                    return;
                }
                previous = current;
                setTimeout(check, SETTLE_POLL_MS);
            });
        }
        check();
    }

    function listen(ctx) {
        const events = ctx[S.context.eventSource];
        watchAnnouncements(ctx);
        watchChatSaves();
        events.on(eventName(ctx, S.events.chatChanged), function () {
            // Its messages are the server's now.
            if (unsavedChat) unsavedChat.stop();
            unsavedChat = null;
            const current = context();
            rememberOpenChat(current);
            checkStuck();
            branchAskedAt = -Infinity;
            post('chatChanged', { characterId: appState.characterId, chatFile: appState.chatFile });
            refreshChatDecorations();
        });
        S.events.charactersChanged.forEach(function (key) {
            const name = eventName(ctx, key);
            if (name) events.on(name, scheduleCharacters);
        });
        W.events.forEach(function (key) {
            const name = eventName(ctx, key);
            if (name) events.on(name, scheduleLorebooks);
        });
        P.events.forEach(function (key) {
            const name = eventName(ctx, key);
            if (name) events.on(name, schedulePersonas);
        });
        A.events.forEach(function (key) {
            const name = eventName(ctx, key);
            if (name) events.on(name, scheduleApiConnection);
        });
        // APP_READY re-fires for late listeners, so this also covers an injection after load.
        events.on(eventName(ctx, S.events.ready), function () {
            stopWatchingSetup();
            watchAnnouncements(ctx);
            post('ready');
            sendLists();
            sendApiConnection();
            readyParts(ctx);
        });
    }

    // ---- First-run setup: SillyTavern's welcome popup holds its start until it's answered.

    let setupObserver = null;
    let setupReported = false;

    /**
     * Until SillyTavern is ready, posts `setupNeeded` once when its welcome popup is open: it waits
     * for the user's name before it finishes starting, and only full SillyTavern shows it. The
     * popup is left alone; the name is the user's to give.
     */
    function watchForSetup() {
        if (setupReported || setupObserver || typeof MutationObserver !== 'function' || !document.body) return;
        if (reportSetupIfShown()) return;
        setupObserver = new MutationObserver(reportSetupIfShown);
        setupObserver.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['open'] });
    }

    function reportSetupIfShown() {
        if (setupReported || !document.querySelector(S.dom.welcomePopup)) return false;
        setupReported = true;
        stopWatchingSetup();
        post('setupNeeded');
        return true;
    }

    function stopWatchingSetup() {
        if (setupObserver) setupObserver.disconnect();
        setupObserver = null;
    }

    function waitForSillyTavern(startedAt) {
        const ctx = context();
        if (ctx) {
            try {
                listen(ctx);
                setUpChatScreen(ctx);
            } catch (e) {
                postError('Bridge setup failed: ' + e);
            }
            return;
        }
        if (Date.now() - startedAt > READY_TIMEOUT_MS) {
            postError('SillyTavern did not finish loading');
            return;
        }
        setTimeout(function () { waitForSillyTavern(startedAt); }, READY_POLL_MS);
    }

    // ---- Story chat: app state, generation state, message taps and actions, the input
    // bar's commands, swipes that never generate, the "…" card and the scroll button.

    const C = S.chatScreen;
    const SWIPE_END_CLASS = 'tt-swipe-end';
    const HAS_BACKGROUND_CLASS = 'tt-has-bg';
    const OWN_BACKGROUND_CLASS = 'tt-own-bg';
    /** Set by visual-novel.js: the character's picture is there instead of SillyTavern's background. */
    const VISUAL_NOVEL_CLASS = 'tt-vn';
    const BACKGROUND_SIZE_VAR = '--tt-bg-size';
    const BACKGROUND_Y_VAR = '--tt-bg-y';
    const DARK_CLASS = 'tt-dark';
    const TYPING_ID = 'tt-typing';
    const SCROLL_BUTTON_ID = 'tt-scroll-newest';
    const LATEST_ACTIONS_ID = 'tt-latest-actions';
    const LATEST_ACTION_CLASS = 'tt-latest-action';
    const LATEST_NAME_CLASS = 'tt-latest-name';
    const SCROLL_BUTTON_VISIBLE_CLASS = 'tt-visible';
    const SCROLL_AWAY_PX = 240;
    /** This close to the end of the chat counts as at the end. */
    const AT_END_PX = 80;
    const TEXT_SCALE_VAR = '--tt-text-scale';
    const TEXT_SCALED_CLASS = 'tt-text-scaled';
    const TEXT_SCALE_MIN = 0.5;
    const TEXT_SCALE_MAX = 3;
    const THEME_COLOR = /^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$/;
    const THEME_KEY = /^[a-z][a-zA-Z]*$/;
    /** Generation types the "…" card waits for (a reply that hasn't appeared yet). */
    const REPLY_TYPES = ['normal', 'regenerate'];

    /** What the app knows about this page; kept for the desktop Bridge's future heartbeat. */
    const appState = { foreground: true, characterId: null, chatFile: null };
    let generating = false;
    let generationType = null;
    let afterGeneration = [];
    /**
     * How long after a streamed reply ends a chat switch, re-read or new chat waits at most for
     * SillyTavern to save that reply, then goes ahead anyway (reported as an error). Only a cap:
     * the wait normally ends when the save completes. A big chat on a slow mobile link takes
     * 10–25 s to upload.
     */
    const REPLY_SAVE_WAIT_MS = 60000;
    /** performance.now() when the stop button last hid; -Infinity until a reply ends in this page. */
    let replyEndedAt = -Infinity;
    /** True once a chat save that started after the last reply ended has completed. */
    let replySaveDone = false;
    /** Disarms the last reply's save watch ([observeChatSave]), or null. */
    let replySaveWatch = null;
    /** How long a save can stay without an answer: SillyTavern's server ends a request after five minutes. */
    const SAVE_ANSWER_MAX_MS = 300000;
    /** How long after a reply's end its save starts at most. */
    const REPLY_SAVE_START_MS = 5000;
    /** How often [followChatSaves] looks. A shorter save is over before it matters; [watchChatSaves] sees it fail. */
    const SAVE_FOLLOW_MS = 500;
    let saveFollowTimer = null;
    /** performance.now() when [followChatSaves] last saw no save running. */
    let noSaveAt = 0;
    /** The running save started after this; null while none runs. */
    let saveSeenFrom = null;
    /** The chat whose last seen save hasn't worked yet: its `key` ([openChatKey]), when it was seen, and whether it failed. */
    let unsavedChat = null;
    /** The reply end already reported as not saved in time. */
    let replySaveReportedFor = null;
    /** True from a reply's end until the actions queued for it ran (after its save or the wait). */
    let replySettling = false;
    /** script.js's module once loaded, so its live exports can be read synchronously. */
    let scriptExports = null;
    let selectionAtPointerDown = false;
    let scrollScheduled = false;

    function jq() {
        return window[S.jQuery];
    }

    function chatOf(ctx) {
        return ctx[S.context.chat] || [];
    }

    /** [message]'s `send_date` as the string the app keys a message on ('' when it has none). */
    function sendDateOf(message) {
        return String(message[S.message.sendDate] == null ? '' : message[S.message.sendDate]);
    }

    /** The open chat's file name (without `.jsonl`), or null. */
    function currentChatFile(ctx) {
        const file = ctx[S.context.getCurrentChatId]();
        return typeof file === 'string' && file ? file : null;
    }

    function rememberOpenChat(ctx) {
        appState.characterId = currentCharacterId(ctx);
        appState.chatFile = currentChatFile(ctx);
    }

    function setInputText(input, text) {
        input.value = text;
        input.dispatchEvent(new Event(S.inputEvent, { bubbles: true }));
    }

    function clickElement(selector) {
        jq()(selector).trigger('click');
    }

    function messageElement(id) {
        return document.querySelector(S.dom.chat + ' ' + C.message + '[' + C.messageIdAttr + '="' + id + '"]');
    }

    function clickMessageButton(id, selector) {
        const element = messageElement(id);
        const button = element && element.querySelector(selector);
        if (!button) throw new Error('Message button not found');
        jq()(button).trigger('click');
    }

    /** The greeting of an untouched chat: SillyTavern's swipes loop there instead of generating. */
    function isPristineGreeting(ctx, id) {
        const metadata = ctx[S.context.chatMetadata] || {};
        return id === 0 && !metadata[S.chatMetadataTainted];
    }

    // -- Generation state: SillyTavern shows #mes_stop exactly while it generates.

    function isStopShown() {
        const stop = document.querySelector(C.stopButton);
        const display = stop ? stop.style.display : '';
        return display !== '' && display !== 'none';
    }

    function onStopButtonChanged() {
        checkStuck();
        const running = isStopShown();
        if (running === generating) return;
        generating = running;
        replyAskedAt = -Infinity;
        if (!running) {
            generationType = null;
            replyEndedAt = performance.now();
            watchReplySave();
            settleAfterReply();
        }
        followChatSaves();
        post('generationState', { running: running });
        refreshChatDecorations();
    }

    // -- Busy and stuck: SillyTavern refuses Send, Regenerate and Continue without a word while it
    //    generates, swipes, or a swipe waits for its reply's save (st-selectors.js, chatScreen).

    /**
     * How long Send may stay hidden with Stop hidden too (a reply's save after Stop) before the app
     * offers Refresh. Above a big chat's save on a slow mobile link (10–25 s, REPLY_SAVE_WAIT_MS).
     */
    const STUCK_AFTER_MS = 30000;
    /** The one timer for the current occurrence, or null. */
    let stuckTimer = null;
    /** How many times in a row [checkStuck] has found Send blocked. */
    let stuckLooks = 0;
    /** The user asked for a reply while the last one wasn't saved ([refusesReply]). */
    let saveRefused = false;
    /** The `cause` of the `pageStuck` posted last: `chat` or `reply`, null when nothing is stuck. */
    let stuck = null;

    /** How often a reported stuck state is looked at again: a chat arriving changes no body flag. */
    const STUCK_POLL_MS = 1000;

    /** SillyTavern's body flags that hide Send are set. */
    function sendHiddenByFlags() {
        const body = document.body;
        return !!body && (body.hasAttribute(C.generatingAttr) || body.hasAttribute(C.swipingAttr));
    }

    /** [message] is a picture the app added to the chat (pictures.js). */
    function isPicture(message) {
        return parts.some(function (part) { return !!part.isPicture && part.isPicture(message); });
    }

    /** A part's reply is on its way, but SillyTavern doesn't say so yet: it still checks the server first. */
    function replyStarting() {
        return parts.some(function (part) { return !!part.isReplyStarting && part.isReplyStarting(); });
    }

    /**
     * True when SillyTavern would ignore a send, regenerate or continue now: Stop shown, its
     * generating / swiping flags set, or a swipe or swipe-edit running. Also while a part's reply
     * is starting, when it would take a second one.
     */
    function isSillyTavernBusy(ctx) {
        if (generating || isStopShown() || sendHiddenByFlags()) return true;
        if (replyStarting()) return true;
        const swipe = ctx ? ctx[S.context.swipe] : null;
        const state = swipe && typeof swipe[S.swipeState] === 'function' ? swipe[S.swipeState]() : S.swipeStateNone;
        return state !== S.swipeStateNone;
    }

    /**
     * Nothing may ask for a reply now. [isSillyTavernBusy], and also until the last reply is saved: SillyTavern shows Send
     * again before that save. It then ignores a Send without a word, and skips the save of a reply that ends while
     * another save runs. If the save, or its check of the server, lasts, the app offers Refresh ([checkStuck]).
     */
    function refusesReply(ctx) {
        // Until SillyTavern has checked its server it hasn't read the last message yet, and another one would replace it.
        if (isReplyUnsaved() || isMessageUnread()) {
            saveRefused = true;
            checkStuck();
            return true;
        }
        return isSillyTavernBusy(ctx) || performance.now() - replyAskedAt < REPLY_START_WAIT_MS;
    }

    function isReplyUnsaved() {
        return replySavePending() || !!(scriptExports && (scriptExports[S.isChatSaving] || scriptExports[S.isSendPress]));
    }

    /**
     * Send is refused with no Stop to end it: hidden by the flags, the chat isn't all there ([chatIncomplete]), or a
     * save (or an unread message) the user has been refused for is still there. A save nobody waits for doesn't count, however slow.
     */
    function isSendBlocked() {
        if (isStopShown()) return false;
        const ctx = context();
        return sendHiddenByFlags() || (!!ctx && chatIncomplete(ctx)) || (saveRefused && (isReplyUnsaved() || isMessageUnread()));
    }

    /** What is stuck while [isSendBlocked]: the open chat's messages don't arrive, or the last reply's save doesn't end. */
    function stuckCause() {
        const ctx = context();
        return !!ctx && chatIncomplete(ctx) ? 'chat' : 'reply';
    }

    function reportStuck(cause) {
        if (cause === stuck) return;
        stuck = cause;
        post('pageStuck', { cause: cause });
    }

    /**
     * Called whenever [isSendBlocked] may have changed: looks again every second, and once it has been so
     * all the time for the bound, `pageStuck` with its cause, and the app offers Refresh. Posted with null
     * once it's over.
     */
    function checkStuck() {
        if (!isSendBlocked()) {
            if (stuckTimer !== null) clearTimeout(stuckTimer);
            stuckTimer = null;
            stuckLooks = 0;
            saveRefused = false;
            reportStuck(null);
            return;
        }
        if (stuckTimer !== null) return;
        stuckTimer = setTimeout(function () {
            stuckTimer = null;
            stuckLooks++;
            if (isSendBlocked() && stuckLooks * STUCK_POLL_MS >= STUCK_AFTER_MS) reportStuck(stuckCause());
            checkStuck();
        }, STUCK_POLL_MS);
    }

    /** Arms the save watch for the reply that just ended; its first chat save ends [replySavePending]. */
    function watchReplySave() {
        if (replySaveWatch) replySaveWatch();
        replySaveDone = false;
        replySaveWatch = observeChatSave(function () {
            replySaveDone = true;
            replySaveWatch = null;
        }, REPLY_SAVE_WAIT_MS);
    }

    /** Looks for a running save of the open chat ([isChatSaving]) from a reply's request until it is over. */
    function followChatSaves() {
        if (saveFollowTimer !== null) return;
        const now = performance.now();
        const isSaving = !!(scriptExports && scriptExports[S.isChatSaving]);
        if (!isSaving) saveSeenFrom = null;
        else if (saveSeenFrom === null) noteSave(noSaveAt);
        if (!isSaving) noSaveAt = now;
        const isUnread = isMessageUnread(); // asked each time: it also tells the app once the message is taken
        const isReplying = isUnread || generating || replyStarting() ||
            now - replyAskedAt < REPLY_START_WAIT_MS || !!(scriptExports && scriptExports[S.isSendPress]);
        if (!isReplying && !isSaving && now - replyEndedAt > REPLY_SAVE_START_MS) {
            // A request that failed before SillyTavern showed Stop ends without any other sign.
            drawAfterReply();
            return;
        }
        saveFollowTimer = setTimeout(function () {
            saveFollowTimer = null;
            followChatSaves();
        }, SAVE_FOLLOW_MS);
    }

    /** A save that started after [from] runs: the open chat is [unsavedChat] until one of its saves worked. */
    function noteSave(from) {
        saveSeenFrom = from;
        if (unsavedChat) unsavedChat.stop();
        const mine = { key: openChatKey(), at: performance.now(), hasFailed: false };
        mine.stop = observeRequest(function (entry) {
            if (!isChatSave(entry) || saveAskedAt(entry) < from) return false;
            mine.hasFailed = isFailed(entry);
            return !mine.hasFailed;
        }, function () {
            if (unsavedChat === mine) unsavedChat = null;
            // Another one may be running already.
            saveSeenFrom = null;
        }, null);
        unsavedChat = mine.stop && mine;
    }

    /**
     * A save that fails before [followChatSaves] looked leaves the open chat unsaved too. Any save's end draws again: a
     * swipe to a reply that is there already shows its end in no other way.
     */
    function watchChatSaves() {
        observeRequest(function (entry) {
            if (!isChatSave(entry)) return false;
            if (!unsavedChat && isFailed(entry)) {
                noteSave(saveAskedAt(entry));
                if (unsavedChat) unsavedChat.hasFailed = true;
            }
            drawAfterReply();
            return false;
        }, function () {}, null);
    }

    /** The entry's request got no answer, or another than a 2xx. False where the WebView doesn't tell. */
    function isFailed(entry) {
        return typeof entry.responseStatus === 'number' && !(entry.responseStatus >= 200 && entry.responseStatus < 300);
    }

    function openChatKey() {
        const ctx = context();
        return ctx ? JSON.stringify([currentCharacterId(ctx), currentChatFile(ctx)]) : null;
    }

    /**
     * The open chat has something its file doesn't: a message SillyTavern hasn't taken yet, a change that isn't saved yet,
     * or a save that is still on its way or failed. SillyTavern 1.20 stops waiting for a save after 60 s, but the save goes on. Reading the
     * chat again would drop what is new.
     */
    function isChatNewerThanFile() {
        if (isMessageUnread()) return true;
        if (partSaves > 0) return true;
        return unsavedChat !== null && unsavedChat.key === openChatKey() &&
            (unsavedChat.hasFailed || performance.now() - unsavedChat.at < SAVE_ANSWER_MAX_MS);
    }

    /**
     * True while the streamed reply that ended last (stop button hidden) isn't saved yet, for at
     * most REPLY_SAVE_WAIT_MS after its end. SillyTavern clears is_send_press and hides the stop
     * button before that reply's listeners and save run, so a switch, re-read or new chat in that
     * gap replaces the chat (or re-reads the file before the save lands) and the reply is lost.
     * Ends when a chat save that started after the reply's end has completed (any status), or when
     * SillyTavern clears its streaming processor (it does so only after awaiting that save). A
     * stream that failed saves nothing. Past the limit it reports once and answers false, so
     * nothing waits for good.
     */
    function replySavePending() {
        const processor = scriptExports ? scriptExports[S.streamingProcessor] : null;
        if (generating || replySaveDone || !processor || processor[S.streamingFailed]) return false;
        if (performance.now() - replyEndedAt < REPLY_SAVE_WAIT_MS) return true;
        if (replySaveReportedFor !== replyEndedAt) {
            replySaveReportedFor = replyEndedAt;
            postError('Reply not saved within ' + REPLY_SAVE_WAIT_MS + ' ms of its end; going ahead');
        }
        return false;
    }

    /** Runs the actions queued for the end of the reply once it's saved ([replySavePending]). */
    function settleAfterReply() {
        // A new reply started meanwhile: its end runs the queue.
        if (generating) {
            replySettling = false;
            return;
        }
        if (replySavePending()) {
            replySettling = true;
            setTimeout(settleAfterReply, SWITCH_POLL_MS);
            return;
        }
        replySettling = false;
        runAfterGeneration();
        drawAfterReply();
    }

    /**
     * Draws again when something ends that hides what only shows while no reply runs ([isReplyRunning]): Stop goes away
     * before a streamed reply is saved, and nothing else in the chat changes after that.
     */
    function drawAfterReply() {
        try {
            refreshChatDecorations();
        } catch (e) {
            postError('Chat not drawn again: ' + (e && e.name));
        }
    }

    /** SillyTavern takes its flags away once a swipe that asked for a reply is over, after that reply's save. */
    function onBodyFlagsChanged() {
        checkStuck();
        if (!sendHiddenByFlags()) drawAfterReply();
    }

    function whenNotGenerating(fn) {
        if (generating || replySettling || replyStarting()) afterGeneration.push(fn);
        else fn();
    }

    function runAfterGeneration() {
        const queued = afterGeneration;
        afterGeneration = [];
        queued.forEach(function (fn) {
            try {
                fn();
            } catch (e) {
                postError('Deferred chat action failed: ' + e);
            }
        });
    }

    /** The chat SillyTavern's running or last impersonate is for: by the time its text is there, another one may be opening. */
    let impersonateChat = null;

    function onGenerationStarted(type, options, dryRun) {
        if (dryRun || type === S.scene.types.quiet) return;
        generationType = type;
        const ctx = type === S.scene.types.impersonate ? context() : null;
        if (ctx) impersonateChat = { characterId: currentCharacterId(ctx), chatFile: currentChatFile(ctx) };
        refreshChatDecorations();
    }

    // -- Decorations: the swipe-end mark, the "…" card, the background flag, the scroll button.

    /** Marks the latest message when it shows its last reply, so the CSS hides its right arrow. */
    function markSwipeEnd(ctx) {
        document.querySelectorAll('.' + SWIPE_END_CLASS).forEach(function (el) {
            el.classList.remove(SWIPE_END_CLASS);
        });
        const chat = chatOf(ctx);
        const id = chat.length - 1;
        const message = chat[id];
        if (!message || message[S.message.isUser] || message[S.message.isSystem]) return;
        if (isPristineGreeting(ctx, id)) return;
        const swipes = Array.isArray(message[S.message.swipes]) ? message[S.message.swipes].length : 1;
        if (Number(message[S.message.swipeId] || 0) < swipes - 1) return;
        const element = messageElement(id);
        if (element) element.classList.add(SWIPE_END_CLASS);
    }

    function lastMessageElement(chatElement) {
        const messages = chatElement.querySelectorAll(C.message);
        return messages.length ? messages[messages.length - 1] : null;
    }

    /**
     * "…" on the character's side until SillyTavern adds the reply's own message: after a message of
     * the user's, or whatever comes last when a part waits for its reply (one asked for in the Scene sheet),
     * then from the tap on, also while SillyTavern still checks the server and shows no Stop.
     */
    function updateTypingCard() {
        const chatElement = document.querySelector(S.dom.chat);
        if (!chatElement) return;
        const last = lastMessageElement(chatElement);
        const asksQuietly = parts.some(function (part) { return !!part.isAskingQuietly && part.isAskingQuietly(); });
        const waiting = parts.some(function (part) { return !!part.isReplyAwaited && part.isReplyAwaited(); }) ||
            (generating && !asksQuietly && REPLY_TYPES.indexOf(generationType) >= 0 && (!last || last.getAttribute(C.isUserAttr) === 'true'));
        let card = document.getElementById(TYPING_ID);
        if (!waiting) {
            if (card) card.remove();
            return;
        }
        if (!card) {
            card = document.createElement('div');
            card.id = TYPING_ID;
            card.setAttribute('role', 'status');
            card.setAttribute('aria-label', 'Writing a reply');
            card.innerHTML = '<span></span><span></span><span></span>';
        }
        if (chatElement.lastElementChild !== card) {
            chatElement.appendChild(card);
            chatElement.scrollTop = chatElement.scrollHeight;
        }
    }

    /**
     * #bg1's background-image, or 'none'; SillyTavern's transparent placeholder counts as none.
     * Reads the inline value SillyTavern sets first: #bg1 fades with a background-image
     * transition, so the computed value is still the old image when the style mutation fires.
     */
    function chatBackgroundImage() {
        const background = document.querySelector(S.dom.background);
        const image = background ? background.style.backgroundImage || getComputedStyle(background).backgroundImage : 'none';
        const match = /url\(["']?(.*?)["']?\)/.exec(image || '');
        const file = match ? match[1].split(/[?#]/)[0].split('/').pop() : '';
        return !image || file === S.dom.transparentBackgroundFile ? 'none' : image;
    }

    /** The app draws a picture of its own behind the page (`setChatBackground`). */
    let hasOwnBackground = false;

    /** The character's picture in visual novel mode comes first, then the app's own background, then SillyTavern's. */
    function updateBackgroundFlag() {
        const isHidden = document.body.classList.contains(VISUAL_NOVEL_CLASS);
        document.body.classList.toggle(OWN_BACKGROUND_CLASS, !isHidden && hasOwnBackground);
        document.body.classList.toggle(HAS_BACKGROUND_CLASS, !isHidden && (hasOwnBackground || chatBackgroundImage() !== 'none'));
        updateBackgroundGeometry();
    }

    /**
     * Keeps SillyTavern's background picture still while the page's height changes (the app's input
     * bar growing, the keyboard). #bg1 itself follows the page, but the picture inside it gets a fixed
     * size and offset: what `cover` gives at the tallest height seen at this width, centered as there.
     * A shorter page then only hides the picture's bottom instead of rescaling it. Passed to
     * clean-theme.css as --tt-bg-size / --tt-bg-y; a new width (rotation) starts over.
     */
    let backgroundWidth = 0;
    let backgroundHeight = 0;
    let backgroundImage = null; // { url, width, height } once loaded

    function updateBackgroundGeometry() {
        if (window.innerWidth !== backgroundWidth) {
            backgroundWidth = window.innerWidth;
            backgroundHeight = 0;
        }
        backgroundHeight = Math.max(backgroundHeight, window.innerHeight);
        const url = backgroundImageUrl();
        if (!url) return;
        if (!backgroundImage || backgroundImage.url !== url) {
            loadBackgroundImage(url);
            return;
        }
        const scale = Math.max(backgroundWidth / backgroundImage.width, backgroundHeight / backgroundImage.height);
        const width = backgroundImage.width * scale;
        const height = backgroundImage.height * scale;
        const root = document.documentElement.style;
        root.setProperty(BACKGROUND_SIZE_VAR, width + 'px ' + height + 'px');
        root.setProperty(BACKGROUND_Y_VAR, (backgroundHeight - height) / 2 + 'px');
    }

    function backgroundImageUrl() {
        const match = /url\(["']?(.*?)["']?\)/.exec(chatBackgroundImage());
        return match ? match[1] : null;
    }

    function loadBackgroundImage(url) {
        const image = new Image();
        image.onload = function () {
            if (backgroundImageUrl() !== url || !image.naturalWidth || !image.naturalHeight) return;
            backgroundImage = { url: url, width: image.naturalWidth, height: image.naturalHeight };
            updateBackgroundGeometry();
        };
        image.src = url;
    }

    function scrollButton() {
        let button = document.getElementById(SCROLL_BUTTON_ID);
        const sheld = document.querySelector(S.dom.sheld);
        if (button || !sheld) return button;
        button = document.createElement('div');
        button.id = SCROLL_BUTTON_ID;
        button.setAttribute('role', 'button');
        button.setAttribute('aria-label', 'Scroll to the newest message');
        button.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true">' +
            '<path d="M7.41 8.59 12 13.17l4.59-4.58L18 10l-6 6-6-6z"/></svg>';
        button.addEventListener('click', function () {
            const chatElement = document.querySelector(S.dom.chat);
            if (chatElement) chatElement.scrollTo({ top: chatElement.scrollHeight, behavior: 'smooth' });
        });
        sheld.appendChild(button);
        return button;
    }

    function updateScrollButton() {
        scrollScheduled = false;
        const chatElement = document.querySelector(S.dom.chat);
        const button = scrollButton();
        if (!chatElement || !button) return;
        const away = chatElement.scrollHeight - chatElement.scrollTop - chatElement.clientHeight > SCROLL_AWAY_PX;
        button.classList.toggle(SCROLL_BUTTON_VISIBLE_CLASS, away);
    }

    /**
     * Runs [change], which makes the chat's messages taller or shorter, or moves its top edge. At either end of the chat it
     * stays there; elsewhere the message at the top edge stays at that edge, at about the same line. [inset]: how far under the
     * edge messages can be read, in pixels, asked before and after the change; nothing without it.
     */
    function keepReadingPlace(change, inset) {
        const chatElement = document.querySelector(S.dom.chat);
        if (!chatElement) {
            change();
            return;
        }
        const isAtEnd = chatElement.scrollHeight - chatElement.scrollTop - chatElement.clientHeight < AT_END_PX;
        const isAtStart = chatElement.scrollTop <= 0;
        const edge = function () { return chatElement.getBoundingClientRect().top + (inset ? inset() : 0); };
        const top = edge();
        const message = isAtEnd ? null : Array.prototype.find.call(chatElement.querySelectorAll(C.message), function (element) {
            return element.getBoundingClientRect().bottom > top;
        });
        const before = message ? message.getBoundingClientRect() : null;
        change();
        if (isAtEnd) {
            chatElement.scrollTop = chatElement.scrollHeight;
        } else if (isAtStart) {
            chatElement.scrollTop = 0;
        } else if (before && before.height > 0) {
            const after = message.getBoundingClientRect();
            const read = Math.max(0, top - before.top) / before.height;
            const gap = Math.max(0, before.top - top);
            chatElement.scrollTop += after.top + read * after.height - gap - edge();
        }
        parts.forEach(function (part) { if (part.onPlaceKept) part.onPlaceKept(); });
    }

    function scheduleScrollButton() {
        if (scrollScheduled) return;
        scrollScheduled = true;
        requestAnimationFrame(updateScrollButton);
    }

    // -- Regenerate and Continue under the latest message (clean mode only, by CSS).

    /** Fixed markup: the Material icons refresh and fast_forward. */
    const LATEST_ACTION_BUTTONS = {
        regenerate: '<button type="button" class="tt-latest-action" data-action="regenerate" aria-label="Regenerate">' +
            '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 ' +
            '-7.99,8s3.57,8 7.99,8c3.73,0 6.84,-2.55 7.73,-6h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 ' +
            '6,-6c1.66,0 3.14,0.69 4.22,1.78L13,11h7V4l-2.35,2.35z"/></svg></button>',
        continue: '<button type="button" class="tt-latest-action" data-action="continue" aria-label="Continue">' +
            '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4,18l8.5,-6L4,6v12zM13,6v12l8.5,-6L13,6z"/></svg></button>',
    };

    /**
     * Which icons go under the latest message: Regenerate unless it's an untouched greeting,
     * Continue unless it's the user's; none under a picture, which both would replace or change. Hidden from the AI and being edited are left to the CSS
     * (SillyTavern fires no event for either), so the row is rendered for them and hidden there.
     */
    function latestActionNames(ctx, id, message) {
        const names = [];
        if (isPicture(message)) return names;
        if (!isPristineGreeting(ctx, id)) names.push('regenerate');
        if (!message[S.message.isUser]) names.push('continue');
        return names;
    }

    function latestActionsRow() {
        let row = document.getElementById(LATEST_ACTIONS_ID);
        if (row) return row;
        row = document.createElement('div');
        row.id = LATEST_ACTIONS_ID;
        row.addEventListener('click', onLatestActionClick);
        return row;
    }

    /**
     * Puts the row inside the latest message (it moves with it). Removed while generating and
     * outside clean mode, so a page without clean-theme.css never shows it.
     */
    function updateLatestActions(ctx) {
        const chat = chatOf(ctx);
        const id = chat.length - 1;
        const message = chat[id];
        const clean = document.body.classList.contains(S.cleanClass);
        const element = message && clean && !generating ? messageElement(id) : null;
        const names = element ? latestActionNames(ctx, id, message) : [];
        const existing = document.getElementById(LATEST_ACTIONS_ID);
        if (!names.length) {
            if (existing) existing.remove();
            return;
        }
        const row = latestActionsRow();
        const key = names.join(' ');
        if (row.dataset.actions !== key) {
            row.dataset.actions = key;
            row.innerHTML = names.map(function (name) { return LATEST_ACTION_BUTTONS[name]; }).join('');
        }
        if (row.parentElement !== element || element.lastElementChild !== row) element.appendChild(row);
    }

    function onLatestActionClick(event) {
        if (!document.body.classList.contains(S.cleanClass) || document.body.classList.contains(EDIT_GUARD_CLASS) || generating) return;
        const button = event.target instanceof Element ? event.target.closest('.' + LATEST_ACTION_CLASS) : null;
        const element = button ? button.closest(C.message) : null;
        const ctx = context();
        if (!element || !ctx) return;
        const id = Number(element.getAttribute(C.messageIdAttr));
        const message = chatOf(ctx)[id];
        const action = button.dataset.action;
        // Checked again at tap time, so a row left on a message that changed can't run anything.
        if (!message || id !== chatOf(ctx).length - 1 || message[S.message.isSystem] ||
            latestActionNames(ctx, id, message).indexOf(action) < 0) return;
        post('latestActionTapped', {
            messageId: id,
            sendDate: sendDateOf(message),
            action: action,
        });
    }

    /**
     * The latest message's name as a real element (clean mode only; the CSS hides the message's
     * ::after name there). A pseudo-element isn't a tap target, so Chrome's touch adjustment moved a
     * tap on the name to the nearest button, Regenerate or Continue just above it. This element has
     * its own click listener, so a tap on it stays on it and bubbles to onChatClick: the sheet opens.
     */
    function updateLatestName(ctx) {
        const chat = chatOf(ctx);
        const element = chat.length && document.body.classList.contains(S.cleanClass) ? messageElement(chat.length - 1) : null;
        let name = document.querySelector('.' + LATEST_NAME_CLASS);
        if (!element) {
            if (name) name.remove();
            return;
        }
        if (!name) {
            name = document.createElement('div');
            name.className = LATEST_NAME_CLASS;
            name.addEventListener('click', function () { /* a tap target; onChatClick handles it */ });
        }
        name.textContent = element.getAttribute(C.nameAttr) || '';
        if (name.parentElement !== element || element.lastElementChild !== name) element.appendChild(name);
    }

    function refreshChatDecorations() {
        const ctx = context();
        if (!ctx) return;
        markSwipeEnd(ctx);
        updateLatestActions(ctx);
        updateLatestName(ctx);
        parts.forEach(function (part) { if (part.onDecorate) part.onDecorate(); });
        updateTypingCard();
        scheduleScrollButton();
    }

    // -- Message taps (clean mode only).

    /** A finger down on a picture this long opens its actions: a tap shows it large. */
    const LONG_PRESS_MS = 500;
    const PRESS_MOVE_PX = 10;
    /** The finger on a picture: `{ element, x, y, timer, isOver }`, `isOver` once it was long enough; or null. */
    let press = null;

    function onChatPointerDown(event) {
        const selection = window.getSelection();
        selectionAtPointerDown = !!selection && !selection.isCollapsed;
        endPress();
        press = null;
        const tapped = tappedMessage(event);
        if (!tapped || !isPicture(tapped.message)) return;
        press = { x: event.clientX, y: event.clientY, isOver: false, timer: setTimeout(function () { onLongPress(tapped); }, LONG_PRESS_MS) };
    }

    function onChatPointerMove(event) {
        if (press && Math.hypot(event.clientX - press.x, event.clientY - press.y) > PRESS_MOVE_PX) endPress();
    }

    /** The finger is gone, moved away or was taken over. The click of a long press may still come, and is the last of it. */
    function endPress() {
        const mine = press;
        if (!mine) return;
        clearTimeout(mine.timer);
        setTimeout(function () { if (press === mine) press = null; }, LONG_PRESS_MS);
    }

    function onLongPress(tapped) {
        if (press) {
            clearTimeout(press.timer);
            if (press.isOver) return;
            press.isOver = true;
        }
        postTapped(tapped);
    }

    /** Android tells of a long press itself, sometimes before the timer, which it then ends. */
    function onChatContextMenu(event) {
        const tapped = tappedMessage(event);
        if (!tapped || !isPicture(tapped.message)) return;
        event.preventDefault();
        onLongPress(tapped);
    }

    /** The message a tap in the clean chat is for, `{ id, message }`; null on what has a tap of its own, and while it is edited. */
    function tappedMessage(event) {
        const target = event.target;
        if (!document.body.classList.contains(S.cleanClass) || !(target instanceof Element) || target.closest(C.tapIgnore)) return null;
        const element = target.closest(C.message);
        if (!element || element.querySelector(C.editTextarea)) return null;
        const ctx = context();
        const id = Number(element.getAttribute(C.messageIdAttr));
        const message = ctx ? chatOf(ctx)[id] : null;
        return message ? { id: id, message: message } : null;
    }

    function postTapped(tapped) {
        post('messageTapped', describeTappedMessage(context(), tapped.id, tapped.message));
    }

    function onChatClick(event) {
        if (!document.body.classList.contains(S.cleanClass)) return;
        if (press && press.isOver) {
            press = null;
            return;
        }
        if (selectionAtPointerDown) {
            // A tap while text is selected only clears the selection.
            selectionAtPointerDown = false;
            const selection = window.getSelection();
            if (selection) selection.removeAllRanges();
            return;
        }
        const tapped = tappedMessage(event);
        if (!tapped || parts.some(function (part) { return !!part.onTapped && part.onTapped(tapped.message); })) return;
        postTapped(tapped);
    }

    function describeTappedMessage(ctx, id, message) {
        const isHidden = !!message[S.message.isSystem];
        return {
            messageId: id,
            sendDate: sendDateOf(message),
            name: String(message[S.message.name] || ''),
            isHidden: isHidden,
            isPicture: isPicture(message),
            deletesMemory: parts.some(function (part) { return !!part.deletesMemory && part.deletesMemory(id); }),
        };
    }

    // -- Message actions, each through SillyTavern's own handler or function.

    function regenerate(ctx, id) {
        const message = chatOf(ctx)[id];
        if (message[S.message.isUser]) {
            // SillyTavern: regenerating on a user message asks the character to reply.
            clickElement(C.options.regenerate);
            return;
        }
        // A new swipe past the last one: SillyTavern generates it and, if that fails, shows
        // the last existing reply again. Not awaited: the answer means "started".
        const swipes = Array.isArray(message[S.message.swipes]) ? message[S.message.swipes].length : 1;
        Promise.resolve(ctx[S.context.swipe].to(null, S.swipeRight, { forceMesId: id, forceSwipeId: swipes }))
            .catch(function (e) { postError('Regenerate failed: ' + e); });
    }

    const MESSAGE_ACTIONS = {
        copy: function (ctx, id) {
            return { text: String(chatOf(ctx)[id][S.message.text] || '') };
        },
        edit: function (ctx, id) { clickMessageButton(id, C.buttons.edit); },
        branch: function (ctx, id) {
            branchAskedAt = performance.now();
            clickMessageButton(id, C.buttons.branch);
        },
        hide: function (ctx, id) { clickMessageButton(id, C.buttons.hide); },
        show: function (ctx, id) { clickMessageButton(id, C.buttons.unhide); },
        delete: async function (ctx, id) {
            const after = parts.map(function (part) { return part.beforeDelete ? part.beforeDelete(id) : null; });
            await ctx[S.context.deleteMessage](id);
            after.forEach(function (step) { if (step) step().catch(function (e) { postError('After a delete: ' + (e && e.name)); }); });
        },
        continue: function () { clickElement(C.options.continue); },
        regenerate: regenerate,
    };

    /** SillyTavern's script.js module (exports that aren't on getContext()), by absolute URL. */
    function scriptModule() {
        return import(new URL(S.scriptModulePath, location.href).href).then(function (module) {
            scriptExports = module;
            return module;
        });
    }

    /**
     * Runs [work], in which SillyTavern deletes chat [chatFile]. It reports nothing when the server refuses, so this
     * resolves true only if CHAT_DELETED fired for that file (server said OK).
     */
    async function isChatDeletedBy(ctx, chatFile, work) {
        const events = ctx[S.context.eventSource];
        const name = eventName(ctx, S.events.chatDeleted);
        let deleted = false;
        function onDeleted(file) {
            if (file === chatFile) deleted = true;
        }
        events.on(name, onDeleted);
        try {
            await work();
            return deleted;
        } finally {
            events.removeListener(name, onDeleted);
        }
    }

    /** Deletes chat [chatFile] of character [index] with SillyTavern's own function; true once the server did it. */
    function deleteChatFile(ctx, index, chatFile) {
        return isChatDeletedBy(ctx, chatFile, async function () {
            const script = await scriptModule();
            await script[S.deleteCharacterChatByName](String(index), chatFile);
        });
    }

    /**
     * SillyTavern draws its start page, with the latest chats, as the open chat is closed, so before that chat is
     * deleted. Draws it again without the chat, as SillyTavern does after a delete on that page.
     */
    function refreshStartPage() {
        import(new URL(S.welcomeModulePath, location.href).href)
            .then(function (module) { return module[S.openWelcomeScreen]({ force: true }); })
            .catch(function (e) { postError('Start page not refreshed: ' + (e && e.name)); });
    }

    /**
     * Restart chat: SillyTavern starts a new chat, then deletes the open one. Null when both worked, `notDeleted` when
     * the new chat is there but the old one wasn't deleted, `failed` when no new chat was started.
     */
    async function restartChat(script, characterId) {
        const ctx = context();
        const old = currentChatFile(ctx);
        try {
            const isDeleted = await isChatDeletedBy(ctx, old, function () { return script[S.doNewChat]({ deleteCurrentChat: true }); });
            if (isDeleted) return null;
        } catch (e) {
            postError('Restart chat failed: ' + e);
        }
        return showsCharacter(characterId) && currentChatFile(context()) !== old ? 'notDeleted' : 'failed';
    }

    const M = S.model;
    /** How long Connect waits for SillyTavern's attempt, as the lease does after a takeover. */
    const CONNECT_WAIT_MS = 10000;

    function isModelConnected(ctx) {
        const status = ctx && ctx[M.onlineStatus];
        return typeof status === 'string' && status !== M.noConnection;
    }

    /**
     * Resolves true once SillyTavern reports a connection, or after CONNECT_WAIT_MS with its status
     * then. It fires no event when an attempt fails, so the wait is the only end it has.
     */
    function waitForModel(ctx) {
        return new Promise(function (resolve) {
            const events = ctx[S.context.eventSource];
            const name = eventName(ctx, M.statusChanged);
            let timer = null;
            function finish(connected) {
                clearTimeout(timer);
                events.removeListener(name, onChange);
                resolve(connected);
            }
            function onChange(status) {
                if (typeof status === 'string' && status !== M.noConnection) finish(true);
            }
            events.on(name, onChange);
            timer = setTimeout(function () { finish(isModelConnected(context())); }, CONNECT_WAIT_MS);
        });
    }

    /**
     * Presses the selected API's connect button unless SillyTavern is connected or already
     * connecting (a press would start a second status check), then waits for the attempt.
     * Outcome: `alreadyConnected`, `pressed`, `alreadyConnecting`, `noButton` or `noContext`.
     */
    async function connectModel() {
        const ctx = context();
        if (!ctx) return { outcome: 'noContext', connected: false };
        if (isModelConnected(ctx)) return { outcome: 'alreadyConnected', connected: true };
        const api = ctx[M.mainApi];
        const selector = hasOwn(M.connectButtons, api) ? M.connectButtons[api] : null;
        const button = selector ? document.querySelector(selector) : null;
        // Subscribed before the press: some sources (Custom) set their status inside the click handler.
        const connected = waitForModel(ctx);
        let outcome = 'noButton';
        if (button && button.classList.contains(M.connectingClass)) {
            outcome = 'alreadyConnecting';
        } else if (button) {
            button.click();
            outcome = 'pressed';
        }
        return { outcome: outcome, connected: await connected };
    }

    /**
     * `chatResult` error for a command that would generate while no model is connected: SillyTavern's
     * `Generate` returns early then, silently, leaving the text in its own textarea (verified in
     * SillyTavern 1.19.1's script.js).
     */
    const NOT_CONNECTED = 'notConnected';
    /** Message actions that start a generation. */
    const GENERATING_ACTIONS = ['regenerate', 'continue'];
    /** Message actions that change the message and end in a save. */
    const CHANGING_ACTIONS = ['hide', 'show', 'delete'];

    function postChatResult(requestId, ok, error, extra) {
        const payload = { requestId: requestId, ok: ok };
        if (error) payload.error = error;
        post('chatResult', Object.assign(payload, extra || {}));
    }

    // -- Opening a chat: a specific chat file, reloaded when stale.

    /** How long opening another chat waits before it asks whether waiting for the open one still makes sense ([switchWaitGoesOn]). */
    const SWITCH_WAIT_MS = 3000;
    /** How long [selectById] waits for SillyTavern's CHAT_CHANGED, once the character's chat is being loaded, before giving up. */
    const SELECT_WAIT_MS = 15000;
    /** How often [selectById] checks whether SillyTavern would switch characters yet. */
    const SWITCH_POLL_MS = 100;
    /** How long [openChat] waits at most for a chat load already running ([whenChatLoaded]). */
    const CHAT_LOAD_WAIT_MS = 15000;
    /** How long [whenChatLoaded] waits at most for the listeners once the chat is there. */
    const ANNOUNCE_WAIT_MS = 5000;
    /** The latest [selectById]; an older one still waiting to switch gives up. */
    let selectSerial = 0;
    /** The latest [openChat]; an older one still waiting for a chat load gives up. */
    let openSerial = 0;
    /**
     * True while a selectCharacterById() call runs; a second one meanwhile would start a second
     * switch. A call that never settles (a chat fetch that never answers) keeps later opens waiting
     * until it does; Chat then offers Retry, which reloads the page.
     */
    let switching = false;

    /** Saves of the open chat that a part has started ([asChatSave]), and changes of the user's that aren't saved yet ([saveChange]). */
    let partSaves = 0;

    /**
     * Runs a part's [save] of the open chat. Until it ends the page doesn't open, start or delete a chat:
     * SillyTavern waits 100 ms, without showing that it saves, before it takes whichever chat is open then, and
     * a chat that is only just being opened would be saved empty. False, and nothing is saved, when the page is
     * switching already.
     *
     * The user goes on meanwhile, and on a slow link that can be long. SillyTavern drops a save of its own that
     * has to wait more than a second for this one, without a word, so what was changed is saved here afterwards.
     */
    async function asChatSave(save) {
        if (isChatChanging()) return false;
        partSaves++;
        const integrity = integrityOf(context());
        const before = chatContent();
        try {
            return await save();
        } finally {
            if (chatContent() === before || integrityOf(context()) !== integrity) endPartSave();
            else {
                saveLaterChanges(integrity)
                    .catch(function (e) { postError('Later changes not saved: ' + (e && e.name)); })
                    .then(endPartSave);
            }
        }
    }

    function endPartSave() {
        partSaves--;
        drawAfterReply();
    }

    /** Another chat is being opened, or a branch was asked for that hasn't opened yet: [asChatSave] refuses. */
    function isChatChanging() {
        return switching || performance.now() - branchAskedAt < BRANCH_WAIT_MS;
    }

    /** Everything a save of the open chat would send, to tell whether it changed. */
    function chatContent() {
        const ctx = context();
        return JSON.stringify([chatOf(ctx), ctx[S.context.chatMetadata]]);
    }

    /** Saves the open chat, if it still is the one with [integrity], again until nothing changes meanwhile. */
    async function saveLaterChanges(integrity) {
        for (let round = 0; round < 3; round++) {
            if (!await whenChatFree(integrity)) return;
            const before = chatContent();
            noteChatWrite();
            // Given up on, it still counts as SillyTavern's own save, so no switch can come between.
            await Promise.race([context()[S.context.saveMetadata](), delay(REPLY_SAVE_WAIT_MS)]);
            if (chatContent() === before) return;
        }
    }

    /**
     * Called as the user changes a message of the open chat. SillyTavern saves that itself, but drops its save without a
     * word when another one takes longer than a second. So unless a save asked for after the change has worked, the chat
     * is saved here once it is free. Until then no other chat is opened and the file isn't read.
     */
    async function saveChange() {
        const integrity = integrityOf(context());
        const from = performance.now();
        let isSaved = false;
        partSaves++;
        const stop = observeRequest(function (entry) { return isSaveSince(entry, from) && !isFailed(entry); }, function () { isSaved = true; }, null);
        try {
            // SillyTavern's own save of a delete begins only a second later.
            while (!isSaved && performance.now() - from < CHAT_WRITE_QUIET_MS) await delay(SWITCH_POLL_MS);
            if (!isSaved && await whenChatFree(integrity) && !isSaved) await saveLaterChanges(integrity);
        } catch (e) {
            postError('A change was not saved: ' + (e && e.name));
        } finally {
            if (stop) stop();
            endPartSave();
        }
    }

    /** How long the save before another chat is opened may take. */
    const LEAVE_SAVE_LIMIT_MS = 55000;

    /**
     * Another chat is about to replace the open one. When its last save failed it is saved once more, as what is new in
     * it would be lost; false when that fails too.
     */
    async function savedBeforeLeaving() {
        if (unsavedChat === null || !unsavedChat.hasFailed || unsavedChat.key !== openChatKey()) return true;
        noteChatWrite();
        return window.__ttSaveChat(partKit, Date.now() + LEAVE_SAVE_LIMIT_MS);
    }

    /**
     * True once no reply is written and nothing is saved in the chat with [integrity]; false when it isn't open
     * anymore, or after REPLY_SAVE_WAIT_MS without a reply.
     */
    async function whenChatFree(integrity) {
        const script = await scriptModule();
        for (let waited = 0; waited < REPLY_SAVE_WAIT_MS;) {
            const ctx = context();
            if (integrityOf(ctx) !== integrity) return false;
            const isReplying = isSillyTavernBusy(ctx) || replySettling;
            if (!isReplying && !replySavePending() && !script[S.isChatSaving] && !script[S.isSendPress] && !chatIncomplete(ctx)) return true;
            if (!isReplying) waited += SWITCH_POLL_MS;
            await delay(SWITCH_POLL_MS);
        }
        return false;
    }

    /** How long a branch may take to open at most: SillyTavern saves its file first. */
    const BRANCH_WAIT_MS = 60000;
    /** performance.now() when the user asked for a branch that isn't open yet. */
    let branchAskedAt = -Infinity;

    /** The open chat has something that isn't saved yet: a reply that just ended, or what a part is saving. */
    function chatSavePending() {
        return replySavePending() || partSaves > 0;
    }

    /**
     * Whether a switch that hasn't started yet should keep waiting past SWITCH_WAIT_MS: it waits
     * only for a part's save (which has its own limit, and never holds it during a reply), a reply's save (bounded by REPLY_SAVE_WAIT_MS, including the moment between that
     * save's answer and SillyTavern clearing its saving flag) or for a reply that is starting or was
     * just asked for (for at most REPLY_START_WAIT_MS), or it may start right now and the next check starts it. Anything else blocking it (a running
     * reply, another save, a re-read) ends the wait.
     */
    function switchWaitGoesOn() {
        if (replySavePending() || replyStarting()) return true;
        // Text that SillyTavern never takes doesn't hold it for good.
        if (isRequestUnread()) return performance.now() - replyAskedAt < REPLY_START_WAIT_MS;
        if (!scriptExports || generating || switching || chatIncomplete(context()) || scriptExports[S.isSendPress]) return false;
        if (partSaves > 0 || !scriptExports[S.isChatSaving]) return true;
        return performance.now() - replyEndedAt < REPLY_SAVE_WAIT_MS;
    }

    /**
     * Resolves true once SillyTavern would switch characters (no chat save and no send in progress;
     * it silently ignores a switch otherwise), the reply that just ended is saved (a switch
     * before its save loses it), no re-read is on its way (its messages would land in the other
     * chat) and SillyTavern has read what it was asked to answer (it would answer in the other chat), false if select [serial] was superseded or [finished] (timed out) first.
     */
    function whenSwitchAllowed(serial, finished) {
        return scriptModule().then(function (script) {
            return new Promise(function (resolve) {
                (function check() {
                    if (serial !== selectSerial || finished()) resolve(false);
                    else if (!switching && !(chatRereading() && chatIncomplete(context())) && !script[S.isChatSaving] && !script[S.isSendPress] && !chatSavePending() && !replyStarting() && !isRequestUnread()) resolve(true);
                    else setTimeout(check, SWITCH_POLL_MS);
                })();
            });
        });
    }

    /**
     * [whenSwitchAllowed], and the open chat has nothing that a failed save left behind ([savedBeforeLeaving]): throws an
     * error marked `unsaved` when it can't be saved now either, unless it may be left all the same ([leaveUnsaved]).
     */
    async function whenMayLeave(serial, finished, leaveUnsaved) {
        if (!await whenSwitchAllowed(serial, finished)) return false;
        if (leaveUnsaved) return true;
        const isSaved = await savedBeforeLeaving();
        if (serial !== selectSerial || finished()) return false;
        if (!isSaved) throw Object.assign(new Error('The open chat is not saved'), { unsaved: true });
        return whenSwitchAllowed(serial, finished);
    }

    /**
     * Selects character [id] through SillyTavern once it would switch (after a running reply and
     * its save) and resolves once its chat is the open one (CHAT_CHANGED). Rejects if that doesn't
     * happen within SWITCH_WAIT_MS, and SELECT_WAIT_MS for the load, or a newer select replaces this one (an error marked
     * `superseded`: the caller has moved on, so it isn't reported), and removes its listener
     * either way, so listeners can't pile up.
     */
    function selectById(ctx, id, leaveUnsaved) {
        const serial = ++selectSerial;
        return new Promise(function (resolve, reject) {
            const index = characterIndex(ctx, id);
            if (index < 0) {
                reject(new Error('Unknown character'));
                return;
            }
            const events = ctx[S.context.eventSource];
            const changed = eventName(ctx, S.events.chatChanged);
            let timer = null;
            let done = false;
            function finish(error) {
                done = true;
                clearTimeout(timer);
                events.removeListener(changed, onChatChanged);
                if (error) reject(error); else resolve();
            }
            function onChatChanged() {
                if (currentCharacterId(context()) === id) finish(null);
            }
            let started = false;
            function onTimeout() {
                // Waiting for the save of a reply that just ended: the switch gets its own time after it.
                if (!started && switchWaitGoesOn()) timer = setTimeout(onTimeout, SWITCH_WAIT_MS);
                else finish(new Error('No chat change within ' + (started ? SELECT_WAIT_MS : SWITCH_WAIT_MS) + ' ms'));
            }
            events.on(changed, onChatChanged);
            timer = setTimeout(onTimeout, SWITCH_WAIT_MS);
            whenMayLeave(serial, function () { return done; }, leaveUnsaved)
                .then(function (allowed) {
                    // Timed out meanwhile: already rejected, and never switches late.
                    if (done) return null;
                    if (!allowed) throw Object.assign(new Error('Replaced by a newer select'), { superseded: true });
                    // An earlier switch to the same character landed meanwhile: selecting again sends no CHAT_CHANGED.
                    if (currentCharacterId(context()) === id) {
                        finish(null);
                        return null;
                    }
                    // The switch gets the whole limit for its CHAT_CHANGED (a chat load on a slow link).
                    started = true;
                    clearTimeout(timer);
                    timer = setTimeout(onTimeout, SELECT_WAIT_MS);
                    switching = true;
                    return Promise.resolve(ctx[S.context.selectCharacterById](index, S.selectOptions))
                        .finally(function () { switching = false; });
                })
                .catch(function (e) {
                    finish(e || new Error('selectCharacterById failed'));
                });
        });
    }

    async function chatFileExists(ctx, id, chatFile) {
        const files = await chatFiles(ctx, id);
        return files !== null && files.indexOf(chatFile) >= 0;
    }

    /** The names of character [id]'s chat files on the server; null when it doesn't say. */
    async function chatFiles(ctx, id) {
        const F = S.characterChats;
        const body = {};
        body[F.avatar] = id;
        body[F.simple] = true;
        const response = await postJson(ctx, S.characterChatsApi, body);
        if (!response.ok) return null;
        const files = await response.json();
        return Array.isArray(files) ? files.map(function (f) { return f && f[F.chatFile]; }) : null;
    }

    /**
     * Opens [chatFile], another chat of the open character, once SillyTavern can replace the open
     * chat without losing anything: no reply running and the last one saved ([whenSwitchAllowed];
     * opening it earlier clears the chat under the reply). Rejects if that takes longer than
     * SWITCH_WAIT_MS (re-armed while [switchWaitGoesOn]: a reply's save pending, or the switch
     * about to start) or select [serial] is replaced (`superseded`), and never opens late: Chat
     * covers the page meanwhile and opens again when the reply ends. [isWanted], optional: false
     * ends the wait the same way.
     */
    function openOtherChat(ctx, chatFile, serial, isWanted, leaveUnsaved) {
        return new Promise(function (resolve, reject) {
            let done = false;
            let timer = null;
            function onTimeout() {
                if (switchWaitGoesOn()) {
                    timer = setTimeout(onTimeout, SWITCH_WAIT_MS);
                    return;
                }
                done = true;
                reject(new Error('Chat not opened within ' + SWITCH_WAIT_MS + ' ms'));
            }
            timer = setTimeout(onTimeout, SWITCH_WAIT_MS);
            whenMayLeave(serial, function () { return done || (!!isWanted && !isWanted()); }, leaveUnsaved)
                .then(function (allowed) {
                    if (done) return null;
                    done = true;
                    clearTimeout(timer);
                    if (!allowed) throw Object.assign(new Error('Replaced by a newer select'), { superseded: true });
                    switching = true;
                    return Promise.resolve(ctx[S.context.openCharacterChat](chatFile))
                        .finally(function () { switching = false; });
                })
                .then(resolve, reject);
        });
    }

    function waitUntilNotGenerating() {
        return new Promise(function (resolve) { whenNotGenerating(resolve); });
    }

    /**
     * Whether SillyTavern's message editor is open. A re-read clears the drawn chat and the
     * editor with it, losing the typed text.
     */
    function isEditingMessage() {
        return document.querySelector(C.editTextarea) !== null;
    }

    // -- The message editor: the app has Cancel and Save for it above the keyboard, in place of SillyTavern's own two.

    /** How long a second tap on Save or Cancel counts as the first one: the editor closes only after SillyTavern's listeners. */
    const FINISH_EDIT_MS = 1000;
    /** Body class while a message is edited and for [EDIT_CLOSED_MS] after: hides Regenerate and Continue, so a tap meant for the editor can't ask for a reply. */
    const EDIT_GUARD_CLASS = 'tt-edit-guard';
    const EDIT_CLOSED_MS = 1000;
    let editGuardTimer = null;
    let editorShown = false;
    /** The editor belongs to a change the app makes by itself (Fix the text), so it isn't told of. */
    let editorIsOurs = false;
    let finishedEditor = null;
    let finishedAt = -Infinity;

    function guardLatestActions(isEditing) {
        const classes = document.body.classList;
        if (isEditing) {
            clearTimeout(editGuardTimer);
            editGuardTimer = null;
            classes.add(EDIT_GUARD_CLASS);
        } else if (classes.contains(EDIT_GUARD_CLASS) && editGuardTimer === null) {
            editGuardTimer = setTimeout(function () {
                editGuardTimer = null;
                classes.remove(EDIT_GUARD_CLASS);
            }, EDIT_CLOSED_MS);
        }
    }

    function onEditorMayHaveChanged() {
        guardLatestActions(isEditingMessage());
        const isShown = isEditingMessage() && !editorIsOurs;
        if (isShown === editorShown) return;
        editorShown = isShown;
        post('editState', { editing: isShown });
    }

    /** Runs [change], which opens and closes the editor by itself, without the app's bar. */
    async function withOwnEditor(change) {
        editorIsOurs = true;
        try {
            return await change();
        } finally {
            editorIsOurs = false;
        }
    }

    /** Taps SillyTavern's check mark ([save]) or cross in the open editor. Null, or why it didn't. */
    function finishEdit(save) {
        const editor = document.querySelector(C.editTextarea);
        if (!editor) return save ? 'stale' : null;
        if (editor === finishedEditor && performance.now() - finishedAt < FINISH_EDIT_MS) return null;
        if (save && refusesChatWrite(context())) return incompleteError();
        const message = editor.closest(C.message);
        const button = message && message.querySelector(save ? C.buttons.editDone : C.buttons.editCancel);
        if (!button) return 'failed';
        finishedEditor = editor;
        finishedAt = performance.now();
        if (save) {
            noteChatWrite();
            saveChange();
        }
        jq()(button).trigger('click');
        return null;
    }

    /**
     * Whether SillyTavern is still loading the open character's chat: a character is selected
     * and `chat_metadata` has no `integrity` yet (st-selectors.js `chatMetadataIntegrity`).
     */
    function chatLoading(ctx) {
        const metadata = ctx[S.context.chatMetadata] || {};
        return currentCharacterId(ctx) !== null && !metadata[S.chatMetadataIntegrity];
    }

    /** SillyTavern is telling every listener, one after the other, which chat is open now. */
    let announcing = false;
    /** The `integrity` of the chat announced last. */
    let announcedIntegrity = null;
    let announceWatched = false;

    function integrityOf(ctx) {
        return (ctx[S.context.chatMetadata] || {})[S.chatMetadataIntegrity] || null;
    }

    function onAnnounceStart() {
        announcing = true;
        // From the next announcement on, behind the listeners added since, too.
        listenBehindAll(context());
    }

    function onAnnounceEnd() {
        announcing = false;
        announcedIntegrity = integrityOf(context());
    }

    /** Listens in front of and behind every listener there is; again once the extensions have added theirs. */
    function watchAnnouncements(ctx) {
        const events = ctx[S.context.eventSource];
        if (typeof events[S.context.listenFirst] !== 'function' || typeof events[S.context.listenLast] !== 'function') return;
        events[S.context.listenFirst](eventName(ctx, S.events.chatChanged), onAnnounceStart);
        announceWatched = true;
        listenBehindAll(ctx);
        announcedIntegrity = integrityOf(ctx);
    }

    /** Behind the listeners added since, too: an extension may add its own long after the page has loaded. */
    function listenBehindAll(ctx) {
        if (announceWatched) ctx[S.context.eventSource][S.context.listenLast](eventName(ctx, S.events.chatChanged), onAnnounceEnd);
    }

    /**
     * The open chat has arrived, but not every listener knows yet. Another chat opened now is seen by
     * an extension that is still busy with this one, before its data is there: Memory Books adds its
     * own to it then, and SillyTavern saves that chat empty a second later.
     */
    function chatAnnouncing(ctx) {
        return announceWatched && currentCharacterId(ctx) !== null &&
            (announcing || integrityOf(ctx) !== announcedIntegrity);
    }

    /** The [reread] of the open chat that is running, and the chat's data when it began. */
    let reloading = null;
    let reloadingFrom = null;

    /**
     * The open chat is being read again, by this bridge or by SillyTavern and its extensions: a moment
     * after its start it is empty until the server answers, although [chatLoading] says no. Still true
     * while the listeners hear of it, when the messages are back already.
     */
    function chatRereading() {
        const mutex = scriptExports ? scriptExports[S.reloadChatMutex] : null;
        return reloading !== null || (!!mutex && mutex[S.mutexBusy] === true);
    }

    /**
     * The one check before anything that can end in a save of the open chat: true while its messages
     * aren't there, being read for the first time or again. A save then replaces the whole file.
     * False for a loaded chat that simply has no messages. SillyTavern sets the chat's data anew
     * together with its messages, so the old data still there means that a re-read of ours is about
     * to empty the chat, or has. One that isn't ours is over once the listeners hear of it. True as well
     * while the chat is being compared with its file: a save then could replace what another page wrote.
     */
    function chatIncomplete(ctx) {
        if (chatLoadFailed() || comparing !== null) return true;
        if (reloading !== null) {
            if (ctx[S.context.chatMetadata] === reloadingFrom) return true;
        } else if (chatRereading() && !announcing) {
            return true;
        }
        return chatOf(ctx).length === 0 && (chatLoading(ctx) || chatRereading());
    }

    /** SillyTavern has given up on the chat's messages (1.20): they don't come without a page reload. */
    function chatLoadFailed() {
        return !!(scriptExports && scriptExports[S.chatLoadFailed]);
    }

    /** The error for what the user asked for in a chat that is [chatIncomplete]. */
    function incompleteError() {
        return chatLoadFailed() ? 'notLoaded' : 'loading';
    }

    /** [chatIncomplete], for an action the user asked for: if that lasts, the app offers Refresh ([checkStuck]). */
    function refusesChatWrite(ctx) {
        if (!ctx || !chatIncomplete(ctx)) return false;
        checkStuck();
        return true;
    }

    /**
     * Why nothing that saves or closes the open chat may start now, or null: `loading` while its messages
     * are being read, `busy` while a reply is written or was just asked for, or something in it isn't saved yet.
     */
    function chatWriteRefusal() {
        if (refusesChatWrite(context())) return 'loading';
        return generating || chatSavePending() || isRequestUnread() ? 'busy' : null;
    }

    /**
     * How long after [noteChatWrite] a re-read waits: SillyTavern waits 100 ms before it takes the
     * messages for a save, and a delayed one (its debounce) comes 1 s later and would be dropped.
     */
    const CHAT_WRITE_QUIET_MS = 1200;
    /** How long a re-read waits at most for a request to show Stop: SillyTavern checks the server first. */
    const REPLY_START_WAIT_MS = 30000;
    /** Changes under way that end in a save of the open chat, after waits of their own ([asChatWrite]). */
    let chatWrites = 0;
    let chatWriteAt = -Infinity;
    /** performance.now() when the bridge last asked SillyTavern for a reply that hasn't shown Stop yet. */
    let replyAskedAt = -Infinity;

    /** Something that can end in a save of the open chat starts now, so no re-read may empty it first. */
    function noteChatWrite() {
        chatWriteAt = performance.now();
    }

    /** [noteChatWrite] for a send or another reply, whose save comes after SillyTavern's check of the server. */
    function noteReplyAsked() {
        noteChatWrite();
        const askedAt = replyAskedAt = performance.now();
        if (pingWatch) pingWatch();
        pingWatch = observeRequest(function (entry) {
            if (!isPing(entry)) return false;
            if (!isFailed(entry)) serverCheckedAt = performance.now();
            return isFailed(entry);
        }, function () {
            pingWatch = null;
            giveMessageBack();
            if (replyAskedAt === askedAt) replyAskedAt = -Infinity;
            checkStuck();
        }, SAVE_ANSWER_MAX_MS);
        followChatSaves();
    }

    /** Disarms the watch for the check of the server that the last request starts with, or null. */
    let pingWatch = null;

    /** SillyTavern's check of its server before a reply; its timer's own check has a query. When it fails, no reply is asked for. */
    function isPing(entry) {
        return pathOf(entry.name) === S.api.ping && entry.name.indexOf('?') < 0;
    }

    /** performance.now() when SillyTavern's check of its server for a reply last worked. */
    let serverCheckedAt = -Infinity;
    /** How long after that check SillyTavern may take at most to read the chat for the reply. */
    const REQUEST_READ_MS = 1000;

    /** What [sendMessage] put in SillyTavern's own field (`value`) and its chat, until SillyTavern takes it from there. */
    let unreadMessage = null;

    function isMessageUnread() {
        if (unreadMessage === null) return false;
        const input = document.querySelector(S.dom.sendTextarea);
        if (!input || input.value !== unreadMessage.value) {
            unreadMessage = null;
            post('sendState', { state: 'taken' });
        }
        return unreadMessage !== null;
    }

    /** SillyTavern stopped before it read the message: the app gets it back, and SillyTavern's field doesn't keep it. */
    function giveMessageBack() {
        if (!isMessageUnread()) return;
        unreadMessage = null;
        setInputText(document.querySelector(S.dom.sendTextarea), '');
        post('sendState', { state: 'failed' });
    }

    /**
     * A reply was asked for, and SillyTavern hasn't read yet what to answer: it does so only after its check of the
     * server, in whichever chat is open then.
     */
    function isRequestUnread() {
        if (isMessageUnread()) return true;
        const now = performance.now();
        if (now - replyAskedAt >= REPLY_START_WAIT_MS) return false;
        return serverCheckedAt < replyAskedAt || now - serverCheckedAt < REQUEST_READ_MS;
    }

    /** A save of the open chat is running or about to, or the page is switching chats. */
    function chatWriteRunning() {
        const now = performance.now();
        return chatWrites > 0 || partSaves > 0 || now - chatWriteAt < CHAT_WRITE_QUIET_MS || now - replyAskedAt < REPLY_START_WAIT_MS || isMessageUnread() ||
            switching || isSillyTavernBusy(context()) ||
            !!(scriptExports && (scriptExports[S.isChatSaving] || scriptExports[S.isSendPress]));
    }

    /**
     * How long a re-read waits at most for a part that saves the open chat at its end: longer than a
     * memory takes a slow model.
     */
    const PART_WRITE_WAIT_MS = 600000;
    /** How often a part at work is asked whether it is done. */
    const PART_POLL_MS = 500;

    /** A part is making something that ends in a save of the open chat (Memory Books a memory). */
    async function partWritesChat() {
        for (const part of parts) {
            if (typeof part.writesChat === 'function' && await part.writesChat()) return true;
        }
        return false;
    }

    /**
     * Resolves once a re-read of the open chat can't come between a change and its save: no reply
     * running or unsaved, no part at work on one ([partWritesChat], for at most PART_WRITE_WAIT_MS),
     * nothing being saved ([chatWriteRunning], for at most REPLY_SAVE_WAIT_MS). The parts are asked
     * after the reply: Memory Books starts an automatic memory when one ends.
     */
    async function whenNothingIsWritten() {
        let waited = 0;
        let waitedForPart = 0;
        for (;;) {
            await waitUntilNotGenerating();
            if (waitedForPart < PART_WRITE_WAIT_MS && await partWritesChat()) {
                // Its last save may come a second after its end.
                noteChatWrite();
                await delay(PART_POLL_MS);
                waitedForPart += PART_POLL_MS;
                continue;
            }
            if (!chatWriteRunning()) return;
            if (waited >= REPLY_SAVE_WAIT_MS) {
                postError('Chat still being saved after ' + REPLY_SAVE_WAIT_MS + ' ms; reading it again');
                return;
            }
            await delay(SWITCH_POLL_MS);
            waited += SWITCH_POLL_MS;
        }
    }

    /**
     * Resolves once no chat is loading (e.g. the session lease reopening the chat after a
     * takeover) or being read again, or after CHAT_LOAD_WAIT_MS (reported once; a chat whose load
     * failed has no `integrity` either); then once it is announced ([chatAnnouncing]), or after
     * ANNOUNCE_WAIT_MS: a listener may show a pop-up of its own and wait for its answer.
     */
    function whenChatLoaded() {
        const started = performance.now();
        let arrivedAt = null;
        return new Promise(function (resolve) {
            (function check() {
                const ctx = context();
                if (!ctx) return resolve();
                const isThere = !chatLoading(ctx) && !chatIncomplete(ctx);
                if (!isThere) {
                    arrivedAt = null;
                    listenBehindAll(ctx);
                } else if (arrivedAt === null) {
                    arrivedAt = performance.now();
                }
                if (isThere && (!(chatAnnouncing(ctx) || chatRereading()) || performance.now() - arrivedAt >= ANNOUNCE_WAIT_MS)) return resolve();
                if (!isThere && performance.now() - started >= CHAT_LOAD_WAIT_MS) {
                    postError('Chat still loading after ' + CHAT_LOAD_WAIT_MS + ' ms; going ahead');
                    return resolve();
                }
                setTimeout(check, SWITCH_POLL_MS);
                return undefined;
            })();
        });
    }

    /**
     * Opens [id]'s chat ([chatFile] if it exists), re-reading it if [reload] and nothing loaded it.
     * Starts once a chat load or re-read already running has ended, so it never overlaps one; fails
     * when a re-read doesn't end, since its messages would land in the chat opened over it. SillyTavern's list of
     * characters is empty while it is read, so that comes first too. An open chat that can't be saved stays, unless [leaveUnsaved].
     */
    async function openChat(id, chatFile, reload, leaveUnsaved) {
        const mine = ++openSerial;
        await whenChatLoaded();
        // A newer open arrived during the wait: only it goes on, so no extra chat load.
        if (mine !== openSerial) throw Object.assign(new Error('Replaced by a newer open'), { superseded: true });
        await learnCharacter(id);
        if (mine !== openSerial) throw Object.assign(new Error('Replaced by a newer open'), { superseded: true });
        if (chatRereading() && chatIncomplete(context())) throw new Error('The open chat is still being read again');
        let loaded = false;
        if (currentCharacterId(context()) !== id) {
            await selectById(context(), id, leaveUnsaved);
            loaded = true;
        } else {
            selectSerial++; // an older switch still waiting must not move the page away now
        }
        const serial = selectSerial;
        const ctx = context();
        if (chatFile && currentChatFile(ctx) !== chatFile && await chatFileExists(ctx, id, chatFile)) {
            await openOtherChat(ctx, chatFile, serial, null, leaveUnsaved);
            loaded = true;
        }
        if (reload && !loaded) {
            const file = currentChatFile(context());
            await whenRereadLosesNothing(function () { return mine === openSerial; });
            if (mine !== openSerial) throw Object.assign(new Error('Replaced by a newer open'), { superseded: true });
            if (currentCharacterId(context()) !== id || currentChatFile(context()) !== file) {
                throw new Error('Another chat was opened meanwhile');
            }
            if (!isChatNewerThanFile()) await reread(context());
        }
    }

    /**
     * [whenNothingIsWritten], and a message editor opened during that wait has closed: the re-read
     * would drop the typed text. One that was open before doesn't hold it. Ends early once [isWanted]
     * says no.
     */
    async function whenRereadLosesNothing(isWanted) {
        const wasEditing = isEditingMessage();
        await whenNothingIsWritten();
        while (!wasEditing && isWanted() && isEditingMessage()) {
            await new Promise(whenEditorCloses);
            noteChatWrite();
            await whenNothingIsWritten();
        }
    }

    /** The [openSavedChat] that is running. */
    let openingSaved = null;

    /**
     * Re-reads the open chat from the server; [wanted] false right before it: not. SillyTavern lets a
     * re-read and an open run beside each other, and the one that answers last fills the chat, so it waits
     * for a running [openSavedChat], which in turn waits for this. A chat that is still loading is new
     * from the server when it arrives; one that doesn't arrive in time is read again. Nothing is read while
     * [isChatNewerThanFile]. With [onlyIfChanged] a chat that is the same as its file on the server is left
     * alone. A chat that is read again goes back to the message that was being read. One asked for while a
     * comparison runs waits for it and then goes on: the file may have changed since that one read it.
     */
    async function reloadOpenChat(wanted, onlyIfChanged) {
        await whenRereadLosesNothing(wanted);
        while (openingSaved) {
            await openingSaved.catch(function () {});
            await whenRereadLosesNothing(wanted);
        }
        while (comparing) {
            await comparing;
            await whenRereadLosesNothing(wanted);
        }
        const ctx = context();
        if (!ctx) return;
        if (!chatRereading() && chatIncomplete(ctx)) {
            await whenChatLoaded();
            if (!chatIncomplete(context())) return;
        }
        if (!wanted() || isChatNewerThanFile()) return;
        const key = openChatKey();
        // A re-read that runs already brings the file as it is.
        if (onlyIfChanged && !chatRereading()) {
            if (await isOpenChatAsSaved() || openChatKey() !== key) return;
            // Time has passed: something may be written now.
            return reloadOpenChat(wanted, false);
        }
        const places = parts.map(function (part) { return part.chatPlace; }).find(Boolean);
        const place = places ? places.current() : null;
        await reread(context());
        if (place && openChatKey() === key && !chatIncomplete(context())) await places.goTo(place);
    }

    /** The running comparison of the open chat with its file on the server, or null. */
    let comparing = null;

    /** The open chat's file holds exactly what the page has. False too when that can't be told. Not while one runs. */
    async function isOpenChatAsSaved() {
        const places = parts.map(function (part) { return part.chatPlace; }).find(Boolean);
        if (!places) return false;
        comparing = places.isAsSaved().finally(function () {
            comparing = null;
            checkStuck();
        });
        return comparing;
    }

    /** SillyTavern's re-read of the open chat. A second one joins the running one: SillyTavern ignores it and answers at once. */
    function reread(ctx) {
        if (!reloading) {
            reloadingFrom = ctx[S.context.chatMetadata];
            const mine = Promise.resolve(ctx[S.context.reloadCurrentChat]()).finally(function () {
                if (reloading === mine) reloading = reloadingFrom = null;
                checkStuck();
            });
            reloading = mine;
            checkStuck();
        }
        return reloading;
    }

    /** How many messages the open chat has, once it has them again: a re-read empties it until the server answers. */
    async function messageCount() {
        while (chatRereading() && chatOf(context()).length === 0) await delay(SWITCH_POLL_MS);
        return chatOf(context()).length;
    }

    /**
     * Opens [chatFile], a file of the open character that was just saved, unless [isWanted] says no first
     * or a newer open replaces it. True once it is the open chat and loaded; false too when [isLate] before.
     */
    function openSavedChat(chatFile, isWanted, isLate) {
        const mine = openWhenFree(chatFile, isWanted, isLate).finally(function () {
            if (openingSaved === mine) openingSaved = null;
        });
        openingSaved = mine;
        return mine;
    }

    async function openWhenFree(chatFile, isWanted, isLate) {
        const mine = ++openSerial;
        await whenChatLoaded();
        while (chatRereading() && isWanted()) await delay(SWITCH_POLL_MS);
        if (mine !== openSerial || !isWanted()) return false;
        const id = currentCharacterId(context());
        let isOver = false;
        openOtherChat(context(), chatFile, ++selectSerial, isWanted)
            .catch(function () {}) // Whether it is open is asked below.
            .then(function () { isOver = true; });
        // Not SillyTavern's own end: it waits for every extension, and one may show a pop-up of its own first.
        const isLoaded = function () {
            const ctx = context();
            return isOpenChat(ctx, id, chatFile) && !chatLoading(ctx) && chatOf(ctx).length > 0;
        };
        while (!isLoaded()) {
            if (isOver || isLate()) return false;
            await delay(SWITCH_POLL_MS);
        }
        await Promise.race([whenChatSettledAsync(), delay(SETTLE_MAX_MS)]);
        return true;
    }

    function delay(ms) {
        return new Promise(function (resolve) { setTimeout(resolve, ms); });
    }

    // ---- Untouched greeting ----------------------------------------------------------

    const G = S.greeting;
    let greetingModules = null;

    /** SillyTavern's regex engine and RossAscends-mods modules, by absolute URL. */
    function loadGreetingModules() {
        if (!greetingModules) {
            greetingModules = Promise.all([
                import(new URL(G.regexModulePath, location.href).href),
                import(new URL(G.timeModulePath, location.href).href),
            ]).catch(function (e) {
                greetingModules = null;
                throw e;
            });
        }
        return greetingModules;
    }

    /**
     * [character]'s greeting message, built the way SillyTavern's getFirstMessage() builds it.
     * That function isn't exported, so this is a copy of its logic: mirrors getFirstMessage in
     * 1.19.1; re-check on a SillyTavern update.
     */
    function buildGreeting(ctx, character, regex, time) {
        const M = S.message;
        const placement = regex[G.regexPlacement][G.aiOutput];
        const applyRegex = function (text) { return regex[G.getRegexedString](text, placement); };
        const alternates = (character[S.character.data] || {})[S.character.alternateGreetings];
        const message = {};
        message[M.name] = ctx[S.context.name2];
        message[M.isUser] = false;
        message[M.isSystem] = false;
        message[M.sendDate] = time[G.getMessageTimeStamp]();
        message[M.text] = applyRegex(character[S.character.firstMessage] || '');
        message[M.extra] = {};
        if (Array.isArray(alternates) && alternates.length > 0) {
            const swipes = [message[M.text]].concat(alternates.map(applyRegex));
            if (!message[M.text]) {
                swipes.shift();
                message[M.text] = swipes[0];
            }
            message[M.swipeId] = 0;
            message[M.swipes] = swipes;
            message[M.swipeInfo] = swipes.map(function () {
                const info = {};
                info[M.sendDate] = message[M.sendDate];
                info[M.genStarted] = undefined;
                info[M.genFinished] = undefined;
                info[M.extra] = {};
                return info;
            });
        }
        return message;
    }

    /**
     * SillyTavern's own rule for a chat nobody has written in (no group, not tainted, just the
     * greeting), minus a chat that is empty, still loading or being read again: a greeting saved
     * then would replace the whole file.
     */
    function isUntouchedChat(ctx, chat) {
        const M = S.message;
        const metadata = ctx[S.context.chatMetadata] || {};
        if (ctx[S.context.groupId] || metadata[S.chatMetadataTainted] || chatLoading(ctx) || chatIncomplete(ctx)) return false;
        return chat.length === 1 && !chat[0][M.isUser] && !chat[0][M.isSystem];
    }

    /** A greeting's texts: its swipes, or just its text when it has none. */
    function greetingTexts(message) {
        const swipes = message[S.message.swipes];
        return Array.isArray(swipes) && swipes.length > 0 ? swipes : [message[S.message.text]];
    }

    function sameGreeting(a, b) {
        const x = greetingTexts(a);
        const y = greetingTexts(b);
        return x.length === y.length && x.every(function (text, i) { return text === y[i]; });
    }

    /**
     * The greeting the open chat of character [id] should get, or null when it should be left
     * alone: another character or a group is open, a reply generates, the chat isn't untouched,
     * the card has no greeting, or the chat already has these texts (a greeting the user swiped
     * to stays where it is).
     */
    function outdatedGreeting(id, modules) {
        const ctx = context();
        if (generating || !ctx || currentCharacterId(ctx) !== id) return null;
        const chat = ctx[S.context.chat];
        if (!Array.isArray(chat) || !isUntouchedChat(ctx, chat)) return null;
        const character = characterList(ctx)[ctx[S.context.characterId]];
        if (!character || character[S.character.shallow]) return null;
        const greeting = buildGreeting(ctx, character, modules[0], modules[1]);
        if (!greeting[S.message.text]) return null;
        if (sameGreeting(chat[0], greeting)) return null;
        return greeting;
    }

    function whenChatSettledAsync() {
        return new Promise(function (resolve) { whenChatSettled(resolve); });
    }

    /**
     * Gives the open chat of character [id] the card's current greeting when the chat is
     * untouched and its greeting is out of date, with the same steps, in the same order, as
     * SillyTavern's desktop character editor after a save: same chat file, saved through
     * SillyTavern's normal chat save. Text from the card only; nothing is generated. With
     * [settleFirst] it lets a just-opened chat finish drawing before redrawing it. Resolves once
     * the greeting is drawn; the save goes on without holding it up. Never rejects; a failure is
     * reported as an error.
     */
    async function refreshUntouchedGreeting(id, settleFirst) {
        try {
            const modules = await loadGreetingModules();
            if (!outdatedGreeting(id, modules)) return;
            if (settleFirst) await whenChatSettledAsync();
            const greeting = outdatedGreeting(id, modules);
            if (!greeting) return;
            const ctx = context();
            const chat = ctx[S.context.chat];
            const events = ctx[S.context.eventSource];
            chat.splice(0, chat.length, greeting);
            const messageId = chat.length - 1;
            await events.emit(eventName(ctx, S.events.messageReceived), messageId, G.eventType);
            await ctx[S.context.clearChat]();
            await ctx[S.context.printMessages]();
            await events.emit(eventName(ctx, S.events.characterMessageRendered), messageId, G.eventType);
            // A chat load (e.g. the session lease reopening the chat) may have started during the
            // awaits above: then the chat isn't this greeting any more, and saving would replace the file.
            const now = context();
            const nowChat = now ? now[S.context.chat] : null;
            if (!now || chatLoading(now) || chatIncomplete(now) || !nowChat || nowChat.length !== 1 || nowChat[0] !== greeting) return;
            noteChatWrite();
            Promise.resolve(now[S.context.saveChat]()).catch(function (e) {
                postError('Greeting save failed: ' + e);
            });
        } catch (e) {
            postError('Greeting refresh failed: ' + e);
        }
    }

    function postChatOpened(requestId, id) {
        whenChatSettled(function () {
            post('chatOpened', { requestId: requestId, characterId: id, chatFile: currentChatFile(context()) });
        });
    }

    function onImpersonateReady(text) {
        post('impersonateReady', Object.assign({ text: String(text || '') }, impersonateChat));
        // The text now lives in the app's field; don't leave it behind as SillyTavern's draft.
        const input = document.querySelector(S.dom.sendTextarea);
        if (input) setInputText(input, '');
    }

    function setUpChatScreen(ctx) {
        const events = ctx[S.context.eventSource];
        events.on(eventName(ctx, S.events.generationStarted), onGenerationStarted);
        events.on(eventName(ctx, S.events.impersonateReady), onImpersonateReady);
        S.events.messagesChanged.forEach(function (key) {
            const name = eventName(ctx, key);
            if (name) events.on(name, refreshChatDecorations);
        });
        const stop = document.querySelector(C.stopButton);
        if (stop) new MutationObserver(onStopButtonChanged).observe(stop, { attributes: true, attributeFilter: ['style'] });
        new MutationObserver(onBodyFlagsChanged)
            .observe(document.body, { attributes: true, attributeFilter: [C.generatingAttr, C.swipingAttr] });
        const chatElement = document.querySelector(S.dom.chat);
        if (chatElement) {
            new MutationObserver(refreshChatDecorations).observe(chatElement, { childList: true });
            new MutationObserver(onEditorMayHaveChanged).observe(chatElement, { childList: true, subtree: true });
            onEditorMayHaveChanged();
            chatElement.addEventListener('scroll', scheduleScrollButton, { passive: true });
            chatElement.addEventListener('pointerdown', onChatPointerDown, true);
            chatElement.addEventListener('pointermove', onChatPointerMove, { passive: true });
            chatElement.addEventListener('pointerup', endPress);
            chatElement.addEventListener('pointercancel', endPress);
            chatElement.addEventListener('contextmenu', onChatContextMenu);
            // Any tap can be a change of SillyTavern's own: the check mark of its editor, a swipe.
            chatElement.addEventListener('click', noteChatWrite, true);
            chatElement.addEventListener('click', onChatClick);
        }
        const background = document.querySelector(S.dom.background);
        if (background) new MutationObserver(updateBackgroundFlag).observe(background, { attributes: true, attributeFilter: ['style'] });
        updateBackgroundFlag();
        window.addEventListener('resize', updateBackgroundGeometry, { passive: true });
        updateBackgroundGeometry();
        rememberOpenChat(ctx);
        generating = isStopShown();
        checkStuck();
        // Loaded now, so the end of the first reply can already read its save state.
        scriptModule().catch(function (e) { postError('script.js not loaded: ' + e); });
        refreshChatDecorations();
    }

    // ---- Desktop extension ------------------------------------------------------------

    /** `extensionResult`: [status] is the HTTP status (0 when nothing came back); [upToDate] only for an update. */
    function postExtensionResult(requestId, ok, status, upToDate) {
        post('extensionResult', { requestId: requestId, ok: ok, status: status, upToDate: upToDate });
    }

    /**
     * POSTs [body] to [path] with SillyTavern's request headers (CSRF, auth) and answers
     * [requestId]. Only the status (and `isUpToDate` with [readUpToDate]) goes back: the answer's
     * server paths never leave the page.
     */
    function extensionRequest(requestId, path, body, readUpToDate) {
        const ctx = context();
        if (!ctx) {
            postExtensionResult(requestId, false, 0, null);
            return;
        }
        postJson(ctx, path, body || {})
            .then(async function (response) {
                if (!response.ok) {
                    postExtensionResult(requestId, false, response.status, null);
                    return;
                }
                const data = readUpToDate ? await response.json() : null;
                postExtensionResult(requestId, true, response.status, data ? data[S.api.extensionUpToDate] === true : null);
            })
            .catch(function (e) {
                postError('Extension request failed: ' + e);
                postExtensionResult(requestId, false, 0, null);
            });
    }

    /**
     * False when the caller named the character it acts for ([expectedId], an avatar file) and the
     * page shows another character or none. The app names it for every chat write, so a write can
     * never land in another character's chat; callers that don't name one aren't checked.
     */
    function showsCharacter(expectedId) {
        if (expectedId == null) return true;
        const ctx = context();
        return !!ctx && currentCharacterId(ctx) === expectedId;
    }

    /** How often the app has stopped what is written ([interruptReply]); the user's own Stop doesn't count. */
    let appStops = 0;
    /** Full SillyTavern is on view: clean mode is off. */
    let isFullSillyTavern = false;

    const chatActions = {
        /** The page's view of the app (foreground, open chat). Nothing reads it yet; kept for the desktop Bridge. */
        appState: appState,

        setAppState: function (foreground) {
            const returning = foreground === true && !appState.foreground;
            appState.foreground = foreground === true;
            // Personas may have changed on the desktop while the app was away.
            if (returning) syncAndSendPersonas(false);
            if (!appState.foreground) parts.forEach(function (part) { if (part.onAppHidden) part.onAppHidden(); });
        },

        /**
         * Re-reads the open chat from the server, after a running generation or save ends. With
         * [keepEdit] (the app knows no other page can have written the chat), skipped while a
         * message is being edited, so the edit and its typed text stay. With [onlyIfChanged] (the
         * app came back) only when the chat on the server isn't the one in the page.
         */
        reloadChat: function (keepEdit, onlyIfChanged) {
            reloadOpenChat(function () { return keepEdit !== true || !isEditingMessage(); }, onlyIfChanged === true).catch(function (e) {
                postError('reloadChat failed: ' + e);
            });
        },

        /**
         * Regenerate on the "couldn't start the reply" snackbar: SillyTavern's own regenerate,
         * only while the chat's last message is the user's (else `stale`). With a user message last,
         * SillyTavern's regenerate neither deletes it nor adds it again; with a character's message
         * last it would delete that message, hence the check. Answers `chatResult` tagged [requestId];
         * `stale` too when the page doesn't show character [expectedId]; `busy` while SillyTavern
         * would ignore it or a save runs ([refusesReply]), `loading` while the chat is being read ([chatIncomplete]).
         */
        regenerateReply: function (requestId, expectedId) {
            const ctx = context();
            const messages = ctx ? chatOf(ctx) : [];
            const last = messages[messages.length - 1];
            if (!showsCharacter(expectedId)) {
                postChatResult(requestId, false, 'stale');
            } else if (refusesChatWrite(ctx)) {
                postChatResult(requestId, false, incompleteError());
            } else if (!last || !last[S.message.isUser]) {
                postChatResult(requestId, false, 'stale');
            } else if (refusesReply(ctx)) {
                postChatResult(requestId, false, 'busy');
            } else if (!isModelConnected(ctx)) {
                postChatResult(requestId, false, NOT_CONNECTED);
            } else {
                try {
                    noteReplyAsked();
                    clickElement(C.options.regenerate);
                    postChatResult(requestId, true);
                } catch (e) {
                    postError('Regenerate failed: ' + e);
                    postChatResult(requestId, false, 'failed');
                }
            }
        },

        /**
         * Runs [action] on message [messageId] if it still has [sendDate] and the page shows
         * character [expectedId] (else `stale`), and answers with a `chatResult` tagged [requestId].
         * A picture of ours has no edit, regenerate and continue. Only copy runs during a generation; regenerate and continue answer `busy` while
         * [refusesReply], and branch, which opens another chat, while the
         * open one is being saved. While the chat is being read
         * ([chatIncomplete]) everything answers `loading`, a copy only when its message isn't there.
         */
        messageAction: function (requestId, messageId, sendDate, action, expectedId) {
            const ctx = context();
            const run = hasOwn(MESSAGE_ACTIONS, action) ? MESSAGE_ACTIONS[action] : null;
            const id = Number(messageId);
            const message = ctx ? chatOf(ctx)[id] : null;
            if (!run || ((GENERATING_ACTIONS.indexOf(action) >= 0 || action === 'edit') && isPicture(message))) {
                postChatResult(requestId, false, 'failed');
            } else if (!showsCharacter(expectedId)) {
                postChatResult(requestId, false, 'stale');
            } else if ((action !== 'copy' || !message) && refusesChatWrite(ctx)) {
                postChatResult(requestId, false, incompleteError());
            } else if (!message || sendDateOf(message) !== String(sendDate)) {
                postChatResult(requestId, false, 'stale');
            } else if (action !== 'copy' && (GENERATING_ACTIONS.indexOf(action) >= 0 ? refusesReply(ctx) : generating || (action === 'branch' && chatSavePending()))) {
                postChatResult(requestId, false, 'busy');
            } else if (GENERATING_ACTIONS.indexOf(action) >= 0 && !isModelConnected(ctx)) {
                postChatResult(requestId, false, NOT_CONNECTED);
            } else {
                if (GENERATING_ACTIONS.indexOf(action) >= 0) noteReplyAsked();
                else if (action !== 'copy') noteChatWrite();
                if (CHANGING_ACTIONS.indexOf(action) >= 0) saveChange();
                Promise.resolve()
                    .then(function () { return run(ctx, id); })
                    .then(function (extra) {
                        postChatResult(requestId, true, null, extra && extra.text !== undefined ? extra : null);
                    }, function (e) {
                        postError('Message action failed: ' + e);
                        postChatResult(requestId, false, 'failed');
                    });
            }
        },

        /**
         * Sends [text] through SillyTavern's own send (a `/command` runs as if typed there) and
         * answers `chatResult` tagged [requestId]: ok once sent, `stale` (nothing sent) when the page
         * doesn't show character [expectedId], `busy` (before touching the textarea) while SillyTavern
         * would ignore the click ([refusesReply]), `loading` while the chat is being read ([chatIncomplete]:
         * the message would be saved as the whole chat), `notConnected` (before touching the textarea) when no
         * model is connected, `failed` without the textarea. A `/command` skips the connection check,
         * as in SillyTavern, which runs commands before checking.
         */
        sendMessage: function (requestId, text, expectedId) {
            const message = String(text);
            const input = document.querySelector(S.dom.sendTextarea);
            if (!showsCharacter(expectedId)) {
                postChatResult(requestId, false, 'stale');
            } else if (refusesChatWrite(context())) {
                postChatResult(requestId, false, incompleteError());
            } else if (refusesReply(context())) {
                // SillyTavern would ignore the click and leave the text in its hidden field.
                postChatResult(requestId, false, 'busy');
            } else if (!message.trim().startsWith('/') && !isModelConnected(context())) {
                postChatResult(requestId, false, NOT_CONNECTED);
            } else if (!input) {
                postChatResult(requestId, false, 'failed');
            } else {
                // A command may not ask for a reply at all.
                const isCommand = message.trim().startsWith('/');
                if (isCommand) noteChatWrite(); else noteReplyAsked();
                setInputText(input, message);
                // The field's own copy: it changes line breaks.
                unreadMessage = isCommand ? null : { value: input.value };
                if (!isCommand) {
                    const ctx = context();
                    post('sendState', { state: 'waiting', text: message, characterId: currentCharacterId(ctx), chatFile: currentChatFile(ctx) });
                }
                clickElement(S.dom.sendButton);
                postChatResult(requestId, true);
            }
        },

        /**
         * SillyTavern's impersonate, answered by `chatResult` tagged [requestId] (`notConnected`
         * when no model is connected, `busy` while [refusesReply]; `loading` while the chat is being read; `stale` when the page doesn't show character
         * [expectedId]); the text arrives as `impersonateReady`, with its chat.
         */
        impersonate: function (requestId, expectedId) {
            const refused = !showsCharacter(expectedId) ? 'stale' : refusesChatWrite(context()) ? incompleteError() : refusesReply(context()) ? 'busy' : null;
            if (refused) {
                postChatResult(requestId, false, refused);
                return;
            }
            if (!isModelConnected(context())) {
                postChatResult(requestId, false, NOT_CONNECTED);
                return;
            }
            noteReplyAsked();
            clickElement(C.options.impersonate);
            postChatResult(requestId, true);
        },

        stopGeneration: function () {
            const ctx = context();
            if (ctx) ctx[S.context.stopGeneration]();
        },

        /**
         * Closes the open message editor: [save] keeps what was typed, else it is dropped. Answers `chatResult` tagged
         * [requestId]: ok, `stale` when there is no editor to save any more, `loading` or `notLoaded` with the editor still
         * open while the chat isn't there ([chatIncomplete]), else `failed`.
         */
        finishEdit: function (requestId, save) {
            let error;
            try {
                error = finishEdit(save === true);
            } catch (e) {
                postError('Finishing an edit failed: ' + e);
                error = 'failed';
            }
            postChatResult(requestId, !error, error);
        },

        /**
         * The banner's Connect: presses SillyTavern's connect button for the selected API, as
         * the lease does after a takeover, and answers `connectResult` tagged [requestId].
         */
        connectModel: function (requestId) {
            connectModel().then(function (result) {
                post('connectResult', Object.assign({ requestId: requestId }, result));
            }, function (e) {
                postError('Connect failed: ' + e);
                post('connectResult', { requestId: requestId, outcome: 'failed', connected: false });
            });
        },

        /**
         * The app's interrupt: arms the save watch, then stops the reply. `chatSaved` follows
         * once SillyTavern's save of the partial reply has completed.
         */
        interruptReply: function () {
            appStops++;
            watchChatSave();
            const ctx = context();
            if (ctx) ctx[S.context.stopGeneration]();
        },

        /**
         * Installs the desktop extension in SillyTavern: POSTs [body] (built by the app) to
         * SillyTavern's install endpoint with its own request headers. Answers `extensionResult`.
         */
        installExtension: function (requestId, body) {
            extensionRequest(requestId, S.api.extensionInstall, body, false);
        },

        /** Updates the desktop extension, like [installExtension]; the answer carries `upToDate`. */
        updateExtension: function (requestId, body) {
            extensionRequest(requestId, S.api.extensionUpdate, body, true);
        },

        /**
         * Uninstalls the desktop extension with SillyTavern's delete endpoint, like
         * [installExtension]. Not SillyTavern's `deleteExtension()`: it ignores the answer and reloads.
         */
        uninstallExtension: function (requestId, body) {
            extensionRequest(requestId, S.api.extensionDelete, body, false);
        },

        /** The desktop extension is reported for this load: the persona re-read stops (only `true` turns it off). */
        setExtensionReported: function (reported) {
            if (reported === true) extensionReported = true;
        },

        /**
         * Start new chat ([deleteCurrent] false) or Restart chat (true), answered with `chatResult`.
         * Refused with `noChat` when no character's chat is open: SillyTavern's doNewChat() then
         * returns without doing anything; with `stale` when the page shows another character than
         * [expectedId], so Restart chat can't delete that character's chat. `busy` while a reply
         * generates or isn't saved yet: SillyTavern's doNewChat() clears the chat without saving it;
         * `loading` while the chat is being read: its messages would land in the new one; `unsaved` when the last save of the
         * chat to keep failed and another try fails too ([savedBeforeLeaving]); `notDeleted` when Restart chat
         * started the new chat but the old one is still there.
         */
        newChat: function (requestId, deleteCurrent, expectedId) {
            if (!showsCharacter(expectedId)) {
                postChatResult(requestId, false, 'stale');
                return;
            }
            const ctx = context();
            const refused = chatWriteRefusal();
            if (refused) {
                postChatResult(requestId, false, refused === 'loading' ? incompleteError() : refused);
                return;
            }
            if (!ctx || !currentCharacterId(ctx)) {
                postChatResult(requestId, false, 'noChat');
                return;
            }
            Promise.all([scriptModule(), deleteCurrent === true || savedBeforeLeaving()])
                .then(function (ready) {
                    if (!ready[1]) return 'unsaved';
                    if (!showsCharacter(expectedId)) return 'stale';
                    if (deleteCurrent === true) return restartChat(ready[0], currentCharacterId(context()));
                    return Promise.resolve(ready[0][S.doNewChat]({ deleteCurrentChat: false })).then(function () { return null; });
                })
                .then(function (error) { postChatResult(requestId, !error, error); }, function (e) {
                    postError('New chat failed: ' + e);
                    postChatResult(requestId, false, 'failed');
                });
        },

        /**
         * Deletes character [id]'s chat [chatFile] (no `.jsonl`) through SillyTavern's own code.
         * If it's the chat open in the page, the page's chat is closed first, so its messages
         * can't be saved under the character's next chat and no new greeting-only chat is made.
         * Answered with `chatResult`: `busy` while the open chat's reply generates or isn't saved
         * yet (its late save could bring the deleted file back) or if SillyTavern wouldn't close
         * the chat, `loading` while it is being read.
         */
        deleteChat: function (requestId, id, chatFile) {
            const ctx = context();
            const index = ctx ? characterIndex(ctx, id) : -1;
            if (index < 0 || typeof chatFile !== 'string' || !chatFile) {
                postChatResult(requestId, false, 'failed');
                return;
            }
            const isOpen = isOpenChat(ctx, id, chatFile);
            const refused = isOpen ? chatWriteRefusal() : null;
            if (refused) {
                postChatResult(requestId, false, refused);
                return;
            }
            const close = isOpen
                ? scriptModule().then(function (script) { return script[S.closeCurrentChat](); })
                : Promise.resolve(true);
            close
                .then(function (closed) {
                    if (closed !== true) {
                        postChatResult(requestId, false, 'busy');
                        return;
                    }
                    return deleteChatFile(ctx, index, chatFile).then(function (deleted) {
                        postChatResult(requestId, deleted, deleted ? null : 'failed');
                        if (deleted && isOpen) refreshStartPage();
                    });
                })
                .catch(function (e) {
                    postError('Delete chat failed: ' + e);
                    postChatResult(requestId, false, 'failed');
                });
        },

        /** The app's theme for the clean layout: `{ dark, colors: { name: '#rrggbb' } }` → `--tt-*`. */
        setTheme: function (theme) {
            if (!theme || typeof theme !== 'object') return;
            const colors = theme.colors || {};
            const style = document.documentElement.style;
            Object.keys(colors).forEach(function (key) {
                const value = String(colors[key]);
                if (!THEME_KEY.test(key) || !THEME_COLOR.test(value)) return;
                style.setProperty('--tt-' + key.replace(/[A-Z]/g, function (c) { return '-' + c.toLowerCase(); }), value);
            });
            document.body.classList.toggle(DARK_CLASS, theme.dark === true);
        },

        /** Whether the app draws a picture behind the page, which is see-through then and hides SillyTavern's background. */
        setChatBackground: function (on) {
            hasOwnBackground = on === true;
            updateBackgroundFlag();
        },

        /** The size of messages' text in the clean layout, as a factor. What is being read stays in view; the same size again does nothing. */
        setTextScale: function (scale) {
            if (typeof scale !== 'number' || !(scale >= TEXT_SCALE_MIN && scale <= TEXT_SCALE_MAX)) return;
            if (document.documentElement.style.getPropertyValue(TEXT_SCALE_VAR) === String(scale)) return;
            keepReadingPlace(function () {
                document.documentElement.style.setProperty(TEXT_SCALE_VAR, String(scale));
                document.body.classList.toggle(TEXT_SCALED_CLASS, scale !== 1);
            });
        },
    };

    // ---- API connections: the connection state for the native screen. Reads only:
    // never a key's value, only whether one is saved and its label.

    const A = S.apiConnection;
    let i18nModule = null;
    let secretsModule = null;

    function i18nApi() {
        if (!i18nModule) i18nModule = import(new URL(A.i18nModulePath, location.href).href);
        return i18nModule;
    }

    function secretsApi() {
        if (!secretsModule) secretsModule = import(new URL(A.secretsModulePath, location.href).href);
        return secretsModule;
    }

    /** A select's options as `{ id, name }`, names as SillyTavern shows them. */
    function selectOptions(selector) {
        return Array.prototype.map.call(document.querySelectorAll(selector + ' option'), function (option) {
            return { id: option.value, name: (option.textContent || '').trim() };
        });
    }

    /** `list` (a select), `text` (a free-text input) or `server` (no control: the server's loaded model). */
    function modelKind(controlId) {
        const control = controlId ? document.getElementById(controlId) : null;
        if (control instanceof HTMLSelectElement) return 'list';
        if (control instanceof HTMLInputElement) return 'text';
        return 'server';
    }

    function controlValue(controlId) {
        const control = controlId ? document.getElementById(controlId) : null;
        const value = control && typeof control.value === 'string' ? control.value : '';
        return value || null;
    }

    /** The active key's label for SECRET_KEYS member [name]: '' when unlabeled, null when none is saved. */
    function activeKeyLabel(secrets, name) {
        const key = name ? secrets[A.secretKeys][name] : null;
        const entries = key ? secrets[A.secretState][key] : null;
        if (!Array.isArray(entries)) return null;
        const active = entries.find(function (entry) { return entry && entry[A.secretActive]; });
        if (!active) return null;
        const label = active[A.secretLabel];
        return typeof label === 'string' ? label : '';
    }

    function keyRule(rule) {
        if (!rule.secret) return 'none';
        return rule.keyOptional ? 'optional' : 'required';
    }

    function chatSourceOption(ctx, secrets, option) {
        const rule = hasOwn(A.chatSources, option.id) ? A.chatSources[option.id] : null;
        if (!rule) return Object.assign(option, { setUp: false });
        const settings = ctx[A.chatSettings] || {};
        return Object.assign(option, {
            setUp: true,
            key: keyRule(rule),
            keyLabel: activeKeyLabel(secrets, rule.secret),
            hasAddress: rule.address === true,
            address: rule.address === true ? String(settings[A.customUrlField] || '') : '',
            modelKind: modelKind(rule.model),
            model: rule.address === true ? (settings[A.customModelField] || null) : controlValue(rule.model),
        });
    }

    function textTypeOption(ctx, secrets, option) {
        const rule = hasOwn(A.textTypes, option.id) ? A.textTypes[option.id] : null;
        if (!rule) return Object.assign(option, { setUp: false });
        const urls = (ctx[A.textSettings] || {})[A.serverUrlsField] || {};
        return Object.assign(option, {
            setUp: true,
            key: keyRule(rule),
            keyLabel: activeKeyLabel(secrets, rule.secret),
            hasAddress: rule.address === true,
            address: rule.address === true ? String(urls[option.id] || '') : '',
            modelKind: modelKind(rule.model),
            model: controlValue(rule.model),
        });
    }

    /** The model the status line names: SillyTavern's selection, or a local server's loaded model (its status text). */
    function currentModel(ctx, api, textType, connected, bypassed) {
        if (api === A.chatApi) return ctx[A.getChatModel]() || null;
        if (api !== A.textApi || !hasOwn(A.textTypes, textType)) return null;
        const rule = A.textTypes[textType];
        if (rule.model) return controlValue(rule.model);
        return connected && !bypassed ? ctx[M.onlineStatus] : null;
    }

    /** Connection Manager names (st-selectors.js), declared before the first use. */
    const CM = A.profiles;

    function profileState(ctx) {
        let available = true;
        try {
            slashCommand(ctx, CM.command);
        } catch (e) {
            available = false;
        }
        const settings = (ctx[S.context.extensionSettings] || {})[CM.settings] || {};
        const list = Array.isArray(settings[CM.list]) ? settings[CM.list] : [];
        return {
            profilesAvailable: available,
            profiles: available ? list.map(function (p) { return { id: String(p[CM.id]), name: String(p[CM.name]) }; }) : [],
            selectedProfile: available && settings[CM.selected] ? String(settings[CM.selected]) : null,
            noneProfileName: CM.none,
        };
    }

    /** Posts `apiConnection`: the selected API, source and type, status, every option's setup and the profiles. */
    async function sendApiConnection() {
        const ctx = context();
        if (!ctx) return;
        try {
            const results = await Promise.all([secretsApi(), i18nApi()]);
            const secrets = results[0];
            const api = ctx[M.mainApi];
            // Before SillyTavern has read its settings (a page parked at load) there is no API yet.
            if (typeof api !== 'string' || !api) return;
            const chatSource = String((ctx[A.chatSettings] || {})[A.chatSourceField] || '');
            const textType = String((ctx[A.textSettings] || {})[A.textTypeField] || '');
            const connected = isModelConnected(ctx);
            const bypassed = connected && A.bypassedStatuses.some(function (status) { return ctx[M.onlineStatus] === results[1][A.translate](status); });
            post('apiConnection', Object.assign({
                api: api,
                chatSource: chatSource,
                textType: textType,
                connected: connected,
                bypassed: bypassed,
                model: currentModel(ctx, api, textType, connected, bypassed),
                autoConnect: (ctx[S.powerUser.context] || {})[A.powerUserAutoConnect] === true,
                apis: selectOptions(A.apiSelect).map(function (option) {
                    const form = option.id === A.chatApi ? 'chat' : (option.id === A.textApi ? 'text' : null);
                    return Object.assign(option, { setUp: form !== null, form: form });
                }),
                chatSources: selectOptions(A.sourceSelect).map(function (o) { return chatSourceOption(ctx, secrets, o); }),
                textTypes: selectOptions(A.typeSelect).map(function (o) { return textTypeOption(ctx, secrets, o); }),
            }, profileState(ctx)));
        } catch (e) {
            postError('API connection state failed: ' + e);
        }
    }

    let apiConnectionTimer = null;
    function scheduleApiConnection() {
        clearTimeout(apiConnectionTimer);
        apiConnectionTimer = setTimeout(sendApiConnection, LIST_DEBOUNCE_MS);
    }

    /** How long Connect waits for SillyTavern's own check to finish, the last step of [connectApi]. */
    const CONNECT_ATTEMPT_MAX_MS = 15000;
    /** A check that hasn't started by then (its Connect button never got `disabled`) didn't run. */
    const CONNECT_START_MS = 2000;
    /** The button must stay idle this long: a source change can press Connect twice in a row. */
    const CONNECT_SETTLE_MS = 300;
    const CONNECT_POLL_MS = 100;

    /** The rule and CONNECT_API_MAP name for [request]'s API and source or type, or null when the app doesn't set it up. */
    function connectTarget(ctx, request) {
        const api = request.api;
        let id = null;
        if (api === A.chatApi && hasOwn(A.chatSources, request.source)) id = request.source;
        else if (api === A.textApi && hasOwn(A.textTypes, request.type)) id = request.type;
        if (!id) return null;
        const rule = api === A.chatApi ? A.chatSources[id] : A.textTypes[id];
        const map = ctx[A.connectApiMap] || {};
        const name = Object.keys(map).find(function (key) {
            const entry = map[key];
            if (entry[A.connectMapSelected] !== api) return false;
            return (api === A.chatApi ? entry[A.connectMapSource] : entry[A.connectMapType]) === id;
        });
        return name ? { api: api, id: id, rule: rule, name: name } : null;
    }

    function isCurrentTarget(ctx, target) {
        if (ctx[M.mainApi] !== target.api) return false;
        const current = target.api === A.chatApi
            ? (ctx[A.chatSettings] || {})[A.chatSourceField]
            : (ctx[A.textSettings] || {})[A.textTypeField];
        return current === target.id;
    }

    /**
     * Resolves once SillyTavern's check on [button] has finished: it started (the `disabled`
     * class, `startStatusLoading`) and stayed idle for CONNECT_SETTLE_MS, or never started within
     * CONNECT_START_MS (e.g. no key saved: SillyTavern returns before checking), or after
     * CONNECT_ATTEMPT_MAX_MS. Polls, bounded, as SillyTavern's own `/api` waits.
     */
    function waitForAttempt(button) {
        return new Promise(function (resolve) {
            const startedAt = Date.now();
            let seen = false;
            let idleSince = startedAt;
            (function check() {
                const now = Date.now();
                const busy = !!button && button.classList.contains(M.connectingClass);
                if (busy) {
                    seen = true;
                    idleSince = now;
                }
                const settled = !busy && now - idleSince >= CONNECT_SETTLE_MS;
                if ((settled && (seen || now - startedAt >= CONNECT_START_MS)) || now - startedAt >= CONNECT_ATTEMPT_MAX_MS) {
                    resolve();
                    return;
                }
                setTimeout(check, CONNECT_POLL_MS);
            })();
        });
    }

    function trimmed(value) {
        return typeof value === 'string' ? value.trim() : '';
    }

    /** Step 1: adds [key] as the active key and returns its id, null when that failed. Never called empty: writeSecret DELETES the key then. */
    async function writeKey(secrets, target, key) {
        return await secrets[A.writeSecret](secrets[A.secretKeys][target.rule.secret], key) || null;
    }

    /** What SillyTavern 1.20 ties [target]'s requests to: a credential, or null when it takes the active key. */
    function tiedCredential(ctx, target) {
        const state = target.rule === A.chatSources.custom ? (ctx[A.chatSettings] || {})[A.tiedKey.state] : null;
        const active = state ? state[A.tiedKey.active] : null;
        return active ? active[A.tiedKey.credential] || {} : null;
    }

    /** Whether a key for [address] goes out without encryption, which SillyTavern asks about before it ties one. */
    function isUnencrypted(address) {
        return /^\s*http:/i.test(address || '');
    }

    /** Step 3: ties key [id] of the kind [key] to the address there is now. [unencrypted]: the user has said yes to that, so SillyTavern's pop-up about it is answered. */
    async function tieKey(key, id, unencrypted) {
        const modules = await Promise.all([import(new URL(A.tiedKey.modulePath, location.href).href), popupModule()]);
        const popups = modules[1][S.popups.popup][S.popups.util][S.popups.list];
        const before = popups.slice();
        const tied = modules[0][A.tiedKey.bind](key, id);
        const question = popups.find(function (popup) { return before.indexOf(popup) < 0; });
        if (question && unencrypted) question[S.popups.pressOk]();
        await tied;
    }

    /** Step 2: the server address, through SillyTavern's `/api-url` without its auto-connect. */
    async function writeAddress(ctx, target, url) {
        if (!url || !target.rule.address) return true;
        const urlTarget = target.api === A.chatApi ? A.customApiUrlTarget : target.id;
        const result = await slashCommand(ctx, A.commands.apiUrl).callback({ api: urlTarget, connect: 'false', quiet: 'true' }, url);
        return !!result;
    }

    /** Step 4: a free-text model, typed into SillyTavern's own field (its handler saves it). */
    function writeTextModel(target, model) {
        if (!model || modelKind(target.rule.model) !== 'text') return;
        jq()(document.getElementById(target.rule.model)).val(model).trigger(A.modelInputEvent);
    }

    /**
     * Connect: key, address and model first, stopping at the first failure, then SillyTavern's
     * own `/api` when the API, source or type changes (it presses Connect), else its Connect button;
     * then waits for that check to finish. The request is never logged or sent back.
     * Outcome: `connected`, `notConnected`, `keyFailed`, `failed`, `unsupported`, `noContext`, or
     * `askUnencrypted`: nothing was done, as the user has to say first that a key may go to an http://
     * address (`unencrypted` in the request).
     */
    async function connectApi(request) {
        const ctx = context();
        if (!ctx) return { outcome: 'noContext', connected: false };
        const target = connectTarget(ctx, request || {});
        if (!target) return { outcome: 'unsupported', connected: false };
        const secrets = await secretsApi();
        const key = target.rule.secret ? trimmed(request.key) : '';
        const address = trimmed(request.url);
        const tied = tiedCredential(ctx, target);
        const oldId = tied && address ? tied[A.tiedKey.id] : null;
        const unencrypted = isUnencrypted(address || (ctx[A.chatSettings] || {})[A.customUrlField]);
        if (tied && (key || oldId) && unencrypted && request.unencrypted !== true) return { outcome: 'askUnencrypted', connected: false };
        const newId = key ? await writeKey(secrets, target, key) : null;
        if (key && !newId) return { outcome: 'keyFailed', connected: false };
        const secret = secrets[A.secretKeys][target.rule.secret];
        const kind = newId ? secret : (tied && tied[A.tiedKey.key]) || secret;
        if (!await writeAddress(ctx, target, address)) return { outcome: 'failed', connected: false };
        if (tied && (newId || oldId)) await tieKey(kind, newId || oldId, unencrypted);
        writeTextModel(target, trimmed(request.model));
        const button = document.querySelector(M.connectButtons[target.api]);
        const attempt = waitForAttempt(button);
        if (!isCurrentTarget(ctx, target)) {
            await slashCommand(ctx, A.commands.api).callback({ quiet: 'true' }, target.name);
        } else if (button && !button.classList.contains(M.connectingClass)) {
            button.click();
        }
        await attempt;
        const connected = isModelConnected(context());
        return { outcome: connected ? 'connected' : 'notConnected', connected: connected };
    }

    /** The selected setup's model control, or null when SillyTavern has selected one the app doesn't set up. */
    function currentModelControl(ctx) {
        const api = ctx[M.mainApi];
        let rule = null;
        if (api === A.chatApi) rule = A.chatSources[(ctx[A.chatSettings] || {})[A.chatSourceField]];
        else if (api === A.textApi) rule = A.textTypes[(ctx[A.textSettings] || {})[A.textTypeField]];
        return rule && rule.model ? document.getElementById(rule.model) : null;
    }

    /** The model list SillyTavern loaded for the selected setup (a select's options), as `{ id, name }`. */
    function apiModels(ctx) {
        const control = currentModelControl(ctx);
        if (!(control instanceof HTMLSelectElement)) return null;
        const seen = {};
        return Array.prototype.filter.call(control.options, function (option) {
            if (!option.value || seen[option.value]) return false;
            seen[option.value] = true;
            return true;
        }).map(function (option) {
            return { id: option.value, name: (option.textContent || '').trim() || option.value };
        });
    }

    /**
     * Picks [value] through SillyTavern's `/model`, but only when it is exactly one of the current
     * options: `/model` would otherwise fall back to a case-insensitive or fuzzy match.
     */
    async function setApiModel(value) {
        const ctx = context();
        const models = ctx ? apiModels(ctx) : null;
        if (!models || typeof value !== 'string' || !models.some(function (m) { return m.id === value; })) return false;
        const result = await slashCommand(ctx, A.commands.model).callback({ quiet: 'true' }, value);
        return result === value;
    }

    /** The prompt and length of Test Message: a short message, as SillyTavern's own test sends "Hi". */
    const TEST_MESSAGE_PROMPT = 'Hi';
    /** Only a limit. A model that thinks first needs room for that before it writes anything. */
    const TEST_MESSAGE_LENGTH = 1024;

    /**
     * Test Message: one short generation through SillyTavern's `generateRaw`, only ever on
     * the user's tap. True when the model answered, also with nothing but thoughts. The answer itself
     * is never posted or logged.
     */
    async function testMessage() {
        const ctx = context();
        if (!ctx) return false;
        try {
            await ctx[A.generateRaw]({ prompt: TEST_MESSAGE_PROMPT, responseLength: TEST_MESSAGE_LENGTH });
        } catch (e) {
            if (!e || e.message !== A.emptyAnswer) throw e;
        }
        return true;
    }

    // ---- Connection profiles: SillyTavern's Connection Manager. Select, create and save use its
    // commands; rename and delete have none, so the bridge repeats what its own buttons do once their
    // popups are confirmed (connection-manager/index.js, 1.19.1). Never a popup in the hidden page.


    function profileSettings(ctx) {
        return (ctx[S.context.extensionSettings] || {})[CM.settings] || null;
    }

    function findProfile(ctx, id) {
        const settings = profileSettings(ctx);
        const list = settings && Array.isArray(settings[CM.list]) ? settings[CM.list] : [];
        return list.find(function (p) { return String(p[CM.id]) === String(id); }) || null;
    }

    /** SillyTavern's dropdown, rebuilt as `renderConnectionProfiles` does: `<None>` first, then the profiles by name. */
    function renderProfileDropdown(ctx) {
        const select = document.querySelector(CM.dropdown);
        const settings = profileSettings(ctx);
        if (!select || !settings) return;
        const selected = settings[CM.selected];
        select.innerHTML = '';
        const none = document.createElement('option');
        none.value = '';
        none.textContent = CM.none;
        none.selected = !selected;
        select.appendChild(none);
        settings[CM.list].sort(function (a, b) { return a[CM.name].localeCompare(b[CM.name]); }).forEach(function (p) {
            const option = document.createElement('option');
            option.value = p[CM.id];
            option.textContent = p[CM.name];
            option.selected = p[CM.id] === selected;
            select.appendChild(option);
        });
    }

    async function emitEvent(ctx, key) {
        const args = Array.prototype.slice.call(arguments, 2);
        const events = ctx[S.context.eventSource];
        await events.emit.apply(events, [eventName(ctx, key)].concat(args));
    }

    /** Selects profile [id] (null: none) with `/profile`, by its exact name only. */
    async function selectProfile(id) {
        const ctx = context();
        if (!ctx) return false;
        const command = slashCommand(ctx, CM.command);
        if (id === null || id === undefined) return (await command.callback({}, CM.none)) === CM.none;
        const profile = findProfile(ctx, id);
        if (!profile) return false;
        return (await command.callback({ await: 'true' }, profile[CM.name])) === profile[CM.name];
    }

    /** `/profile-create`: SillyTavern saves every field of the current connection and selects it. */
    async function createProfile(name) {
        const ctx = context();
        if (!ctx || typeof name !== 'string' || !name.trim()) return false;
        return !!(await slashCommand(ctx, CM.create).callback({}, name));
    }

    /** `/profile-update`: overwrites the selected profile with the current settings. */
    async function updateProfile() {
        const ctx = context();
        if (!ctx) return false;
        return !!(await slashCommand(ctx, CM.update).callback({}, ''));
    }

    /**
     * Renames profile [id] as SillyTavern's edit popup does once confirmed: sanitize, refuse an empty
     * or taken name (and `<None>`), set it, save, emit CONNECTION_PROFILE_UPDATED, redraw the dropdown.
     */
    async function renameProfile(id, name) {
        const ctx = context();
        const profile = ctx ? findProfile(ctx, id) : null;
        if (!profile || typeof name !== 'string') return false;
        const sanitizer = window[CM.sanitizer];
        const clean = sanitizer ? String(sanitizer.sanitize(name)) : name;
        const taken = profileSettings(ctx)[CM.list].some(function (p) { return p !== profile && p[CM.name] === clean; });
        if (!clean.trim() || taken || clean === CM.none) return false;
        const before = structuredClone(profile);
        profile[CM.name] = clean;
        ctx[S.context.saveSettingsDebounced]();
        await emitEvent(ctx, CM.updatedEvent, before, profile);
        renderProfileDropdown(ctx);
        return true;
    }

    /**
     * Deletes profile [id], the selected one, as SillyTavern's delete button does once its confirm is
     * accepted (the app asked first): remove it, clear the selection, save, emit
     * CONNECTION_PROFILE_DELETED, redraw the dropdown, emit CONNECTION_PROFILE_LOADED `<None>`.
     */
    async function deleteProfile(id) {
        const ctx = context();
        const settings = ctx ? profileSettings(ctx) : null;
        if (!settings || String(settings[CM.selected]) !== String(id)) return false;
        const index = settings[CM.list].findIndex(function (p) { return String(p[CM.id]) === String(id); });
        if (index === -1) return false;
        const profile = settings[CM.list][index];
        settings[CM.list].splice(index, 1);
        settings[CM.selected] = null;
        ctx[S.context.saveSettingsDebounced]();
        await emitEvent(ctx, CM.deletedEvent, profile);
        renderProfileDropdown(ctx);
        await emitEvent(ctx, CM.loadedEvent, CM.none);
        return true;
    }

    /** The suggested name for a new profile, built as SillyTavern's own create popup does. */
    async function profileNameSuggestion() {
        const ctx = context();
        if (!ctx) return '';
        const parts = [];
        for (const name of CM.suggestionCommands) {
            try {
                parts.push(String(await slashCommand(ctx, name).callback({ quiet: 'true' }, '') || ''));
            } catch (e) {
                parts.push('');
            }
        }
        const base = (parts[0] + ' ' + parts[1] + ' - ' + parts[2]).replace(/\s+/g, ' ').trim();
        const names = (profileSettings(ctx) || {})[CM.list] || [];
        const taken = function (n) { return names.some(function (p) { return p[CM.name] === n; }); };
        for (let i = 0; i < 1000; i++) {
            const candidate = i === 0 ? base : base + ' (' + i + ')';
            if (!taken(candidate)) return candidate;
        }
        return '';
    }

    /** Runs a profile action and answers `apiResult` tagged [requestId]; never throws into the page. */
    function answerProfileAction(requestId, source, action) {
        Promise.resolve().then(action).then(function (ok) {
            post('apiResult', { requestId: requestId, ok: ok === true });
        }, function (e) {
            postError(source + ' failed: ' + e, source);
            post('apiResult', { requestId: requestId, ok: false });
        });
    }

    /** SillyTavern's Auto-connect checkbox, set as a click would (its `input` handler saves settings). */
    function setAutoConnect(enabled) {
        const box = document.querySelector(A.autoConnectCheckbox);
        if (!box) return false;
        jq()(box).prop('checked', enabled === true).trigger(A.autoConnectEvent);
        scheduleApiConnection();
        return true;
    }

    const apiConnectionActions = {
        /** Answers `apiConnectResult` tagged [requestId]; see connectApi. */
        connectApi: function (requestId, request) {
            connectApi(request).then(function (result) {
                post('apiConnectResult', Object.assign({ requestId: requestId }, result));
            }, function (e) {
                postError('connectApi failed: ' + e, 'connectApi');
                post('apiConnectResult', { requestId: requestId, outcome: 'failed', connected: false });
            });
        },
        /** Answers `apiModels` tagged [requestId]: the selected setup's loaded list, ok false when it has none. */
        requestApiModels: function (requestId) {
            let models = null;
            try {
                const ctx = context();
                models = ctx ? apiModels(ctx) : null;
            } catch (e) {
                postError('requestApiModels failed: ' + e, 'requestApiModels');
            }
            post('apiModels', { requestId: requestId, ok: models !== null, models: models || [] });
        },
        /** Answers `apiResult` tagged [requestId]: ok once SillyTavern selected exactly [value]. */
        setModel: function (requestId, value) {
            setApiModel(value).then(function (ok) {
                post('apiResult', { requestId: requestId, ok: ok });
            }, function (e) {
                postError('setModel failed: ' + e, 'setModel');
                post('apiResult', { requestId: requestId, ok: false });
            });
        },
        /** Answers `apiResult` tagged [requestId]: ok when the model answered. */
        testMessage: function (requestId) {
            testMessage().then(function (ok) {
                post('apiResult', { requestId: requestId, ok: ok });
            }, function () {
                // SillyTavern's error may quote the provider's answer: only a fixed text is posted.
                postError('testMessage failed', 'testMessage');
                post('apiResult', { requestId: requestId, ok: false });
            });
        },
        /** Profiles: each answers `apiResult` tagged [requestId]. */
        selectProfile: function (requestId, id) {
            answerProfileAction(requestId, 'selectProfile', function () { return selectProfile(id); });
        },
        createProfile: function (requestId, name) {
            answerProfileAction(requestId, 'createProfile', function () { return createProfile(name); });
        },
        updateProfile: function (requestId) {
            answerProfileAction(requestId, 'updateProfile', updateProfile);
        },
        renameProfile: function (requestId, id, name) {
            answerProfileAction(requestId, 'renameProfile', function () { return renameProfile(id, name); });
        },
        deleteProfile: function (requestId, id) {
            answerProfileAction(requestId, 'deleteProfile', function () { return deleteProfile(id); });
        },
        /** Answers `apiResult` tagged [requestId] with `name`: SillyTavern's suggestion for a new profile. */
        requestProfileName: function (requestId) {
            profileNameSuggestion().then(function (name) {
                post('apiResult', { requestId: requestId, ok: !!name, name: name });
            }, function () {
                post('apiResult', { requestId: requestId, ok: false });
            });
        },
        /** Answers `apiResult` tagged [requestId]: ok once the checkbox was set. */
        setAutoConnect: function (requestId, enabled) {
            let ok = false;
            try {
                ok = setAutoConnect(enabled);
            } catch (e) {
                postError('setAutoConnect failed: ' + e, 'setAutoConnect');
            }
            post('apiResult', { requestId: requestId, ok: ok });
        },
    };

    /** A reply is being written, or the last one isn't saved yet. */
    function isReplyRunning(ctx) {
        return isSillyTavernBusy(ctx) || replySettling || chatSavePending() || !!(scriptExports && scriptExports[S.isSendPress]);
    }

    // ---- Parts: other bridge scripts (memory-books.js, memory-questions.js, character-draft.js, character-import.js, continue-chat.js, delete-chat-lorebook.js, app-prompts.js, scene.js, voice.js with voice-words.js, voice-own.js, voice-fix.js, voice-services.js and voice-to-text.js, picture-services.js, pictures.js with picture-request.js, picture-routes.js, picture-maker.js, picture-own.js, picture-view.js, picture-offer.js and picture-ask.js, gallery.js, expressions.js, emotions.js, real-time.js, presets.js, visual-novel.js, left-open.js), injected before
    // this one, each push a factory to window.__ttBridgeParts. Each is called once with the kit and returns
    // `{ actions, onReady, busy?, isWorking?, onChange?, onFullSillyTavern?, onLeftFullSillyTavern?, memoryBook?, isReplyStarting?, isReplyAwaited?, onDecorate?, writesChat?, onAppHidden?, voiceNotes?, replies?, beforeDelete?, busyWith?, isAskingQuietly?, isPicture?, onTapped?, drafts?, pictureProfiles?, chatPictures?, expressionPictures?, onPlaceKept?, deletesMemory? }`: its actions join window.__ttBridge
    // (a name this file already uses keeps this file's action), onReady(ctx) runs each time SillyTavern
    // reports ready, busy() / onChange(fn) hold a page reload while the part is in the middle of
    // something, onFullSillyTavern() runs when the user opens full SillyTavern, onLeftFullSillyTavern() when they leave it, memoryBook is what
    // memory-books.js lets the other parts use (kit.memoryBook()), isReplyStarting() / isReplyAwaited() tell
    // of a reply the part started, onDecorate() runs whenever the drawn messages may have changed and when a reply, a swipe or a chat save is over,
    // writesChat() holds a re-read of the open chat while the part makes something that ends in a save of it,
    // onAppHidden() runs when the app goes to the background, voiceNotes is what voice.js lets scene.js use,
    // replies is what scene.js lets voice-own.js and voice-fix.js use, and beforeDelete(id) runs before the app deletes a message and returns
    // what to run after it. busyWith names what busy() is about when that isn't a memory, isAskingQuietly() tells that the
    // part asks the model for something that is no reply; isPicture, chatPictures, drafts and pictureProfiles are what pictures.js, character-draft.js and
    // picture-services.js let the others use, expressionPictures is what expressions.js does after a rename, and onTapped(message) returns true for a message whose tap the part has dealt with.
    // chatPlace is what chat-place.js lets bridge.js use: whether the chat is as saved, and the message being read.
    // onPlaceKept() runs after keepReadingPlace. deletesMemory(id) tells that deleting that message also deletes a memory, without a question.

    /**
     * Lorebook [name]'s data to be changed, read fresh from the server; null when there is no such lorebook. Throws when it
     * can't be read, or when the page still had something else after a while: a try after that takes the server's.
     */
    async function readLorebookFresh(name) {
        const wi = await worldInfo();
        if (lorebookNames(wi).indexOf(name) < 0) return null;
        if (!await evictSaved(wi, name)) throw new Error('Lorebook still being saved');
        const data = await wi[W.module.load](name);
        if (!data) throw new Error('Lorebook not read');
        return data;
    }

    /**
     * Lorebook [name]'s data on the server, for looking only; null when there is no such lorebook. SillyTavern's own copy stays:
     * read while a save of the lorebook is on its way, it would be replaced by the one from before. Throws when it can't be read.
     */
    async function readLorebook(name) {
        return lorebookNames(await worldInfo()).indexOf(name) < 0 ? null : savedLorebook(context(), name);
    }

    /** SillyTavern's utils.js. */
    function utilsModule() {
        return import(new URL(W.utilsPath, location.href).href);
    }

    /**
     * Saves [data] as the new lorebook [name], which the caller knows is free, and reads it back. Throws unless
     * the server then lists it and has exactly [data]: SillyTavern's save doesn't say when it failed.
     */
    async function saveNewLorebook(name, data) {
        const wi = await worldInfo();
        await whileOnTheWay(name, async function () {
            await wi[W.module.save](name, data, true);
            await wi[W.module.updateList]();
            if (lorebookNames(wi).indexOf(name) < 0 || !await isSavedAs(wi, name, data)) throw new Error('Lorebook not saved');
        });
        sendLorebooks(false);
    }

    /** Makes the page's list of lorebooks the server's when [name] isn't in it yet (made on another page since). */
    async function learnLorebook(name) {
        const wi = await worldInfo();
        if (lorebookNames(wi).indexOf(name) < 0) await wi[W.module.updateList]();
    }

    /**
     * Whether lorebook [name] reaches the prompt in any chat of the open character already: as its Primary or
     * an Additional one, on for every chat, or through the persona in use.
     */
    async function isLinkedElsewhere(name) {
        const wi = await worldInfo();
        const ctx = context();
        const id = currentCharacterId(ctx);
        return primaryLorebook(findCharacter(ctx, id)) === name ||
            extraLorebooks(wi, charLoreKey(id)).indexOf(name) >= 0 ||
            (wi[W.module.globalSelected] || []).indexOf(name) >= 0 ||
            powerUser(ctx)[S.powerUser.currentPersonaLorebook] === name;
    }

    /** A message from the open character with [text], built like a card's first message; `{ message, fileTime }`. */
    async function firstMessageOf(text) {
        const modules = await loadGreetingModules();
        const card = {};
        card[S.character.firstMessage] = text;
        return { message: buildGreeting(context(), card, modules[0], modules[1]), fileTime: modules[1][S.newChat.fileTime]() };
    }

    /** SillyTavern's `translate(text, key)`: [text] in the page's language (itself when not translated). */
    function translateText(text, key) {
        return i18nApi().then(function (module) { return String(module[A.translate](text, key)); });
    }

    /** SillyTavern's pop-up module (popup.js). */
    function popupModule() {
        return import(new URL(S.popups.modulePath, location.href).href);
    }

    /** The chat the page has open: `{ characterId, chatFile, name }` (the character's name), or null for none. */
    function openChatRef() {
        const ctx = context();
        const characterId = ctx ? currentCharacterId(ctx) : null;
        const chatFile = ctx ? currentChatFile(ctx) : null;
        if (!characterId || !chatFile) return null;
        return { characterId: characterId, chatFile: chatFile, name: String(ctx[S.context.name2] || '') };
    }

    const partKit = Object.freeze({
        post: post, postError: postError, context: context, openChat: openChatRef,
        memoryBooksOn: memoryBooksOn, memoryBooksVersion: memoryBooksVersion, translate: translateText,
        /** SillyTavern's `translate(text, key)` itself, for a part that can't wait for each text. */
        translator: function () { return i18nApi().then(function (module) { return module[A.translate]; }); },
        /** () → the names of the lorebooks the page knows at that moment. */
        lorebookLister: function () { return worldInfo().then(function (wi) { return function () { return lorebookNames(wi); }; }); },
        learnLorebook: learnLorebook,
        readLorebook: readLorebook, popupModule: popupModule, scriptModule: scriptModule,
        modelConnected: isModelConnected, replyRunning: isReplyRunning, refusesReply: refusesReply, postJson: postJson, whileAsking: whileAsking,
        /** Reads the characters from the server again and sends them to the app. */
        refreshCharacters: function () { return sendCharacters(true); },
        /** Memory Books is making a memory or a summary. */
        partBusy: function () { return busyPart(function (part) { return !part.busyWith; }).then(Boolean); },
        /** The same, but not while a memory only waits for the user's review: nothing is written then. For what neither reloads the page nor deletes a lorebook. */
        partWorking: function () {
            return Promise.all(parts.map(function (part) { return typeof part.isWorking === 'function' ? part.isWorking() : false; }))
                .then(function (answers) { return answers.indexOf(true) >= 0; });
        },
        appInForeground: function () { return appState.foreground; },
        /** How often the app itself has stopped what is written: it can do that before it says that it is in the background. */
        appStops: function () { return appStops; },
        /** What character-import.js shares: a file the app handed over in pieces. */
        handedFile: function () { return parts.map(function (part) { return part.handedFile; }).find(Boolean); },
        /** What memory-books.js shares: which book is Manual mode's, an entry's kind, and which pop-ups are the app's to show. */
        memoryBook: function () { return parts.map(function (part) { return part.memoryBook; }).find(Boolean); },
        /** What voice.js shares: a voice note's prompt, and what becomes of its reply. */
        voiceNotes: function () { return parts.map(function (part) { return part.voiceNotes; }).find(Boolean); },
        /** What scene.js shares: sending a voice note of the user's, and following its reply. */
        replies: function () { return parts.map(function (part) { return part.replies; }).find(Boolean); },
        /** What character-draft.js shares: asking the model in the background, and why that failed. */
        drafts: function () { return parts.map(function (part) { return part.drafts; }).find(Boolean); },
        /** What picture-services.js shares: a picture profile, and what this SillyTavern can do. */
        pictureProfiles: function () { return parts.map(function (part) { return part.pictureProfiles; }).find(Boolean); },
        /** What pictures.js shares: which file is gone. */
        chatPictures: function () { return parts.map(function (part) { return part.chatPictures; }).find(Boolean); },
        isPicture: isPicture,
        /** Saves [key] as the active key of Chat Completion source [source], as API connections does; true once SillyTavern has it. */
        saveApiKey: async function (source, key) { return !!await writeKey(await secretsApi(), { rule: A.chatSources[source] }, key); },
        /** SillyTavern has an active key for Chat Completion source [source], as far as the page knows. */
        hasApiKey: async function (source) { return activeKeyLabel(await secretsApi(), A.chatSources[source].secret) !== null; },
        utilsModule: utilsModule, secretsModule: secretsApi, isEditingMessage: isEditingMessage, withOwnEditor: withOwnEditor, watchUpload: watchUpload,
        whenChatLoaded: whenChatLoaded, savedBeforeLeaving: savedBeforeLeaving, messageCount: messageCount, chatFiles: chatFiles, openSavedChat: openSavedChat, refreshRecentChats: sendRecentChats,
        chatLoading: function () { return chatLoading(context()); },
        /** The open chat's messages aren't there yet: nothing may be saved in it, nor asked of the model. */
        chatIncomplete: function () { return refusesChatWrite(context()); },
        /** The same, for something the page does on its own: it never makes the app offer Refresh. */
        chatBeingRead: function () { return chatIncomplete(context()); },
        /** For an action the user asked for, like `chatIncomplete`. */
        chatLoadFailed: function () { return chatLoadFailed() && refusesChatWrite(context()); },
        incompleteError: incompleteError,
        keepReadingPlace: keepReadingPlace, refreshBackground: updateBackgroundFlag,
        noteChatWrite: noteChatWrite, asChatSave: asChatSave, isChatChanging: isChatChanging, clickMessageButton: clickMessageButton,
        /** Deletes message [id] as the app's own Delete does. */
        deleteMessage: function (id) { return MESSAGE_ACTIONS.delete(context(), id); },
        /** Asks for another version of the latest message [id], or for a reply when it is the user's. The caller has checked that one can be asked for. */
        regenerate: function (id) {
            noteReplyAsked();
            regenerate(context(), id);
        },
        /** A part's reply is over, perhaps before SillyTavern showed Stop: no "…" card, and runs what waited for it. */
        replyOver: function () {
            refreshChatDecorations();
            if (!replySettling) settleAfterReply();
        },
        serverLorebookNames: serverLorebookNames, saveNewLorebook: saveNewLorebook, learnLorebook: learnLorebook,
        savedLorebook: function (name) { return savedLorebook(context(), name); },
        worldInfoModule: worldInfo, convertBook: convertBook, sendLorebooks: sendLorebooks,
        /** Drops the page's copy of lorebook [name]. */
        forgetLorebook: async function (name) { evict(await worldInfo(), [name]); },
        lorebooksOnTheWay: function () { return onTheWay.slice(); }, takenLorebookNames: takenLorebookNames, whileOnTheWay: whileOnTheWay,
        /** How many entries lorebook [name] has on the server; null when it can't be read. */
        savedEntryCount: async function (name) { return savedEntryCount(await worldInfo(), name); },
        isLinkedElsewhere: isLinkedElsewhere, lorebookLinks: lorebookLinks, deleteLorebook: removeLorebook, firstMessageOf: firstMessageOf,
        /** The page's own copy of a character's card, as last read; undefined when it has none. */
        cardInPage: findCharacter,
        rereadCard: rereadCard, prepareCard: prepareCard, setCardValue: setCardValue, refreshOpenEditor: refreshOpenEditor,
    });
    const parts = startParts();

    function startParts() {
        const factories = Array.isArray(window.__ttBridgeParts) ? window.__ttBridgeParts : [];
        delete window.__ttBridgeParts;
        return factories.map(function (factory) {
            try {
                return factory(partKit) || {};
            } catch (e) {
                postError('Bridge part failed: ' + e);
                return {};
            }
        });
    }

    function partActions() {
        return Object.assign.apply(null, [{}].concat(parts.map(function (part) { return part.actions || {}; })));
    }

    function readyParts(ctx) {
        parts.forEach(function (part) {
            if (typeof part.onReady !== 'function') return;
            try {
                part.onReady(ctx);
            } catch (e) {
                postError('Bridge part failed: ' + e);
            }
        });
    }

    // ---- Reload when nothing would be lost

    /**
     * Why reloading the page now would lose something, or null: a reply running or not saved yet,
     * or a chat save (`reply`); a message open in SillyTavern's editor (`edit`: SillyTavern asks
     * "Leave site?" then, and the edit is lost).
     */
    function reloadBlocker() {
        if (generating || replySettling || chatSavePending() || replyStarting()) return 'reply';
        if (scriptExports && (scriptExports[S.isChatSaving] || scriptExports[S.isSendPress])) return 'reply';
        return isEditingMessage() ? 'edit' : null;
    }

    /** Calls [next] once the message editor has closed: a MutationObserver, no timer. */
    function whenEditorCloses(next) {
        const observer = new MutationObserver(function () {
            if (isEditingMessage()) return;
            observer.disconnect();
            next();
        });
        observer.observe(document.body, { childList: true, subtree: true });
    }

    /** The first part that is busy now, of those [counts] is true for when given; or null. */
    async function busyPart(counts) {
        for (const part of parts) {
            if (counts && !counts(part)) continue;
            if (typeof part.busy === 'function' && typeof part.onChange === 'function' && await part.busy()) return part;
        }
        return null;
    }

    /**
     * Answers `reloadable` tagged [requestId] once a page reload would lose nothing: no blocker
     * (reloadBlocker) and no busy part (Memory Books making a memory, a picture being made). Each wait ends on what ends
     * it: the reply's save (the queue run after a reply, else SillyTavern's own short save flags),
     * the editor closing, the busy part's next change. While waiting it posts `reloadWaiting` with
     * the reason (reply, edit, memory, picture) each time the reason changes. Reloads nothing itself.
     */
    function awaitReloadable(requestId) {
        let told = null;
        function tell(reason) {
            if (reason === told) return;
            told = reason;
            post('reloadWaiting', { requestId: requestId, reason: reason });
        }
        function check() {
            const blocker = reloadBlocker();
            if (blocker === 'reply') {
                tell('reply');
                if (generating || replySettling) whenNotGenerating(check);
                else setTimeout(check, SWITCH_POLL_MS);
            } else if (blocker === 'edit') {
                tell('edit');
                whenEditorCloses(check);
            } else {
                busyPart().then(function (part) {
                    if (!part) {
                        post('reloadable', { requestId: requestId });
                        return;
                    }
                    tell(part.busyWith || 'memory');
                    part.onChange(check);
                }, function (e) {
                    postError('Reload check failed: ' + e, 'awaitReloadable');
                    // Answer anyway, so the app stops waiting: the new text is then read at the next load.
                    post('reloadWaiting', { requestId: requestId, reason: 'failed' });
                });
            }
        }
        check();
    }

    window.__ttBridge = Object.freeze(Object.assign(partActions(), lorebookActions, personaActions, chatActions, apiConnectionActions, {
        requestCharacters: function (fromServer) {
            sendCharacters(fromServer === true);
        },
        requestRecentChats: sendRecentChats,
        awaitReloadable: awaitReloadable,
        /** Posts `apiConnection` now. */
        requestApiConnection: sendApiConnection,
        createCharacter: createCharacter,
        /** Posts `characterCard` tagged [requestId] with [id]'s card, re-read from the server. */
        requestCharacterCard: requestCharacterCard,
        updateCharacter: updateCharacter,
        saveOtherGreetings: saveOtherGreetings,
        deleteCharacter: deleteCharacter,

        /**
         * Opens [id]'s chat (by avatar file name) through SillyTavern's own code: [chatFile]
         * (name without `.jsonl`) if given and it exists, else the character's current chat;
         * re-read first if [reload] and it was already open. Posts `chatOpened` tagged
         * [requestId] once the chat is drawn and has stopped moving. An error from `unsavedChat`: the chat that is
         * open can't be saved and stays open; [leaveUnsaved] opens the other one all the same.
         */
        selectCharacter: function (requestId, id, chatFile, reload, leaveUnsaved) {
            if (!context()) return;
            const file = typeof chatFile === 'string' && chatFile ? chatFile : null;
            openChat(id, file, reload === true, leaveUnsaved === true).then(function () {
                return refreshUntouchedGreeting(id, true).then(function () {
                    postChatOpened(requestId, id);
                });
            }, function (e) {
                // A newer open replaced this one: its own answer is the one the app waits for.
                if (e && e.superseded) return;
                postError('selectCharacter failed: ' + e, e && e.unsaved ? 'unsavedChat' : 'selectCharacter');
            });
        },

        /** Turns the clean theme (clean-theme.css) on or off. */
        setClean: function (enabled) {
            const isClean = enabled === true;
            const places = parts.map(function (part) { return part.chatPlace; }).find(Boolean);
            const change = function () { document.body.classList.toggle(S.cleanClass, isClean); };
            // Every message gets another size, and the browser keeps only the distance from the top.
            if (places && document.body.classList.contains(S.cleanClass) !== isClean) places.keepThrough(change);
            else change();
            if (enabled !== true) {
                parts.forEach(function (part) { if (typeof part.onFullSillyTavern === 'function') part.onFullSillyTavern(); });
            } else if (isFullSillyTavern) {
                parts.forEach(function (part) { if (typeof part.onLeftFullSillyTavern === 'function') part.onLeftFullSillyTavern(); });
            }
            isFullSillyTavern = enabled !== true;
            refreshChatDecorations();
        },

        /**
         * Adds or replaces a <style id=[id]>. [base64] is the UTF-8 stylesheet, Base64-encoded
         * so quotes, backslashes and newlines can't break the calling script.
         */
        installStyle: function (id, base64) {
            const bytes = Uint8Array.from(atob(base64), function (c) { return c.charCodeAt(0); });
            const css = new TextDecoder().decode(bytes);
            let style = document.getElementById(id);
            if (!style) {
                style = document.createElement('style');
                style.id = id;
                document.head.appendChild(style);
            }
            style.textContent = css;
        },
    }));

    // Runs in any SillyTavern page: without the app's port, post() simply does nothing.
    watchForSetup();
    waitForSillyTavern(Date.now());
})();
