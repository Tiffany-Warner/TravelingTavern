// A stand-in for SillyTavern that bridge.js runs in: a server with characters, chats and lorebooks, the page's own copies of
// them, and the functions the bridge calls, each with the behavior of SillyTavern 1.19.1 to 1.20.2 that the bridge has to deal with
// (saves that don't say they failed, a regenerate that throws the last reply away, a page that shows Send before the reply is saved).
// Nothing is real: the server is an object, the model answers with a fixed text, and time only passes in `wait`.
'use strict';
const { emptyPage, makeClock, run } = require('./page.cjs');
const { makeDom } = require('./dom.cjs');

const copy = (value) => (value === undefined ? undefined : structuredClone(value));

/** SillyTavern's event source: it tells one listener after the other, and waits for each. */
function makeEvents() {
    const listeners = {};
    const of = (name) => (listeners[name] ||= []);
    const without = (name, listener) => { listeners[name] = of(name).filter((one) => one !== listener); };
    return {
        on: (name, listener) => { of(name).push(listener); },
        removeListener: without,
        makeFirst: (name, listener) => { without(name, listener); of(name).unshift(listener); },
        makeLast: (name, listener) => { without(name, listener); of(name).push(listener); },
        async emit(name, ...args) { for (const listener of of(name).slice()) await listener(...args); },
    };
}

/** Writes [changes] into [target] key by key, as SillyTavern's merge of a card does; `__unset__` deletes a key. */
function merge(target, changes) {
    Object.entries(changes).forEach(([key, value]) => {
        if (value === '__unset__') delete target[key];
        else if (value && typeof value === 'object' && !Array.isArray(value)) merge(target[key] = target[key] && typeof target[key] === 'object' ? target[key] : {}, value);
        else target[key] = value;
    });
    return target;
}

/**
 * The server: what is saved. `down` names the paths that fail, with their status (0: no answer), `slow` those that take longer,
 * in milliseconds; `requests` is everything that was asked of it.
 */
function makeServer(clock, page) {
    const server = {
        cards: {}, chats: {}, books: {}, photos: [], deletedFiles: [], personas: { personas: {}, persona_descriptions: {} }, personaPictures: {}, down: {}, slow: {}, requests: [], observers: new Set(),
        /** The requests to [path]. */
        asked: (path) => server.requests.filter((request) => request.path === path),
        /** How often the model was asked for something. */
        get replies() { return server.asked('/api/generate').length; },
        lastPhoto: 0,
    };
    const chatFile = (body) => (body.file_name || body.chatfile).replace(/\.jsonl$/, '');
    const answers = {
        '/api/ping': () => ({}),
        '/api/generate': () => ({}),
        '/api/chats/save': (body) => { (server.chats[body.avatar_url] ||= {})[chatFile(body)] = copy(body.chat); return {}; },
        '/api/chats/get': (body) => copy((server.chats[body.avatar_url] || {})[body.file_name]) || {},
        '/api/chats/delete': (body) => { delete (server.chats[body.avatar_url] || {})[chatFile(body)]; return {}; },
        '/api/chats/recent': () => [],
        '/api/chats/export': (body) => ({ result: server.chats[body.avatar_url][body.file.replace(/\.jsonl$/, '')].map((row) => JSON.stringify(row)).join('\n') }),
        '/api/characters/chats': (body) => Object.keys(server.chats[body.avatar_url] || {}).map((name) => ({ file_id: name })),
        '/api/characters/all': () => Object.values(copy(server.cards)),
        '/api/characters/get': (body) => copy(server.cards[body.avatar_url]),
        // A name that is taken gets a number; the answer is the new card's file.
        '/api/characters/create': ({ ch_name: name, ...fields }) => {
            let avatar = `${name}.png`;
            for (let i = 1; server.cards[avatar]; i++) avatar = `${name}${i}.png`;
            server.cards[avatar] = { ...copy(fields), name, avatar, chat: `${name} - 1`, data: { name, ...copy(fields), extensions: {} } };
            return avatar;
        },
        '/api/characters/merge-attributes': (body) => { merge(server.cards[body.avatar], copy(body)); return {}; },
        '/api/characters/edit-avatar': () => ({}),
        '/thumbnail': () => ({}),
        '/api/characters/delete': (body) => {
            delete server.cards[body.avatar_url];
            if (body.delete_chats) delete server.chats[body.avatar_url];
            return {};
        },
        '/api/settings/get': () => ({ world_names: Object.keys(server.books), settings: JSON.stringify({ power_user: server.personas }) }),
        '/api/settings/save': (body) => { server.personas = copy(body.power_user); return {}; },
        '/api/avatars/upload': (body) => { server.personaPictures[body.overwrite_name] = body.avatar; return {}; },
        // A lorebook that isn't there is answered as an empty one.
        '/api/worldinfo/get': (body) => copy(server.books[body.name]) || { entries: {} },
        '/api/worldinfo/edit': (body) => { server.books[body.name] = copy(body.data); return {}; },
        '/api/worldinfo/delete': (body) => { delete server.books[body.name]; return {}; },
        '/api/images/upload': (body) => {
            const path = `user/images/${body.ch_name}/${body.filename}.${body.format}`;
            server.photos.push(path);
            return { path: '/' + path };
        },
        '/api/files/delete': (body) => { server.deletedFiles.push(body.path); return {}; },
        '/api/images/delete': (body) => { server.photos = server.photos.filter((path) => path !== body.path); return {}; },
    };

    /** A test adds the paths only it needs. */
    server.answers = answers;
    const bodyOf = (options) => (!options || !options.body ? null : options.body instanceof FormData ? Object.fromEntries(options.body) : JSON.parse(options.body));
    server.fetch = (url, options) => new Promise((resolve, reject) => {
        const path = new URL(url, page.location.href).pathname;
        const request = { path, body: bodyOf(options) };
        server.requests.push(request);
        const startTime = clock.now();
        clock.setTimeout(() => {
            let status = Object.hasOwn(server.down, path) ? server.down[path] : 200;
            if (!answers[path]) throw new Error('The stand-in server has no ' + path);
            const answer = status === 200 ? answers[path](request.body, new URL(url, page.location.href)) : null;
            if (answer === undefined) status = 404;
            server.observers.forEach((tell) => tell({ name: new URL(path, page.location.href).href, startTime, responseStatus: status }));
            if (status === 0) reject(new TypeError('Failed to fetch'));
            else resolve({ ok: status === 200, status, statusText: '', json: async () => answer, text: async () => (typeof answer === 'string' ? answer : JSON.stringify(answer)) });
        }, server.slow[path] || 10);
    });
    server.post = (path, body) => server.fetch(path, { body: JSON.stringify(body) });
    return server;
}

/** The page: SillyTavern's state, and its functions. */
function makeSillyTavern(clock, server, events, dom) {
    const chat = [];
    const cache = new Map();
    let reply = null;
    const st = {
        chat, characters: [], characterId: undefined, chatMetadata: {}, onlineStatus: 'Valid', mainApi: 'openai', menuType: 'characters', swipeState: 'none',
        isChatSaving: false, isSendPress: false, chatLoadFailed: false, streamingProcessor: null, reloadMutex: { isBusy: false },
        personas: { personas: {}, persona_descriptions: {} }, bookNames: [], globalBooks: [], charLore: [], settingsSaves: 0, saves: 0, newIds: 0, listTime: 0, usedNames: [],
        /** What the model answers, and how long it takes. */
        model: { answer: 'A new reply.', time: 5000 },
    };
    const $ = (selector) => dom.document.querySelector(selector);
    const open = () => st.characters[st.characterId];

    function draw() {
        const element = $('#chat');
        element.children.slice().forEach((child) => child.remove());
        chat.forEach((message, id) => {
            const drawn = dom.add('div.mes', element);
            drawn.setAttribute('mesid', id);
            drawn.setAttribute('is_user', message.is_user);
            dom.add('div.mes_text', dom.add('div.mes_block', drawn));
            ['mes_edit', 'mes_create_branch', 'mes_hide', 'mes_unhide'].forEach((name) => {
                dom.add('div.' + name, drawn).addEventListener('click', () => {
                    st.pressed.push(`${name} ${id}`);
                    if (name !== 'mes_hide' && name !== 'mes_unhide') return;
                    message.is_system = name === 'mes_hide';
                    saveChat();
                });
            });
        });
    }
    let delayedSave = null;
    function clear() {
        clock.clearTimeout(delayedSave);
        chat.length = 0;
        draw();
    }

    /** Neither a refused nor a failed save is thrown: SillyTavern only shows it. One that has to wait more than a second for another is dropped. */
    async function saveChat({ chatName, chatData, withMetadata } = {}) {
        for (let waited = 0; st.isChatSaving; waited += 100) {
            if (waited >= 1000) return;
            await new Promise((resolve) => clock.setTimeout(resolve, 100));
        }
        if (!open()) return;
        clock.clearTimeout(delayedSave);
        st.isChatSaving = true;
        st.saves++;
        const header = { chat_metadata: { ...st.chatMetadata, ...withMetadata } };
        const body = { avatar_url: open().avatar, file_name: chatName || open().chat, chat: [header, ...(chatData || chat)] };
        await server.post('/api/chats/save', body).catch(() => {});
        st.isChatSaving = false;
    }

    /** Reads the open chat; one that has no file yet starts with the character's greeting. */
    async function getChat() {
        const response = await server.post('/api/chats/get', { avatar_url: open().avatar, file_name: open().chat });
        const saved = await response.json();
        if (saved.length) {
            st.chatMetadata = saved[0].chat_metadata;
            chat.push(...saved.slice(1));
        } else {
            st.chatMetadata = { integrity: 'new-' + ++st.newIds };
            if (open().first_mes) chat.push({ name: open().name, is_user: false, is_system: false, mes: open().first_mes, send_date: 'new' });
            await saveChat();
        }
        draw();
        await events.emit('CHAT_CHANGED', open().chat);
    }

    async function selectCharacterById(index) {
        if (st.isChatSaving || st.isSendPress || String(index) === String(st.characterId)) return;
        clear();
        st.characterId = index;
        st.chatMetadata = {};
        await getChat();
    }
    async function openCharacterChat(file) {
        clear();
        open().chat = file;
        st.chatMetadata = {};
        await getChat();
    }
    async function reloadCurrentChat() {
        st.reloadMutex.isBusy = true;
        clear();
        await getChat();
        st.reloadMutex.isBusy = false;
    }
    async function closeCurrentChat() {
        if (st.isSendPress) return false;
        clear();
        st.characterId = undefined;
        st.chatMetadata = {};
        await events.emit('CHAT_CHANGED', undefined);
        return true;
    }
    async function doNewChat({ deleteCurrentChat = false } = {}) {
        if (!open()) return;
        const old = open().chat;
        clear();
        open().chat = `${open().name} - new ${++st.newIds}`;
        st.chatMetadata = {};
        await getChat();
        if (deleteCurrentChat && (await server.post('/api/chats/delete', { avatar_url: open().avatar, chatfile: old })).ok) await events.emit('CHAT_DELETED', old);
    }

    /** [type] as SillyTavern does it: ignored without a word while busy, and only then the last reply's text is there. */
    async function generate(type, finish) {
        if (st.isSendPress || st.onlineStatus === 'no_connection') return;
        try {
            await server.post('/api/ping', {});
        } catch (e) {
            return;
        }
        st.isSendPress = true;
        if (type === 'normal') {
            const text = $('#send_textarea').value;
            $('#send_textarea').value = '';
            if (text) {
                chat.push({ name: 'Me', is_user: true, is_system: false, mes: text, send_date: 'sent-' + ++st.newIds });
                draw();
                await saveChat();
            }
        } else if (type === 'regenerate' && chat.length && !chat[chat.length - 1].is_user) {
            chat.pop();
        }
        $('#mes_stop').style.display = 'flex';
        dom.document.body.setAttribute('data-generating', 'true');
        await events.emit('GENERATION_STARTED', type, {}, false);
        st.streamingProcessor = { isStopped: false };
        const text = await Promise.race([
            server.post('/api/generate', { type }).then(() => new Promise((done) => clock.setTimeout(() => done(st.model.answer), st.model.time))),
            new Promise((stop) => { reply = () => stop('A new'); }),
        ]);
        reply = null;
        $('#mes_stop').style.display = 'none';
        dom.document.body.removeAttribute('data-generating');
        st.isSendPress = false;
        if (type === 'impersonate') await events.emit('IMPERSONATE_READY', text);
        else {
            finish(text);
            draw();
            await events.emit('MESSAGE_RECEIVED', chat.length - 1, type);
            await saveChat();
        }
        st.streamingProcessor = null;
    }
    const addReply = (text) => chat.push({ name: open().name, is_user: false, is_system: false, mes: text, send_date: 'reply-' + ++st.newIds, swipes: [text], swipe_id: 0 });

    const swipe = {
        state: () => st.swipeState,
        async to(event, direction, { forceMesId, forceSwipeId }) {
            const message = chat[forceMesId];
            const swipes = message.swipes ||= [message.mes];
            if (forceSwipeId < swipes.length) return;
            st.swipeState = 'swiping';
            await generate('swipe', (text) => {
                swipes.push(text);
                message.mes = text;
                message.swipe_id = swipes.length - 1;
            });
            st.swipeState = 'none';
        },
    };

    /** A question in the hidden page, which nobody answers. */
    const popup = new Promise(() => {});
    const module = { get world_names() { return st.bookNames; }, get selected_world_info() { return st.globalBooks; }, get world_info() { return { charLore: st.charLore }; } };
    Object.assign(module, {
        worldInfoCache: cache,
        /** SillyTavern's own editor: it keeps a copy of the lorebook it shows, and saves that whole. */
        editor: { name: null, data: null },
        async showInEditor(name) { module.editor = { name, data: await module.loadWorldInfo(name) }; },
        changeInEditor(change) {
            change(module.editor.data);
            return module.saveWorldInfo(module.editor.name, module.editor.data, true);
        },
        async updateWorldInfoList() {
            const response = await server.post('/api/settings/get', {});
            if (response.ok) st.bookNames = (await response.json()).world_names;
        },
        async loadWorldInfo(name) {
            if (cache.has(name)) return copy(cache.get(name));
            const response = await server.post('/api/worldinfo/get', { name });
            if (!response.ok) return null;
            cache.set(name, await response.json());
            return copy(cache.get(name));
        },
        // Only a request without an answer is thrown; one the server refused looks like any other.
        async saveWorldInfo(name, data, immediately) {
            cache.set(name, data);
            if (!immediately) {
                clock.setTimeout(() => module.saveWorldInfo(name, data, true), 1000);
                return;
            }
            await server.post('/api/worldinfo/edit', { name, data });
        },
        async createNewWorldInfo(name, { interactive }) {
            if (interactive) await popup;
            if (st.bookNames.includes(name)) return false;
            await module.saveWorldInfo(name, { entries: {} }, true);
            await module.updateWorldInfoList();
            await module.showInEditor(name);
            return true;
        },
        async deleteWorldInfo(name) {
            if (!st.bookNames.includes(name)) return false;
            if (!(await server.post('/api/worldinfo/delete', { name })).ok) return false;
            cache.delete(name);
            await module.updateWorldInfoList();
            return true;
        },
        createWorldInfoEntry(name, data) {
            const uid = Object.keys(data.entries).length ? Math.max(...Object.keys(data.entries).map(Number)) + 1 : 0;
            return data.entries[uid] = { uid, key: [], comment: '', content: '', disable: false, order: 100 };
        },
        async deleteWorldInfoEntry(data, uid, { silent }) {
            if (!silent) await popup;
            if (!data.entries[uid]) return false;
            delete data.entries[uid];
            return true;
        },
        charSetAuxWorlds(name, books) {
            st.charLore = st.charLore.filter((row) => row.name !== name);
            if (books.length) st.charLore.push({ name, extraBooks: copy(books) });
        },
    });

    /** Empties the list as soon as the server answers, and fills it when the whole answer is there: [st.listTime] later. */
    async function getCharacters() {
        const response = await server.post('/api/characters/all', {});
        if (!response.ok) return;
        const open = st.characters[st.characterId];
        st.characters.splice(0);
        const cards = await response.json();
        await new Promise((resolve) => clock.setTimeout(resolve, st.listTime));
        st.characters.push(...cards);
        if (!open) return;
        st.characterId = cards.findIndex((card) => card.avatar === open.avatar);
        st.characters[st.characterId].chat = open.chat;
    }
    /** Says nothing when it fails: the page then keeps the copy it had. */
    async function getOneCharacter(avatar) {
        const response = await server.post('/api/characters/get', { avatar_url: avatar });
        if (!response.ok) return;
        const index = st.characters.findIndex((card) => card.avatar === avatar);
        if (index >= 0) st.characters[index] = await response.json();
    }

    const FIELDS = { name: 'name', description: 'description', firstMessage: 'first_mes', personality: 'personality', scenario: 'scenario', creatorNotes: 'creator_notes' };
    function cardFields(args) {
        const changes = { data: {} };
        Object.entries(FIELDS).forEach(([arg, field]) => { if (args[arg] !== undefined) changes[field] = changes.data[field] = args[arg]; });
        return changes;
    }
    /** Says nothing when it fails, except that SETTINGS_UPDATED stays away. */
    async function saveSettings() {
        const response = await server.post('/api/settings/save', { power_user: st.personas }).catch(() => null);
        if (response && response.ok) await events.emit('SETTINGS_UPDATED');
    }
    function saveSettingsDebounced() {
        st.settingsSaves++;
        clock.setTimeout(saveSettings, 1000);
    }

    /** Uploads [picture] and says nothing when that fails; SillyTavern's own picture, for a persona without one, does throw. */
    async function uploadPersonaPicture(id, picture) {
        const response = await server.post('/api/avatars/upload', { overwrite_name: id, avatar: picture || 'default' }).catch(() => null);
        if (response && response.ok) return true;
        if (!picture) throw new Error('Failed to upload avatar');
        return false;
    }

    /** SillyTavern's list of personas: a picture file without one gets an unnamed persona. */
    function listPersonas() {
        Object.keys(server.personaPictures).filter((id) => !st.personas.personas[id]).forEach((id) => {
            st.personas.personas[id] = '[Unnamed Persona]';
            st.personas.persona_descriptions[id] = { title: '', description: '', position: 0 };
        });
    }

    const commands = {
        'persona-create': { async callback({ name, title = '', description = '', avatar }) {
            const id = `${++st.newIds}-${name}.png`;
            st.personas.personas[id] = name;
            st.personas.persona_descriptions[id] = { title, description, position: 0 };
            saveSettingsDebounced();
            if (!avatar || !await uploadPersonaPicture(id, avatar)) await uploadPersonaPicture(id, null);
            listPersonas();
            return id;
        } },
        'persona-update': { async callback({ persona, name, title, description, avatar }) {
            if (name !== undefined) st.personas.personas[persona] = name;
            Object.assign(st.personas.persona_descriptions[persona], title !== undefined && { title }, description !== undefined && { description });
            if (avatar) await uploadPersonaPicture(persona, avatar);
            saveSettingsDebounced();
            listPersonas();
            return persona;
        } },
        'persona-delete': { async callback({ persona }) {
            [st.personas.personas, st.personas.persona_descriptions, server.personaPictures].forEach((all) => delete all[persona]);
            saveSettingsDebounced();
            return 'true';
        } },
        // Answers an empty text when there is no card, and doesn't say when only the picture failed.
        'char-update': { async callback(args) {
            const response = await server.post('/api/characters/merge-attributes', { ...cardFields(args), avatar: args.char }).catch(() => null);
            if (!response || !response.ok) return '';
            if (args.avatar) await server.post('/api/characters/edit-avatar', {}).catch(() => {});
            await getOneCharacter(args.char);
            return args.char;
        } },
    };

    const script = {
        get isChatSaving() { return st.isChatSaving; }, get is_send_press() { return st.isSendPress; },
        get chatLoadFailed() { return st.chatLoadFailed; }, get streamingProcessor() { return st.streamingProcessor; }, reloadChatMutex: st.reloadMutex,
        doNewChat, closeCurrentChat, saveSettings,
        select_selected_character: (index) => { st.pressed.push('editor ' + index); },
        setCharacterName: (name) => { st.usedNames.push(name); },
        async deleteCharacterChatByName(index, file) {
            if ((await server.post('/api/chats/delete', { avatar_url: st.characters[index].avatar, chatfile: file })).ok) await events.emit('CHAT_DELETED', file);
        },
        async deleteCharacter(avatar, { deleteChats }) {
            if (!await closeCurrentChat()) return false;
            const response = await server.post('/api/characters/delete', { avatar_url: avatar, delete_chats: deleteChats });
            await getCharacters();
            return response.ok;
        },
    };

    Object.assign(st, {
        pressed: [], startPages: [], draw, clear, saveChat, module, commands, extensionSettings: {},
        modules: {
            '/script.js': script, '/scripts/world-info.js': module,
            '/scripts/utils.js': { getSanitizedFilename: async (name) => name.replace(/[/:*?"<>|]/g, ''), equalsIgnoreCaseAndAccents: (a, b) => a.toLowerCase() === b.toLowerCase() },
            '/scripts/extensions.js': { findExtension: () => null },
            '/scripts/personas.js': { user_avatar: 'me.png' },
            '/scripts/welcome-screen.js': { openWelcomeScreen: async ({ force }) => { st.startPages.push({ force, files: Object.values(server.chats).flatMap(Object.keys) }); } },
            '/scripts/i18n.js': { translate: (text) => text },
            '/scripts/secrets.js': { SECRET_KEYS: {}, secret_state: {} },
            '/scripts/extensions/regex/engine.js': { getRegexedString: (text) => text, regex_placement: { AI_OUTPUT: 2 } },
            '/scripts/RossAscends-mods.js': { getMessageTimeStamp: () => 'greeted' },
        },
        press: {
            send: () => generate('normal', addReply),
            regenerate: () => generate('regenerate', addReply),
            continue: () => generate('continue', (text) => { chat[chat.length - 1].mes += text; }),
            impersonate: () => generate('impersonate'),
        },
        /** SillyTavern's context: a snapshot, so the bridge has to ask for a new one after each wait. */
        context: () => ({
            eventSource: events, event_types: new Proxy({}, { get: (_, name) => name }),
            characters: st.characters, characterId: st.characterId, chat, chatMetadata: st.chatMetadata, groupId: null, name2: open() ? open().name : '',
            onlineStatus: st.onlineStatus, mainApi: st.mainApi, menuType: st.menuType, swipe, extensionSettings: st.extensionSettings, powerUserSettings: st.personas,
            constants: { unset: '__unset__' }, SlashCommandParser: { commands },
            getThumbnailUrl: (type, file) => `/thumbnail?type=${type}&file=${file}`,
            getRequestHeaders: () => ({}), getCurrentChatId: () => (open() ? open().chat : undefined),
            getCharacters, getOneCharacter, selectCharacterById, openCharacterChat, reloadCurrentChat, saveChat, saveMetadata: () => saveChat(),
            clearChat: async () => { $('#chat').children.slice().forEach((child) => child.remove()); }, printMessages: async () => draw(),
            saveSettingsDebounced, reloadWorldInfoEditor: (name) => { if (module.editor.name === name) module.showInEditor(name); },
            stopGeneration: () => { if (reply) reply(); },
            async deleteMessage(id) {
                chat.splice(id, 1);
                draw();
                clock.clearTimeout(delayedSave);
                delayedSave = clock.setTimeout(saveChat, 1000);
                await events.emit('MESSAGE_DELETED', chat.length);
            },
            getChatCompletionModel: () => '',
            // A model that thinks first (`thinks`: with how many tokens) has none left for its answer, and SillyTavern throws for an empty one.
            async generateRaw({ responseLength }) {
                await server.post('/api/generate', { type: 'raw' });
                const text = responseLength > (st.model.thinks || 0) ? st.model.answer.trim() : '';
                if (!text) throw new Error(st.model.emptyIsError ? 'Google AI Studio Candidate text empty' : 'No message generated');
                return text;
            },
            // The same shape as SillyTavern's: a card's entries, by their ids.
            convertCharacterBook: (book) => ({ entries: Object.fromEntries(book.entries.map((entry) => [entry.id, { uid: entry.id, key: entry.keys, content: entry.content }])) }),
        }),
    });
    return st;
}

/** Two characters with chats that were written in: Kai with two, Harbor with one. */
function twoCharacters(server) {
    const card = (name) => {
        const fields = { name, description: `${name} is a sailor.`, first_mes: `I'm ${name}.` };
        return { ...fields, avatar: `${name}.png`, chat: `${name} - 1`, data: { ...fields, extensions: {} }, json_data: '{"spec":"chara_card_v2"}' };
    };
    const chatOf = (integrity, name) => [
        { chat_metadata: { integrity, tainted: true } },
        { name, is_user: false, is_system: false, mes: `I'm ${name}.`, send_date: '1' },
        { name: 'Me', is_user: true, is_system: false, mes: 'Where are we?', send_date: '2' },
        { name, is_user: false, is_system: false, mes: 'At sea.', send_date: '3', swipes: ['On land.', 'At sea.'], swipe_id: 1 },
    ];
    server.cards = { 'Kai.png': card('Kai'), 'Harbor.png': card('Harbor') };
    server.chats = { 'Kai.png': { 'Kai - 1': chatOf('k1', 'Kai'), 'Kai - 2': chatOf('k2', 'Kai') }, 'Harbor.png': { 'Harbor - 1': chatOf('h1', 'Harbor') } };
}

/**
 * A page with SillyTavern and the bridge in it. The server has [twoCharacters], and what [setUp] adds; [parts] join the bridge as the other page scripts do, and
 * [scripts] are such page scripts themselves, by name. [session]: the page's sessionStorage, which a second page gets again after a reload.
 *
 * What it gives a test: `call` a command of the app, let time `wait`, read what the app was `posted` or the `result` of one request,
 * and look into the page (`st`) and the `server`.
 */
async function openSillyTavern({ setUp, parts, scripts = [], session = new Map() } = {}) {
    const page = emptyPage();
    const clock = makeClock();
    const dom = makeDom();
    const events = makeEvents();
    const server = makeServer(clock, page);
    ['div#sheld', 'div#mes_stop', 'textarea#send_textarea', 'select#world_info', 'button#api_button_openai'].forEach((selector) => dom.add(selector));
    dom.add('div#chat', dom.document.querySelector('#sheld'));
    dom.document.querySelector('#mes_stop').style.display = 'none';
    const st = makeSillyTavern(clock, server, events, dom);
    [['#send_but', 'send'], ['#option_regenerate', 'regenerate'], ['#option_continue', 'continue'], ['#option_impersonate', 'impersonate']].forEach(([selector, name]) => {
        dom.add('div' + selector).addEventListener('click', () => { st.pressed.push(name); st.press[name](); });
    });
    twoCharacters(server);
    if (setUp) setUp(server, st);
    st.characters.push(...Object.values(copy(server.cards)));
    st.bookNames = Object.keys(server.books);
    Object.assign(st.personas, copy(server.personas));

    Object.assign(page, {
        ...dom, fetch: server.fetch, performance: { now: clock.now },
        setTimeout: clock.setTimeout, clearTimeout: clock.clearTimeout, requestAnimationFrame: (draw) => clock.setTimeout(draw, 16),
        PerformanceObserver: class {
            constructor(tell) { this.tell = (entry) => tell({ getEntries: () => [entry] }); }
            observe() { server.observers.add(this.tell); }
            disconnect() { server.observers.delete(this.tell); }
        },
        importModule: async (url) => {
            const module = st.modules[new URL(url).pathname];
            if (!module) throw new Error('The stand-in has no module ' + url);
            return module;
        },
        jQuery: (target) => {
            const found = typeof target === 'string' ? dom.document.querySelectorAll(target) : [target];
            return { trigger: () => found.forEach((element) => element.click()), toggleClass: (name, on) => found.forEach((element) => element.classList.toggle(name, on)) };
        },
        sessionStorage: { getItem: (key) => session.get(key) ?? null, setItem: (key, value) => { session.set(key, value); }, removeItem: (key) => { session.delete(key); } },
        SillyTavern: { getContext: st.context },
        __ttBridgeParts: parts || [],
    });
    run(page, 'st-selectors.js');
    run(page, 'app-prompts.js');
    scripts.forEach((name) => run(page, name));
    run(page, 'bridge.js');
    await events.emit('APP_READY');
    await clock.advance(100);

    let lastRequest = 0;
    const posted = (type) => page.posted.filter((message) => message.type === type);
    return {
        page, st, server, events, dom, wait: clock.advance, posted,
        bridge: page.__ttBridge,
        errors: () => posted('error').map((message) => message.message),
        /** Runs the app's command [name], which takes a request id first; returns that id. */
        call(name, ...args) {
            const id = 'r' + ++lastRequest;
            page.__ttBridge[name](id, ...args);
            return id;
        },
        /** What the bridge answered to request [id], or undefined while it hasn't. */
        result(id) {
            const answers = page.posted.filter((message) => message.requestId === id);
            if (answers.length > 1) throw new Error('Answered twice: ' + JSON.stringify(answers));
            if (!answers.length) return undefined;
            const { v, type, requestId, ...rest } = answers[0];
            return rest;
        },
        /** [call], and what it answered after [ms]. */
        async ask(name, args, ms = 1000) {
            const id = this.call(name, ...args);
            await clock.advance(ms);
            return this.result(id);
        },
        /** Opens [id]'s chat as the app does. */
        async open(id, file) {
            this.call('selectCharacter', id, file || null, false);
            await clock.advance(3000);
        },
    };
}

module.exports = { openSillyTavern };
