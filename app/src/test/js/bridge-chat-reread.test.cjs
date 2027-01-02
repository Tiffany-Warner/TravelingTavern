// Nothing may save the open chat while it is being read again, or loading for the first time: the save would replace the whole file.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const vm = require('node:vm');
const { emptyElement, makeClock, run } = require('./page.cjs');

const messages = () => [{ is_user: false, mes: 'hello', send_date: 'd0' }, { is_user: true, mes: 'hi', send_date: 'd1' }];

function setUp() {
    const c = makeClock();
    const t = { c, posted: [], calls: [], kit: null };
    const observers = [];
    const requests = new Set();
    const listeners = {};
    const stop = emptyElement(); stop.style.display = 'none';
    const body = emptyElement();
    const textarea = emptyElement();
    const button = emptyElement();
    const taps = [];
    const presses = [];
    const box = emptyElement({ addEventListener(type, fn) { if (type === 'click') taps.push(fn); if (/^(pointer|touch|mouse)/.test(type)) presses.push(fn); } });
    t.tapChat = () => taps.forEach((fn) => fn({ target: null }));
    t.pressChat = () => presses.forEach((fn) => fn({ target: null }));
    t.edit = (open) => { t.editing = open; observers.filter((o) => o.el === body).forEach((o) => o.fn([])); };
    const element = emptyElement({ querySelector: () => button });
    const call = (name) => (...args) => { t.calls.push(name); return t.on && t.on[name] ? t.on[name](...args) : Promise.resolve(true); };
    // SillyTavern's own mutex: a second re-read while one runs returns at once.
    const mutex = { isBusy: false };
    const script = t.script = {
        isChatSaving: false, is_send_press: false, streamingProcessor: null, reloadChatMutex: mutex,
        doNewChat: call('doNewChat'), closeCurrentChat: call('closeCurrentChat'), deleteCharacter: call('deleteCharacter'), deleteCharacterChatByName: call('deleteCharacterChatByName'),
    };
    const world = { world_names: ['Book'], getWorldInfoSettings: () => ({}) };
    const personas = { setUserAvatar: call('selectPersona'), setPersonaLockState: call('lockPersona'), user_avatar: 'p.png' };
    t.modules = { '/script.js': script, '/scripts/world-info.js': world, '/scripts/personas.js': personas };
    const base = t.ctx = {
        characters: [{ avatar: 'Ada.png', name: 'Ada' }, { avatar: 'Bo.png', name: 'Bo' }],
        characterId: '0', chat: messages(), chatMetadata: { integrity: 'loaded' }, onlineStatus: 'Valid', groupId: null,
        powerUserSettings: { personas: { 'p.png': 'P' }, persona_descriptions: {} },
        SlashCommandParser: { commands: { 'persona-delete': { callback: () => { t.calls.push('deletePersona'); return 'true'; } } } },
        eventSource: {
            on(name, fn) { (listeners[name] = listeners[name] || []).push(fn); },
            removeListener(name, fn) { listeners[name] = (listeners[name] || []).filter((f) => f !== fn); },
            makeFirst(name, fn) { listeners[name] = [fn, ...(listeners[name] || []).filter((f) => f !== fn)]; },
            makeLast(name, fn) { listeners[name] = [...(listeners[name] || []).filter((f) => f !== fn), fn]; },
            async emit(name, ...args) { for (const fn of listeners[name] || []) await fn(...args); },
        },
        event_types: new Proxy({}, { get: (_, k) => String(k) }),
        swipe: { state: () => 'none', to: () => { t.calls.push('swipe'); return Promise.resolve(); } },
        getCurrentChatId: () => 'chat', getRequestHeaders: () => ({}), stopGeneration() {},
        saveMetadata: call('saveMetadata'), deleteMessage: call('deleteMessage'), saveChat: call('saveChat'),
        openCharacterChat: call('openCharacterChat'),
        selectCharacterById(index) { t.calls.push('select'); base.characterId = String(index); c.setTimeout(() => base.eventSource.emit('CHAT_CHANGED'), 0); return Promise.resolve(); },
        // A re-read: the chat empties a moment after its start (SillyTavern stores its prompts first) and fills when the server answers (t.answer()).
        async reloadCurrentChat() {
            if (mutex.isBusy) return;
            mutex.isBusy = true;
            t.calls.push('reread');
            await new Promise((r) => c.setTimeout(r, 5));
            base.chat.length = 0;
            await new Promise((r) => { t.answer = () => { base.chatMetadata = { ...base.chatMetadata }; base.chat.push(...messages()); r(); }; });
            await base.eventSource.emit('CHAT_CHANGED');
            mutex.isBusy = false;
        },
    };
    const ctx = new Proxy(base, { get: (o, k) => (k in o ? o[k] : () => undefined) });
    const document = emptyElement({
        body, head: emptyElement(), documentElement: emptyElement(),
        querySelector(sel) {
            if (sel === '#mes_stop') return stop;
            if (sel === '#send_textarea') return textarea;
            if (sel === '#chat') return box;
            if (sel === '#curEditTextarea') return t.editing ? textarea : null;
            return /mesid=/.test(sel) ? element : null;
        },
        getElementById() { return null; }, createElement() { return emptyElement(); },
    });
    const jQuery = (sel) => ({ trigger() { t.calls.push('click ' + (typeof sel === 'string' ? sel : 'button')); }, on() {}, toggleClass() {} });
    const sandbox = {
        document, console, setTimeout: c.setTimeout, clearTimeout: c.clearTimeout, setInterval: () => 0, clearInterval() {},
        performance: { now: c.now }, Date: { now: c.now }, location: { href: 'http://192.0.2.1:8000/' },
        URL, Promise, JSON, Object, Array, String, Number, Error, Math, Event: class {}, Uint8Array, TextDecoder,
        MutationObserver: class { constructor(fn) { this.fn = fn; observers.push(this); } observe(el) { this.el = el; } disconnect() {} },
        PerformanceObserver: class { constructor(fn) { this.fn = fn; } observe() { requests.add(this); } disconnect() { requests.delete(this); } },
        fetch: () => Promise.resolve({ ok: false, status: 500, json: () => Promise.resolve([]) }),
        getComputedStyle: () => ({ getPropertyValue: () => '' }), requestAnimationFrame: (fn) => c.setTimeout(fn, 16),
        importModule: async (url) => t.modules[new URL(url).pathname] || {},
        SillyTavern: { getContext: () => ctx }, TravelingTavern: { postMessage: (m) => t.posted.push(JSON.parse(m)) }, __jq: jQuery,
    };
    sandbox.globalThis = sandbox;
    const context = vm.createContext(sandbox);
    vm.runInContext('window = globalThis; window.addEventListener = function(){}; window.removeEventListener = function(){}; window.innerHeight = 800; window.innerWidth = 400; window.getSelection = function(){ return null; }; window.jQuery = __jq;', context);
    run(context, 'st-selectors.js');
    context.window.__ttBridgeParts = [(kit) => { t.kit = kit; return { actions: {}, isPicture: (m) => !!m?.isPic, busy: () => !!t.partBusy, busyWith: 'picture', onChange: (next) => { t.partOver = next; }, writesChat: () => Promise.resolve(!!t.partWrites), beforeDelete: (id) => { t.calls.push('before ' + id); return t.noStep ? null : async () => { t.calls.push('after'); }; } }; }];
    run(context, 'bridge.js');
    return Object.assign(t, {
        base, textarea, bridge: () => context.window.__ttBridge,
        /** A request of the page that started [ago] ms ago is over. */
        request(path, responseStatus, ago = 0) { [...requests].forEach((o) => o.fn({ getEntries: () => [{ name: 'http://192.0.2.1:8000' + path, startTime: c.now() - ago, responseStatus }] })); },
        setStop(shown) { stop.style.display = shown ? 'flex' : 'none'; observers.filter((o) => o.el === stop).forEach((o) => o.fn([])); },
        result: (id) => { const m = t.posted.find((x) => x.requestId === id); return m ? (m.ok ? 'ok' : m.error) : null; },
        stuck: () => t.posted.filter((m) => m.type === 'pageStuck').map((m) => m.cause),
        count: (name) => t.calls.filter((x) => x === name).length,
    });
}

async function boot() {
    const t = setUp();
    await t.c.advance(3000);
    t.posted.length = 0; t.calls.length = 0;
    return t;
}

/** The app came back: the chat is being read again and is empty. */
async function rereading() {
    const t = await boot();
    t.bridge().reloadChat(false);
    await t.c.advance(100);
    assert.equal(t.count('reread'), 1);
    assert.equal(t.base.chat.length, 0);
    t.calls.length = 0;
    return t;
}

const ACTIONS = {
    'a message': (b, id) => b.sendMessage(id, 'hi', 'Ada.png'),
    'a command': (b, id) => b.sendMessage(id, '/hide 0', 'Ada.png'),
    'Regenerate on the snackbar': (b, id) => b.regenerateReply(id, 'Ada.png'),
    Regenerate: (b, id) => b.messageAction(id, 1, 'd1', 'regenerate', 'Ada.png'),
    Continue: (b, id) => b.messageAction(id, 1, 'd1', 'continue', 'Ada.png'),
    Edit: (b, id) => b.messageAction(id, 1, 'd1', 'edit', 'Ada.png'),
    Branch: (b, id) => b.messageAction(id, 1, 'd1', 'branch', 'Ada.png'),
    Hide: (b, id) => b.messageAction(id, 1, 'd1', 'hide', 'Ada.png'),
    Show: (b, id) => b.messageAction(id, 1, 'd1', 'show', 'Ada.png'),
    Delete: (b, id) => b.messageAction(id, 1, 'd1', 'delete', 'Ada.png'),
    'Write for me': (b, id) => b.impersonate(id),
    'Start new chat': (b, id) => b.newChat(id, false, 'Ada.png'),
    'Restart chat': (b, id) => b.newChat(id, true, 'Ada.png'),
    'Delete chat': (b, id) => b.deleteChat(id, 'Ada.png', 'chat'),
    'Delete character': (b, id) => b.deleteCharacter(id, 'Ada.png'),
    "the chat's lorebook": (b, id) => b.setChatLorebook(id, 'Ada.png', 'chat', 'Book'),
};

for (const [name, run] of Object.entries(ACTIONS)) {
    test(name + ': refused as loading and untouched while the chat is read again, goes through right after', async () => {
        const t = await rereading();
        t.textarea.value = 'draft';
        run(t.bridge(), 'a');
        await t.c.advance(200);
        assert.equal(t.result('a'), 'loading');
        assert.deepEqual(t.calls, []);
        assert.equal(t.textarea.value, 'draft');
        assert.deepEqual(t.base.chatMetadata, { integrity: 'loaded' });
        t.answer();
        await t.c.advance(20);
        assert.deepEqual(t.calls, [], 'nothing runs by itself later');
        run(t.bridge(), 'b');
        await t.c.advance(50);
        assert.ok(t.calls.length > 0, 'it runs');
        assert.notEqual(t.result('b'), 'loading');
    });
}

test('Send and opening a chat answer loading while SillyTavern re-reads a chat or loads one for the first time', async () => {
    const own = await boot();
    own.base.reloadCurrentChat();
    assert.equal(own.base.chat.length, 2, 'not emptied yet');
    own.bridge().sendMessage('a', 'hi', 'Ada.png');
    own.bridge().selectCharacter('s', 'Bo.png', null, false);
    await own.c.advance(300);
    assert.equal(own.base.chat.length, 0);
    own.bridge().sendMessage('b', 'hi', 'Ada.png');
    assert.deepEqual([own.result('a'), own.result('b'), own.count('select')], ['loading', 'loading', 0]);
    own.answer(); await own.c.advance(300);
    own.bridge().sendMessage('c', 'hi', 'Bo.png');
    assert.deepEqual([own.result('c'), own.count('select')], ['ok', 1]);
    const first = await boot();
    first.base.chat.length = 0; first.base.chatMetadata = {};
    first.bridge().sendMessage('a', 'hi', 'Ada.png');
    first.bridge().setChatLorebook('b', 'Ada.png', 'chat', 'Book');
    await first.c.advance(10);
    assert.deepEqual([first.result('a'), first.result('b')], ['loading', 'loading']);
    assert.deepEqual(first.calls, []);
});

test('a loaded chat without messages (no greeting) still takes a message', async () => {
    const t = await boot();
    t.base.chat.length = 0;
    t.bridge().sendMessage('a', 'hi', 'Ada.png');
    assert.equal(t.result('a'), 'ok');
});

test("a message for another character's chat answers stale instead of busy, and Copy still works", async () => {
    const t = await rereading();
    t.bridge().sendMessage('a', 'hi', 'Bo.png');
    t.bridge().messageAction('b', 1, 'd1', 'copy', 'Ada.png');
    assert.deepEqual([t.result('a'), t.result('b')], ['stale', 'loading']);
    t.answer(); await t.c.advance(10);
    t.bridge().messageAction('c', 1, 'd1', 'copy', 'Ada.png');
    await t.c.advance(10);
    assert.equal(t.result('c'), 'ok');
});

test("a chat's lorebook isn't written when a re-read starts while the code for it loads", async () => {
    const t = await boot();
    let load;
    t.modules['/scripts/world-info.js'] = new Promise((r) => { load = r; });
    t.bridge().setChatLorebook('a', 'Ada.png', 'chat', 'Book');
    await t.c.advance(10);
    t.base.reloadCurrentChat();
    load({ world_names: ['Book'] });
    await t.c.advance(10);
    assert.equal(t.result('a'), 'loading');
    assert.deepEqual(t.base.chatMetadata, { integrity: 'loaded' });
});

test("a picked persona is locked to the chat once it has loaded, and never later when it didn't load in time", async () => {
    const t = await rereading();
    t.bridge().selectPersona('a', 'p.png', true);
    t.bridge().deletePersona('b', 'p.png');
    await t.c.advance(6000);
    assert.deepEqual(t.calls, []);
    t.answer(); await t.c.advance(300);
    assert.deepEqual([t.result('a'), t.result('b')], ['ok', 'ok']);
    assert.deepEqual([...t.calls].sort(), ['deletePersona', 'lockPersona', 'selectPersona']);
    const hung = await rereading();
    hung.bridge().selectPersona('a', 'p.png', true);
    await hung.c.advance(16000);
    assert.equal(hung.result('a'), 'failed');
    hung.answer(); await hung.c.advance(5000);
    assert.deepEqual(hung.calls, []);
});

test('another chat opens only after a running re-read, whose messages would otherwise land in it', async () => {
    const t = await rereading();
    t.bridge().selectCharacter('a', 'Bo.png', null, false);
    await t.c.advance(6000);
    assert.equal(t.count('select'), 0);
    t.answer(); await t.c.advance(300);
    assert.equal(t.count('select'), 1);
    const hung = await rereading();
    hung.bridge().selectCharacter('a', 'Bo.png', null, false);
    await hung.c.advance(60000);
    assert.equal(hung.count('select'), 0);
});

test('a re-read waits for a save that is running or about to start', async () => {
    const t = await boot();
    t.bridge().messageAction('a', 1, 'd1', 'delete', 'Ada.png');
    t.bridge().reloadChat(false);
    await t.c.advance(100);
    t.script.isChatSaving = true;
    await t.c.advance(8000);
    assert.equal(t.count('reread'), 0, 'the file still has the old chat');
    t.script.isChatSaving = false;
    t.request('/api/chats/save', 200, 8000);
    await t.c.advance(200);
    assert.equal(t.count('reread'), 1);
    const hung = await boot();
    hung.script.isChatSaving = true;
    hung.bridge().reloadChat(false);
    await hung.c.advance(59000); assert.equal(hung.count('reread'), 0);
    await hung.c.advance(2000); assert.equal(hung.count('reread'), 1, 'not for good');
});

test('a re-read never comes between Send and its Stop, however slow the check of the server', async () => {
    const t = await boot();
    t.bridge().sendMessage('a', 'hi', 'Ada.png');
    t.bridge().reloadChat(false);
    await t.c.advance(9000);
    assert.equal(t.count('reread'), 0);
    t.textarea.value = ''; t.setStop(true); await t.c.advance(30000);
    assert.equal(t.count('reread'), 0);
    t.setStop(false); await t.c.advance(300);
    assert.equal(t.count('reread'), 1);
    const failed = await boot();
    failed.bridge().sendMessage('a', 'hi', 'Ada.png');
    failed.bridge().reloadChat(false);
    await failed.c.advance(3000); assert.equal(failed.count('reread'), 0);
    failed.request('/api/ping', 500, 2000); await failed.c.advance(300);
    assert.equal(failed.count('reread'), 1, 'a send that failed there does not hold it');
});

/** A reply that ended, whose save has started and doesn't answer. */
async function replyWithSlowSave() {
    const t = await boot();
    t.setStop(true); await t.c.advance(1000); t.script.isChatSaving = true; t.setStop(false);
    await t.c.advance(10000);
    return t;
}

test("when SillyTavern has given up on saving a reply, the chat isn't read again until that save ends", async () => {
    const t = await replyWithSlowSave();
    t.bridge().reloadChat(false);
    await t.c.advance(50000); t.script.isChatSaving = false; await t.c.advance(30000);
    assert.equal(t.count('reread'), 0);
    t.bridge().reloadChat(false); await t.c.advance(5000);
    assert.equal(t.count('reread'), 0, 'nor on the next return');
    assert.equal(t.base.chat.length, 2);
    t.request('/api/chats/save', 200, 90000);
    t.bridge().reloadChat(false); await t.c.advance(300);
    assert.equal(t.count('reread'), 1);
});

test("without streaming, the chat isn't read again until the reply's save ends, nor after it failed", async () => {
    const t = await boot();
    t.setStop(true); await t.c.advance(1000); t.script.isChatSaving = true; await t.c.advance(9000);
    t.bridge().reloadChat(false);
    await t.c.advance(51000); t.script.isChatSaving = false; await t.c.advance(100); t.setStop(false); await t.c.advance(20000);
    assert.equal(t.count('reread'), 0);
    t.request('/api/chats/save', 0, 79000); await t.c.advance(400000);
    t.bridge().reloadChat(false); await t.c.advance(3000);
    assert.equal(t.count('reread'), 0, 'the page has the only copy');
    // The next save has everything.
    t.request('/api/chats/save', 200, 100);
    t.bridge().reloadChat(false); await t.c.advance(300);
    assert.equal(t.count('reread'), 1);
});

test('a save that fails at once keeps the chat until one works', async () => {
    const t = await boot();
    await t.c.advance(1000); t.request('/api/chats/save', 500, 100);
    t.bridge().reloadChat(false); await t.c.advance(3000);
    assert.equal(t.count('reread'), 0);
    t.request('/api/chats/save', 200, 100);
    t.bridge().reloadChat(false); await t.c.advance(3000);
    assert.equal(t.count('reread'), 1);
});

test("when a compressed save is refused with 415, the chat isn't read again until the plain save worked", async () => {
    const t = await boot();
    await t.c.advance(1000); t.request('/api/chats/save', 415, 100);
    t.bridge().reloadChat(false); await t.c.advance(1000);
    assert.equal(t.count('reread'), 0);
    t.request('/api/chats/save', 200, 900);
    t.bridge().reloadChat(false); await t.c.advance(3000);
    assert.equal(t.count('reread'), 1);
});

test('an older save that ends says nothing about the one after it', async () => {
    const t = await boot();
    await t.c.advance(5000); t.setStop(true); await t.c.advance(2000); t.script.isChatSaving = true; await t.c.advance(600);
    t.request('/api/chats/save', 200, 6000); t.script.isChatSaving = false; t.setStop(false); await t.c.advance(3000);
    t.bridge().reloadChat(false); await t.c.advance(3000);
    assert.equal(t.count('reread'), 0);
});

test("the chat isn't read again while SillyTavern hasn't taken a message yet, however slow the server is", async () => {
    const t = await boot();
    t.bridge().sendMessage('a', 'hi', 'Ada.png'); t.bridge().reloadChat(false);
    await t.c.advance(200000);
    assert.equal(t.count('reread'), 0);
    assert.equal(t.base.chat.length, 2);
});

test('an unfinished save holds back a re-read for five minutes at most, and only in its own chat', async () => {
    const t = await replyWithSlowSave();
    t.script.isChatSaving = false; await t.c.advance(300000);
    t.bridge().reloadChat(false); await t.c.advance(300);
    assert.equal(t.count('reread'), 1);
    const other = await replyWithSlowSave();
    other.script.isChatSaving = false; other.base.characterId = '1'; other.bridge().reloadChat(false); await other.c.advance(2000);
    assert.equal(other.count('reread'), 1);
    // Opened again, the chat comes from the server.
    const back = await replyWithSlowSave();
    back.script.isChatSaving = false; await back.base.eventSource.emit('CHAT_CHANGED'); await back.c.advance(2000);
    back.bridge().reloadChat(false); await back.c.advance(2000);
    assert.equal(back.count('reread'), 1);
});

test('without a save the re-read starts at once, and a second one joins it', async () => {
    const t = await boot();
    t.bridge().reloadChat(false); t.bridge().reloadChat(true);
    await t.c.advance(0);
    assert.equal(t.count('reread'), 1);
    await t.c.advance(10); t.answer(); await t.c.advance(100);
    assert.equal(t.count('reread'), 1);
});

test("coming back while the chat still loads doesn't read it twice, but a chat that never arrives is read again", async () => {
    const t = await boot();
    t.base.chat.length = 0; t.base.chatMetadata = {};
    t.bridge().reloadChat(false);
    await t.c.advance(3000);
    t.base.chat.push(...messages()); t.base.chatMetadata = { integrity: 'x' };
    await t.c.advance(3000);
    assert.equal(t.count('reread'), 0);
    const hung = await boot();
    hung.base.chat.length = 0; hung.base.chatMetadata = {};
    hung.bridge().reloadChat(false);
    await hung.c.advance(16000);
    assert.equal(hung.count('reread'), 1);
});

test('a re-read that never ends offers Refresh after 30 s, once, and takes it back when it ends', async () => {
    const t = await rereading();
    await t.c.advance(29000); assert.deepEqual(t.stuck(), []);
    await t.c.advance(1500); assert.deepEqual(t.stuck(), ['chat']);
    await t.c.advance(60000); assert.deepEqual(t.stuck(), ['chat']);
    t.answer(); await t.c.advance(1500);
    assert.deepEqual(t.stuck(), ['chat', null]);
    t.bridge().sendMessage('a', 'hi', 'Ada.png');
    assert.equal(t.result('a'), 'ok');
    const quick = await rereading();
    await quick.c.advance(6000); quick.answer(); await quick.c.advance(60000);
    assert.deepEqual(quick.stuck(), []);
});

// An extension that takes [ms] to handle CHAT_CHANGED.
const slowListener = (t, ms) => t.base.eventSource.on('CHAT_CHANGED', () => new Promise((r) => t.c.setTimeout(r, ms)));

test('Send works as soon as the messages are back, however slowly another extension reacts', async () => {
    const t = await boot();
    slowListener(t, 60000);
    t.bridge().reloadChat(false); await t.c.advance(100);
    t.answer(); await t.c.advance(10);
    t.bridge().sendMessage('a', 'hi', 'Ada.png');
    assert.equal(t.result('a'), 'ok');
    await t.c.advance(40000);
    assert.deepEqual(t.stuck(), []);
});

test('Send answers loading from the moment a re-read is asked for, even before SillyTavern empties the chat', async () => {
    const t = await boot();
    t.base.reloadCurrentChat = () => new Promise(() => {});
    t.bridge().reloadChat(false); await t.c.advance(0);
    assert.equal(t.base.chat.length, 2);
    t.bridge().sendMessage('a', 'hi', 'Ada.png');
    assert.equal(t.result('a'), 'loading');
});

test('a chat the page opened itself (the lease) is announced to everyone before another one opens', async () => {
    const t = await boot();
    slowListener(t, 700);
    t.bridge(); t.base.eventSource.emit('APP_READY'); await t.c.advance(10);
    t.base.chatMetadata = {}; t.base.chat.length = 0;
    t.bridge().selectCharacter('a', 'Bo.png', null, false);
    await t.c.advance(500);
    t.base.chatMetadata = { integrity: 'new' }; t.base.chat.push(...messages());
    await t.c.advance(400);
    assert.equal(t.count('select'), 0, 'there, not announced yet');
    t.base.eventSource.emit('CHAT_CHANGED');
    await t.c.advance(600);
    assert.equal(t.count('select'), 0, 'being announced');
    await t.c.advance(300);
    assert.equal(t.count('select'), 1);
});

test('an extension that never finishes reacting delays the next chat by 5 seconds only', async () => {
    const t = await boot();
    slowListener(t, 1e9);
    t.base.eventSource.emit('APP_READY'); await t.c.advance(10);
    t.base.eventSource.emit('CHAT_CHANGED');
    t.bridge().selectCharacter('a', 'Bo.png', null, false);
    await t.c.advance(4500); assert.equal(t.count('select'), 0);
    await t.c.advance(1000); assert.equal(t.count('select'), 1);
});

test('a re-read waits for a persona change that takes long, and a moment after a tap in the messages', async () => {
    const t = await boot();
    t.on = { selectPersona: () => new Promise((r) => t.c.setTimeout(r, 4000)) };
    t.bridge().selectPersona('a', 'p.png', true); await t.c.advance(10);
    t.bridge().reloadChat(false);
    await t.c.advance(4500);
    assert.deepEqual([t.count('lockPersona'), t.count('reread')], [1, 0]);
    await t.c.advance(1500); assert.equal(t.count('reread'), 1);
    const tapped = await boot();
    tapped.tapChat(); tapped.bridge().reloadChat(false);
    await tapped.c.advance(1000); assert.equal(tapped.count('reread'), 0);
    await tapped.c.advance(400); assert.equal(tapped.count('reread'), 1);
});

test('a re-read waits while a memory is being made or saved, and a second longer', async () => {
    const t = await boot();
    t.partWrites = true;
    t.bridge().reloadChat(false);
    await t.c.advance(240000); assert.equal(t.count('reread'), 0);
    t.partWrites = false;
    await t.c.advance(1000); assert.equal(t.count('reread'), 0, 'its last save is delayed by a second');
    await t.c.advance(1500); assert.equal(t.count('reread'), 1);
    const hung = await boot();
    hung.partWrites = true; hung.bridge().reloadChat(false);
    await hung.c.advance(603000); assert.equal(hung.count('reread'), 1, 'not for good');
});

test('a re-read also waits for a memory that starts just as the reply ends', async () => {
    const t = await boot();
    t.setStop(true); t.base.eventSource.emit('GENERATION_STARTED');
    t.bridge().reloadChat(false);
    await t.c.advance(5000); assert.equal(t.count('reread'), 0);
    t.partWrites = true; t.setStop(false); t.base.eventSource.emit('GENERATION_ENDED');
    await t.c.advance(60000); assert.equal(t.count('reread'), 0, 'the memory is still being made');
    t.partWrites = false;
    await t.c.advance(3000); assert.equal(t.count('reread'), 1);
});

test('an editor opened while a re-read waits keeps its text: the re-read comes once it has closed', async () => {
    for (const start of [(t) => t.bridge().reloadChat(false), (t) => t.bridge().selectCharacter('a', 'Ada.png', null, true)]) {
        const t = await boot();
        t.partWrites = true; start(t);
        await t.c.advance(2000); t.edit(true); t.partWrites = false;
        await t.c.advance(30000); assert.equal(t.count('reread'), 0);
        t.edit(false);
        await t.c.advance(500); assert.equal(t.count('reread'), 0, 'the edit is being saved');
        await t.c.advance(2000); assert.equal(t.count('reread'), 1);
    }
    const kept = await boot();
    kept.partWrites = true; kept.bridge().reloadChat(true);
    await kept.c.advance(2000); kept.edit(true); kept.partWrites = false;
    await kept.c.advance(5000); kept.edit(false);
    await kept.c.advance(5000); assert.equal(kept.count('reread'), 0, 'nothing new to read, so it is skipped as before');
    const before = await boot();
    before.edit(true); before.bridge().reloadChat(false);
    await before.c.advance(2000); assert.equal(before.count('reread'), 1, 'one open before does not hold it');
});

test("an open that waited for a memory doesn't read the chat again once another chat is open", async () => {
    const t = await boot();
    t.partWrites = true;
    t.bridge().selectCharacter('a', 'Ada.png', null, true);
    await t.c.advance(2000);
    t.bridge().selectCharacter('b', 'Bo.png', null, false);
    await t.c.advance(2000); assert.equal(t.base.characterId, '1');
    t.partWrites = false;
    await t.c.advance(5000); assert.equal(t.count('reread'), 0);
    const own = await boot();
    own.partWrites = true;
    own.bridge().selectCharacter('a', 'Ada.png', null, true);
    await own.c.advance(2000); own.base.characterId = '1'; own.partWrites = false;
    await own.c.advance(5000); assert.equal(own.count('reread'), 0, 'opened by SillyTavern itself');
});

test("Send works after SillyTavern's own re-read, even while another extension is still reacting", async () => {
    const t = await boot();
    slowListener(t, 60000);
    t.base.eventSource.emit('APP_READY'); await t.c.advance(10);
    t.base.reloadCurrentChat(); await t.c.advance(100);
    t.bridge().sendMessage('a', 'hi', 'Ada.png'); assert.equal(t.result('a'), 'loading');
    t.answer(); await t.c.advance(10);
    t.bridge().sendMessage('b', 'hi', 'Ada.png'); assert.equal(t.result('b'), 'ok');
});

test("touching the messages without tapping doesn't delay a re-read", async () => {
    const t = await boot();
    t.pressChat(); t.bridge().reloadChat(false);
    await t.c.advance(100); assert.equal(t.count('reread'), 1);
});

test('a persona picked for one chat is never locked to the one opened meanwhile', async () => {
    for (const offset of [0, 25, 50, 75]) {
        const t = await rereading();
        t.bridge().selectPersona('a', 'p.png', true);
        await t.c.advance(offset);
        t.bridge().selectCharacter('b', 'Bo.png', null, false);
        let lockedIn = null;
        t.on = { lockPersona: () => { lockedIn = t.base.characterId; } };
        t.answer(); await t.c.advance(3000);
        assert.notEqual(lockedIn, '1');
        assert.equal(t.result('a'), lockedIn === '0' ? 'ok' : 'failed');
    }
});

test('a re-read also waits for an extension that started listening late', async () => {
    const t = await boot();
    t.base.eventSource.emit('APP_READY'); await t.c.advance(10);
    slowListener(t, 700);
    t.base.chatMetadata = {}; t.base.chat.length = 0;
    t.bridge().selectCharacter('a', 'Bo.png', null, false);
    await t.c.advance(500);
    t.base.chatMetadata = { integrity: 'new' }; t.base.chat.push(...messages());
    t.base.eventSource.emit('CHAT_CHANGED');
    await t.c.advance(600); assert.equal(t.count('select'), 0);
    await t.c.advance(300); assert.equal(t.count('select'), 1);
});

test('chatIncomplete is true during a re-read and false after it, for the other page scripts too', async () => {
    const t = await rereading();
    assert.equal(t.kit.chatIncomplete(), true);
    t.answer(); await t.c.advance(10);
    assert.equal(t.kit.chatIncomplete(), false);
});

test('before a message is deleted the page scripts can prepare, and they clean up only after it is gone', async () => {
    const t = await boot();
    t.bridge().messageAction('a', 1, 'd1', 'delete', 'Ada.png'); await t.c.advance(100);
    assert.deepEqual(t.calls, ['before 1', 'deleteMessage', 'after']); assert.equal(t.result('a'), 'ok');
    const failed = await boot(); failed.on = { deleteMessage: () => Promise.reject(new Error('x')) };
    failed.bridge().messageAction('a', 1, 'd1', 'delete', 'Ada.png'); await failed.c.advance(100);
    assert.deepEqual(failed.calls, ['before 1', 'deleteMessage'], 'the message is still there'); assert.equal(failed.result('a'), 'failed');
    const none = await boot(); none.noStep = true; none.bridge().messageAction('a', 1, 'd1', 'delete', 'Ada.png'); await none.c.advance(100); assert.equal(none.result('a'), 'ok');
});

// -- Write for me: only in the character's own chat, and its text comes with the chat it was asked for in.

test('Write for me answers stale when the page shows another character', async () => {
    const t = await boot();
    t.bridge().impersonate('w', 'Bo.png');
    assert.equal(t.result('w'), 'stale');
    t.bridge().impersonate('w2', 'Ada.png');
    assert.equal(t.result('w2'), 'ok');
    assert.equal(t.calls.filter((x) => /click/.test(x)).length, 1);
});

test('the text from Write for me names the chat it was asked for in, even when another one is open by then', async () => {
    const t = await boot();
    const file = t.base.getCurrentChatId();
    await t.base.eventSource.emit('GENERATION_STARTED', 'impersonate', {}, false);
    t.base.getCurrentChatId = () => 'another chat';
    await t.base.eventSource.emit('IMPERSONATE_READY', 'I wave.');
    const m = t.posted.find((x) => x.type === 'impersonateReady');
    assert.deepEqual([m.text, m.characterId, m.chatFile], ['I wave.', 'Ada.png', file]);
});

test('when the last message is a picture, Regenerate and Continue are refused and everything else works', async () => {
    const t = await boot(); t.base.chat.push({ is_user: false, mes: 'x', send_date: 'd2', isPic: true });
    for (const action of ['regenerate', 'continue']) { t.bridge().messageAction(action, 2, 'd2', action, 'Ada.png'); await t.c.advance(50); assert.equal(t.result(action), 'failed'); }
    assert.deepEqual(t.calls, []); assert.equal(t.base.chat.length, 3);
    t.bridge().messageAction('d', 2, 'd2', 'delete', 'Ada.png'); await t.c.advance(50); assert.ok(t.calls.length > 0);
});

test("a page reload waits while a picture is made, but memories don't", async () => {
    const t = await boot(); t.partBusy = true; assert.equal(await t.kit.partBusy(), false);
    t.bridge().awaitReloadable('r'); await t.c.advance(200);
    assert.deepEqual(t.posted.filter((m) => m.requestId === 'r').map((m) => [m.type, m.reason]), [['reloadWaiting', 'picture']]);
    t.partBusy = false; t.partOver(); await t.c.advance(3000);
    assert.equal(t.posted.filter((m) => m.requestId === 'r').at(-1).type, 'reloadable');
});
