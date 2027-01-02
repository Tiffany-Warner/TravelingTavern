// A reply that just ended is saved before anything opens, reads or deletes a chat, and before the page is loaded again.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const vm = require('node:vm');
const { emptyElement, makeClock, run } = require('./page.cjs');

/** What the bridge reads from SillyTavern's modules besides script.js. */
const MODULES = {
    '/scripts/extensions/regex/engine.js': { getRegexedString: (text) => text, regex_placement: { AI_OUTPUT: 2 } },
    '/scripts/RossAscends-mods.js': { getMessageTimeStamp: () => 'now' },
};

function setUp(opts = {}) {
    const c = makeClock();
    const posted = [];
    const observers = [];
    const perfObservers = [];
    const saves = [];
    const stop = emptyElement(); stop.style.display = 'none';
    const listeners = {};
    const script = { isChatSaving: false, is_send_press: false, streamingProcessor: null };
    const selects = [];
    const state = { characterId: '0' };
    const characters = [{ avatar: 'Ada.png', name: 'Ada' }, { avatar: 'Bo.png', name: 'Bo' }];
    const ctx = new Proxy({
        characters,
        get characterId() { return state.characterId; },
        chat: [],
        chatMetadata: { integrity: 'loaded' },
        groupId: null,
        eventSource: {
            on(name, fn) { (listeners[name] = listeners[name] || []).push(fn); },
            removeListener(name, fn) { listeners[name] = (listeners[name] || []).filter((f) => f !== fn); },
            async emit(name, ...args) { for (const fn of listeners[name] || []) await fn(...args); },
        },
        event_types: new Proxy({}, { get: (_, k) => String(k) }),
        selectCharacterById(index) {
            selects.push({ index, at: c.now(), sendPress: script.is_send_press, saving: script.isChatSaving, processor: script.streamingProcessor });
            state.characterId = String(index);
            setTimeout(() => ctx.eventSource.emit('CHAT_CHANGED'), 0);
            return Promise.resolve();
        },
        getCurrentChatId() { return 'chat'; },
        getRequestHeaders() { return {}; },
        getThumbnailUrl() { return '/thumb'; },
        stopGeneration() {},
        saveChat() { saves.push(c.now()); return Promise.resolve(); },
    }, { get: (t, k) => (k in t ? t[k] : () => undefined) });
    // The chat's box, only for the "…" card: what is added to it.
    const cards = [];
    const flags = new Set();
    const box = emptyElement({ appendChild(c) { cards.push(c); this.lastElementChild = c; return c; } });
    const document = emptyElement({
        body: emptyElement({ hasAttribute: (name) => flags.has(name) }), head: emptyElement(), documentElement: emptyElement(),
        querySelector(sel) {
            if (sel === '#curEditTextarea') return state.editing ? emptyElement() : null;
            if (opts.card && sel === '#chat') return box;
            return sel === '#mes_stop' ? stop : null;
        },
        getElementById(id) { return cards.find((x) => x.id === id) || null; },
        createElement() { return emptyElement({ remove() { const i = cards.indexOf(this); if (i >= 0) cards.splice(i, 1); } }); },
    });
    const window = {
        SillyTavern: { getContext: () => ctx },
        TravelingTavern: { postMessage: (m) => posted.push(JSON.parse(m)) },
        addEventListener() {}, removeEventListener() {},
        jQuery: () => ({ trigger() {}, on() {} }),
        innerHeight: 800, innerWidth: 400,
    };
    const sandbox = {
        window, document, console,
        setTimeout: c.setTimeout, clearTimeout: c.clearTimeout,
        setInterval: () => 0, clearInterval() {},
        performance: { now: c.now },
        Date: { now: c.now },
        location: { href: 'http://192.0.2.1:8000/', origin: 'http://192.0.2.1:8000' },
        URL, Promise, JSON, Object, Array, String, Number, Error, Math, Event: class {}, Uint8Array, TextDecoder,
        MutationObserver: class { constructor(fn) { this.fn = fn; observers.push(this); } observe(el) { this.el = el; } disconnect() {} },
        PerformanceObserver: opts.noPerf ? undefined : class { constructor(fn) { this.fn = fn; } observe() { perfObservers.push(this); } disconnect() { const i = perfObservers.indexOf(this); if (i >= 0) perfObservers.splice(i, 1); } },
        fetch: () => Promise.resolve({ ok: true, json: () => Promise.resolve([{ file_id: 'chat' }, { file_id: 'other' }]) }),
        getComputedStyle: () => ({ getPropertyValue: () => '' }),
        requestAnimationFrame: (fn) => c.setTimeout(fn, 16),
        importModule: async (url) => MODULES[new URL(url).pathname] || script,
    };
    sandbox.window.window = sandbox.window;
    sandbox.globalThis = sandbox;
    // Expose window's own fields as globals, like a browser.
    Object.assign(sandbox, { SillyTavern: window.SillyTavern, TravelingTavern: window.TravelingTavern });
    const context = vm.createContext(sandbox);
    // window and global object are one in a browser.
    vm.runInContext('window = globalThis; window.addEventListener = function(){}; window.removeEventListener = function(){}; window.innerHeight = 800; window.innerWidth = 400; window.SillyTavern = SillyTavern; window.TravelingTavern = TravelingTavern; window.jQuery = function(){ return { trigger(){}, on(){} }; };', context);
    run(context, 'st-selectors.js');
    if (opts.part) context.window.__ttBridgeParts = [opts.part];
    run(context, 'bridge.js');
    const stopObserver = () => observers.find((o) => o.el === stop);
    return {
        c, posted, script, selects, state, ctx, saves, cards,
        /** A chat save request that started at [startTime] (performance.now() ms) completes. */
        completeChatSave(startTime, path = '/api/chats/save', responseStatus = undefined) { for (const o of perfObservers.slice()) o.fn({ getEntries: () => [{ name: 'http://192.0.2.1:8000' + path, startTime, responseStatus }] }); },
        /** SillyTavern's flag data-[name] on the body, set or gone. */
        setBody(name, on) { flags[on ? 'add' : 'delete']('data-' + name); for (const o of observers.filter((x) => x.el === document.body)) o.fn([]); },
        dropPort() { delete context.window.TravelingTavern; },
        bridge: () => context.window.__ttBridge,
        window: () => context.window,
        /** SillyTavern's stop button showing (reply running) or hiding (reply ended). */
        setStop(shown) { stop.style.display = shown ? 'flex' : 'none'; const o = stopObserver(); if (o) o.fn([]); },
        errors: () => posted.filter((m) => m.type === 'error').map((m) => m.message),
        /** SillyTavern's message editor opening or closing (the body's observers see it). */
        setEditing(open) {
            state.editing = open;
            for (const o of observers.filter((x) => x.el === document.body)) o.fn([]);
        },
        /** `reloadWaiting` reasons and `reloadable` answers posted for [requestId], in order. */
        reloadPosts: (requestId) => posted.filter((m) => (m.type === 'reloadWaiting' || m.type === 'reloadable') && m.requestId === requestId)
            .map((m) => (m.type === 'reloadable' ? 'reloadable' : m.reason)),
    };
}

/** Starts a streamed reply in the open chat. */
function startReply(t) {
    t.script.is_send_press = true;
    t.script.streamingProcessor = { isFinished: false, isStopped: false };
    t.setStop(true);
}

/** SillyTavern's unblock: is_send_press cleared and the stop button hidden, reply not saved yet. */
function unblockReply(t) {
    t.script.streamingProcessor.isFinished = true;
    t.script.is_send_press = false;
    t.setStop(false);
}

async function saveReply(t, saveMs) {
    t.script.isChatSaving = true;
    await t.c.advance(saveMs);
    t.script.isChatSaving = false;
    t.script.streamingProcessor = null;
}

async function boot(opts) {
    const t = setUp(opts);
    await t.c.advance(10);
    assert.ok(t.bridge(), 'bridge installed');
    if (process.env.TT_DEBUG) console.log('boot posts', JSON.stringify(t.posted));
    return t;
}

test('a select waiting for a reply switches only after the reply is saved', async () => {
    const t = await boot();
    startReply(t);
    t.bridge().selectCharacter('r1', 'Bo.png', null, false);
    await t.c.advance(1000);
    assert.equal(t.selects.length, 0, 'no switch while the reply runs');
    unblockReply(t);
    await t.c.advance(450); // listeners still running: neither flag set
    assert.equal(t.selects.length, 0, 'no switch in the unblocked-but-unsaved window');
    await saveReply(t, 50);
    await t.c.advance(200);
    assert.equal(t.selects.length, 1);
    assert.equal(t.selects[0].processor, null, 'switched after the save');
    assert.equal(t.state.characterId, '1');
    assert.deepEqual(t.errors(), []);
});

test('a select that arrives right after the reply ended (the app reopens) also waits for the save', async () => {
    const t = await boot();
    startReply(t);
    await t.c.advance(1000);
    unblockReply(t);
    t.bridge().selectCharacter('r2', 'Bo.png', null, false);
    await t.c.advance(300);
    assert.equal(t.selects.length, 0);
    await saveReply(t, 30);
    await t.c.advance(200);
    assert.equal(t.selects.length, 1);
    assert.equal(t.selects[0].processor, null);
});

test('the select time limit does not end the select during the save wait', async () => {
    const t = await boot();
    startReply(t);
    t.bridge().selectCharacter('r3', 'Bo.png', null, false);
    await t.c.advance(2900); // reply ends just before the 3 s limit
    unblockReply(t);
    await t.c.advance(1500); // limit passes while the save is pending
    assert.equal(t.selects.length, 0);
    assert.ok(!t.errors().some((e) => e.includes('selectCharacter failed')), 'not failed by the time limit');
    await saveReply(t, 30);
    await t.c.advance(200);
    assert.equal(t.selects.length, 1);
    assert.ok(!t.errors().some((e) => e.includes('No chat change')));
});

test('after 60 seconds without a save the other chat opens all the same, and one error is reported', async () => {
    const t = await boot();
    startReply(t);
    await t.c.advance(500);
    unblockReply(t); // never saved
    t.bridge().selectCharacter('r4', 'Bo.png', null, false);
    await t.c.advance(59800);
    assert.equal(t.selects.length, 0);
    await t.c.advance(400);
    assert.equal(t.selects.length, 1, 'switched once the wait ran out');
    const reports = t.errors().filter((e) => e.startsWith('Reply not saved'));
    assert.equal(reports.length, 1);
});

test("a reply that was stopped or failed isn't waited for", async () => {
    const t = await boot();
    startReply(t);
    await t.c.advance(500);
    t.script.streamingProcessor.isStopped = true;
    t.script.is_send_press = false;
    t.setStop(false);
    t.bridge().selectCharacter('r5', 'Bo.png', null, false);
    await t.c.advance(150);
    assert.equal(t.selects.length, 1);
});

test("opening another chat doesn't wait when no streamed reply is running", async () => {
    const t = await boot();
    t.script.is_send_press = true;
    t.setStop(true);
    await t.c.advance(500);
    t.script.is_send_press = false;
    t.setStop(false);
    t.bridge().selectCharacter('r6', 'Bo.png', null, false);
    await t.c.advance(150);
    assert.equal(t.selects.length, 1);
});

test('reloadChat queued during the reply runs only after its save', async () => {
    const t = await boot();
    let reloads = [];
    t.ctx.reloadCurrentChat = () => { reloads.push(t.script.streamingProcessor); return Promise.resolve(); };
    startReply(t);
    t.bridge().reloadChat(false);
    await t.c.advance(500);
    unblockReply(t);
    await t.c.advance(400);
    assert.equal(reloads.length, 0);
    await saveReply(t, 30);
    await t.c.advance(200);
    assert.deepEqual(reloads, [null]);
});

test('New chat answers busy until the reply is saved, and works after it', async () => {
    const t = await boot();
    startReply(t);
    await t.c.advance(500);
    unblockReply(t);
    t.bridge().newChat('n1', false, 'Ada.png');
    await t.c.advance(10);
    const first = t.posted.find((m) => m.type === 'chatResult' && m.requestId === 'n1');
    assert.equal(first && first.error, 'busy');
    await saveReply(t, 30);
    t.bridge().newChat('n2', false, 'Ada.png');
    await t.c.advance(10);
    const second = t.posted.find((m) => m.type === 'chatResult' && m.requestId === 'n2');
    assert.notEqual(second && second.error, 'busy');
});

test('deleting the open chat answers busy until the reply is saved, and works after it', async () => {
    const t = await boot();
    const closes = [];
    t.script.closeCurrentChat = () => { closes.push(t.script.streamingProcessor); return Promise.resolve(true); };
    startReply(t);
    await t.c.advance(500);
    unblockReply(t);
    t.bridge().deleteChat('d1', 'Ada.png', 'chat');
    await t.c.advance(10);
    const first = t.posted.find((m) => m.type === 'chatResult' && m.requestId === 'd1');
    assert.equal(first && first.error, 'busy');
    assert.deepEqual(closes, [], 'the open chat is not closed before its reply is saved');
    await saveReply(t, 30);
    t.bridge().deleteChat('d2', 'Ada.png', 'chat');
    await t.c.advance(10);
    const second = t.posted.find((m) => m.type === 'chatResult' && m.requestId === 'd2');
    assert.notEqual(second && second.error, 'busy');
    assert.deepEqual(closes, [null], 'closed once, after the save');
});

test('opening another chat of the same character waits for the reply save', async () => {
    const t = await boot();
    const opened = [];
    t.ctx.openCharacterChat = (file) => { opened.push({ file, processor: t.script.streamingProcessor }); return Promise.resolve(); };
    startReply(t);
    await t.c.advance(500);
    unblockReply(t);
    t.bridge().selectCharacter('s1', 'Ada.png', 'other', false);
    await t.c.advance(400);
    assert.equal(opened.length, 0, 'not opened in the unsaved window');
    await saveReply(t, 30);
    await t.c.advance(200);
    assert.deepEqual(opened, [{ file: 'other', processor: null }]);
});

test('another chat of the same character waits for a running reply, then its save', async () => {
    const t = await boot();
    const opened = [];
    t.ctx.openCharacterChat = (file) => { opened.push({ file, at: t.c.now(), processor: t.script.streamingProcessor, sendPress: t.script.is_send_press }); return Promise.resolve(); };
    startReply(t);
    t.bridge().selectCharacter('s2', 'Ada.png', 'other', false);
    await t.c.advance(2000);
    assert.equal(opened.length, 0, 'not opened while the reply runs');
    unblockReply(t);
    await t.c.advance(300);
    assert.equal(opened.length, 0, 'not opened before the save');
    await saveReply(t, 30);
    await t.c.advance(200);
    assert.equal(opened.length, 1);
    assert.equal(opened[0].processor, null);
    assert.equal(opened[0].sendPress, false);
});

test('an open that waits too long is given up, and never happens late', async () => {
    const t = await boot();
    const opened = [];
    t.ctx.openCharacterChat = (file) => { opened.push(file); return Promise.resolve(); };
    startReply(t);
    t.bridge().selectCharacter('s3', 'Ada.png', 'other', false);
    await t.c.advance(5100);
    assert.ok(t.errors().some((e) => e.includes('selectCharacter failed') && e.includes('not opened within')), 'reported to the app');
    unblockReply(t);
    await saveReply(t, 30);
    await t.c.advance(500);
    assert.deepEqual(opened, [], 'the timed-out open stays dropped');
    t.bridge().selectCharacter('s4', 'Ada.png', 'other', false); // Chat opens again once the reply ended
    await t.c.advance(200);
    assert.deepEqual(opened, ['other']);
});

// ---- Slow link (1.1.0 fix): the reply-save wait ends at the save, 60 s is only a cap ----

test('a slow save is waited for until it is done, longer than 3 seconds', async () => {
    const t = await boot();
    let reloads = [];
    t.ctx.reloadCurrentChat = () => { reloads.push(t.c.now()); return Promise.resolve(); };
    startReply(t);
    t.bridge().reloadChat(false);
    await t.c.advance(500);
    unblockReply(t); // processor stays set while the 10 s upload runs
    const endedAt = t.c.now();
    await t.c.advance(9000);
    assert.equal(reloads.length, 0, 'no re-read while the save uploads');
    t.completeChatSave(endedAt + 200);
    await t.c.advance(200);
    assert.equal(reloads.length, 1, 're-read right after the save');
    assert.ok(!t.errors().some((e) => e.startsWith('Reply not saved')));
});

test('a chat save that started before the reply ended does not end the wait', async () => {
    const t = await boot();
    startReply(t);
    await t.c.advance(500);
    const before = t.c.now() - 100; // e.g. the user's message save, still uploading
    unblockReply(t);
    t.bridge().selectCharacter('w1', 'Bo.png', null, false);
    t.completeChatSave(before);
    await t.c.advance(1000);
    assert.equal(t.selects.length, 0);
    t.completeChatSave(t.c.now() - 10);
    await t.c.advance(200);
    assert.equal(t.selects.length, 1);
});

test('a fast save still ends the wait at once (no fixed delay after a reply)', async () => {
    const t = await boot();
    startReply(t);
    await t.c.advance(500);
    unblockReply(t);
    t.bridge().selectCharacter('w2', 'Bo.png', null, false);
    await saveReply(t, 100);
    await t.c.advance(200);
    assert.equal(t.selects.length, 1);
    assert.ok(t.selects[0].at < 1000, 'switched well under a second after the reply');
});

// ---- N1: an empty chat is never untouched; an open waits for a running chat load ----

test('an empty (still loading) chat gets no greeting and no save', async () => {
    const t = await boot();
    t.ctx.characters[0].first_mes = 'Hello there';
    t.ctx.chatMetadata = {}; // getChat in flight: no integrity yet
    t.ctx.chat.splice(0);
    t.bridge().selectCharacter('g1', 'Ada.png', null, false);
    await t.c.advance(1000);
    t.ctx.chatMetadata = { integrity: 'loaded' }; // getChat ended with a long chat
    t.ctx.chat.push({ name: 'Ada', is_user: false, mes: 'old' }, { name: 'User', is_user: true, mes: 'hi' });
    await t.c.advance(3000);
    assert.deepEqual(t.saves, [], 'nothing saved over the chat');
    assert.equal(t.ctx.chat.length, 2);
});

test('an untouched chat with an outdated greeting is still refreshed and saved', async () => {
    const t = await boot();
    t.ctx.characters[0].first_mes = 'New hello';
    t.ctx.chat.splice(0, t.ctx.chat.length, { name: 'Ada', is_user: false, is_system: false, mes: 'Old hello' });
    t.bridge().selectCharacter('g2', 'Ada.png', null, false);
    await t.c.advance(3000);
    assert.equal(t.saves.length, 1);
    assert.equal(t.ctx.chat[0].mes, 'New hello');
});

test('opening a chat waits until SillyTavern has loaded the one it is loading, then answers', async () => {
    const t = await boot();
    t.ctx.chatMetadata = {}; // the reopen's getChat is in flight for Ada
    t.bridge().selectCharacter('o1', 'Ada.png', null, false);
    await t.c.advance(3000);
    assert.ok(!t.posted.some((m) => m.type === 'chatOpened' && m.requestId === 'o1'), 'not answered during the load');
    t.ctx.chatMetadata = { integrity: 'loaded' };
    await t.c.advance(3000);
    assert.ok(t.posted.some((m) => m.type === 'chatOpened' && m.requestId === 'o1'), 'answered after the load');
    assert.deepEqual(t.errors(), []);
});

test('the wait for a chat load ends after 15 s with one error, then the open goes ahead', async () => {
    const t = await boot();
    t.ctx.chatMetadata = {}; // a load that failed leaves no integrity
    t.bridge().selectCharacter('o2', 'Bo.png', null, false);
    await t.c.advance(14800);
    assert.equal(t.selects.length, 0);
    await t.c.advance(400);
    assert.equal(t.selects.length, 1);
    assert.equal(t.errors().filter((e) => e.startsWith('Chat still loading')).length, 1);
});

test('after a long save wait the switch gets the full limit for a slow chat load', async () => {
    const t = await boot();
    t.ctx.selectCharacterById = (index) => {
        t.selects.push({ index, at: t.c.now() });
        t.state.characterId = String(index);
        t.c.setTimeout(() => t.ctx.eventSource.emit('CHAT_CHANGED'), 4500); // getChat on a slow link
        return Promise.resolve();
    };
    startReply(t);
    await t.c.advance(500);
    unblockReply(t);
    const endedAt = t.c.now();
    t.bridge().selectCharacter('l1', 'Bo.png', null, false);
    await t.c.advance(7000); // the 5 s limit passes once during the save
    t.completeChatSave(endedAt + 100);
    await t.c.advance(6000);
    assert.equal(t.selects.length, 1);
    assert.ok(!t.errors().some((e) => e.includes('selectCharacter failed')), JSON.stringify(t.errors()));
});

// ---- Review round 1 ----

test('a chat load that starts during the greeting refresh stops its save', async () => {
    const t = await boot();
    t.ctx.characters[0].first_mes = 'New hello';
    t.ctx.chat.splice(0, t.ctx.chat.length, { name: 'Ada', is_user: false, is_system: false, mes: 'Old hello' });
    t.ctx.clearChat = () => { // the lease's reopen runs selectCharacterById now: chat emptied, metadata reset
        t.ctx.chat.splice(0);
        t.ctx.chatMetadata = {};
        return Promise.resolve();
    };
    t.bridge().selectCharacter('g3', 'Ada.png', null, false);
    await t.c.advance(3000);
    assert.deepEqual(t.saves, [], 'no greeting-only save over a loading chat');
});

test('in a browser without PerformanceObserver, the wait ends when SillyTavern is done with the reply', async () => {
    const t = await boot({ noPerf: true });
    startReply(t);
    await t.c.advance(500);
    unblockReply(t);
    t.bridge().selectCharacter('p1', 'Bo.png', null, false);
    await t.c.advance(8000);
    assert.equal(t.selects.length, 0, 'still waiting for the slow save');
    await saveReply(t, 30);
    await t.c.advance(200);
    assert.equal(t.selects.length, 1);
});

test('the save of a group chat ends the wait too', async () => {
    const t = await boot();
    startReply(t);
    await t.c.advance(500);
    unblockReply(t);
    const endedAt = t.c.now();
    t.bridge().selectCharacter('p2', 'Bo.png', null, false);
    await t.c.advance(4000);
    t.completeChatSave(endedAt + 50, '/api/chats/group/save');
    await t.c.advance(200);
    assert.equal(t.selects.length, 1);
});

test('when a second chat is opened during the wait, the first one never opens', async () => {
    const t = await boot();
    t.ctx.chatMetadata = {}; // a load is running for Ada
    t.bridge().selectCharacter('q1', 'Bo.png', null, false);
    await t.c.advance(500);
    t.bridge().selectCharacter('q2', 'Ada.png', null, false);
    await t.c.advance(500);
    t.ctx.chatMetadata = { integrity: 'loaded' };
    await t.c.advance(3000);
    assert.equal(t.selects.length, 0, 'the older open to Bo never switched');
    assert.ok(t.posted.some((m) => m.type === 'chatOpened' && m.requestId === 'q2'));
    assert.ok(!t.posted.some((m) => m.type === 'chatOpened' && m.requestId === 'q1'));
    assert.ok(!t.errors().some((e) => e.includes('selectCharacter failed')), 'superseded, not reported');
});

test('awaitReloadable answers at once when nothing would be lost', async () => {
    const t = await boot();
    t.bridge().awaitReloadable('rl1');
    await t.c.advance(10);
    assert.deepEqual(t.reloadPosts('rl1'), ['reloadable']);
});

test('awaitReloadable waits for a running reply and its save', async () => {
    const t = await boot();
    startReply(t);
    t.bridge().awaitReloadable('rl2');
    await t.c.advance(1000);
    assert.deepEqual(t.reloadPosts('rl2'), ['reply']);
    unblockReply(t);
    await t.c.advance(300);
    assert.deepEqual(t.reloadPosts('rl2'), ['reply'], 'not before the reply is saved');
    await saveReply(t, 50);
    await t.c.advance(200);
    assert.deepEqual(t.reloadPosts('rl2'), ['reply', 'reloadable']);
});

test('awaitReloadable waits for a chat save on its own', async () => {
    const t = await boot();
    t.script.isChatSaving = true;
    t.bridge().awaitReloadable('rl3');
    await t.c.advance(500);
    assert.deepEqual(t.reloadPosts('rl3'), ['reply']);
    t.script.isChatSaving = false;
    await t.c.advance(200);
    assert.deepEqual(t.reloadPosts('rl3'), ['reply', 'reloadable']);
});

test('awaitReloadable waits while a message is open in the editor, without a timer', async () => {
    const t = await boot();
    t.state.editing = true;
    t.bridge().awaitReloadable('rl4');
    await t.c.advance(60000);
    assert.deepEqual(t.reloadPosts('rl4'), ['edit']);
    t.setEditing(false);
    await t.c.advance(10);
    assert.deepEqual(t.reloadPosts('rl4'), ['edit', 'reloadable']);
});

// -- A part's reply that is starting (scene.js): SillyTavern still checks the server and shows no Stop.

async function bootStarting(opts) {
    const p = { starting: false, awaited: false, kit: null, rereads: [], impersonated: 0 };
    const t = await boot({ ...opts, part: (kit) => { p.kit = kit; return { actions: {}, isReplyStarting: () => p.starting, isReplyAwaited: () => p.awaited }; } });
    t.ctx.chat.push({ is_user: false, mes: 'hello', send_date: 'd0' });
    t.ctx.reloadCurrentChat = () => new Promise((r) => { p.rereads.push(r); });
    return Object.assign(t, { p });
}

test('a re-read asked for while a reply is starting waits for that reply and its save', async () => {
    const t = await bootStarting();
    t.p.starting = true;
    t.bridge().reloadChat(false);
    await t.c.advance(3000);
    assert.equal(t.p.rereads.length, 0);
    startReply(t); t.p.starting = false;
    await t.c.advance(1000);
    unblockReply(t); await t.c.advance(200);
    assert.equal(t.p.rereads.length, 0);
    await saveReply(t, 50); await t.c.advance(200);
    t.p.kit.replyOver(); await t.c.advance(200);
    assert.equal(t.p.rereads.length, 1);
});

test('a reply that failed before SillyTavern showed Stop lets the re-read go on', async () => {
    const t = await bootStarting();
    t.p.starting = true; t.bridge().reloadChat(false); await t.c.advance(100);
    t.p.starting = false; t.p.kit.replyOver(); await t.c.advance(10);
    assert.equal(t.p.rereads.length, 1);
    assert.equal(t.p.kit.chatIncomplete(), true);
    t.p.rereads[0](); await t.c.advance(10);
    assert.equal(t.p.kit.chatIncomplete(), false);
});

test('a switch waits for a starting reply, also longer than the select time limit', async () => {
    const t = await bootStarting();
    t.p.starting = true;
    t.bridge().selectCharacter('r9', 'Bo.png', null, false);
    await t.c.advance(8000);
    assert.equal(t.selects.length, 0);
    t.p.starting = false; t.p.kit.replyOver(); await t.c.advance(200);
    assert.equal(t.selects.length, 1); assert.equal(t.state.characterId, '1'); assert.deepEqual(t.errors(), []);
});

test('Send and Write for me answer busy while a reply is starting, and a page reload waits', async () => {
    const t = await bootStarting();
    t.p.starting = true;
    t.bridge().sendMessage('s', 'hi', null); t.bridge().impersonate('w'); t.bridge().awaitReloadable('x');
    await t.c.advance(300);
    assert.deepEqual(t.posted.filter((m) => m.type === 'chatResult').map((m) => [m.requestId, m.ok, m.error]), [['s', false, 'busy'], ['w', false, 'busy']]);
    assert.deepEqual(t.reloadPosts('x'), ['reply']);
    t.p.starting = false; await t.c.advance(300);
    assert.deepEqual(t.reloadPosts('x'), ['reply', 'reloadable']);
});

test('the "…" card shows from the tap on without Stop, and goes when the reply is over', async () => {
    const t = await bootStarting({ card: true });
    await t.ctx.eventSource.emit('GENERATION_STARTED', 'normal', {}, false);
    assert.equal(t.cards.length, 0, 'another reply waits for Stop');
    t.p.awaited = true;
    await t.ctx.eventSource.emit('GENERATION_STARTED', 'normal', {}, false);
    assert.equal(t.cards.length, 1);
    t.p.awaited = false; t.p.kit.replyOver();
    assert.equal(t.cards.length, 0);
});

test("no chat is opened, started or deleted while one of the app's page scripts saves the open chat", async () => {
    const t = await bootStarting(); let end; const saved = t.p.kit.asChatSave(() => new Promise((r) => { end = r; }));
    t.bridge().selectCharacter('p1', 'Bo.png', null, false); await t.c.advance(50); assert.equal(t.selects.length, 0, 'inside the 100 ms SillyTavern waits');
    t.bridge().newChat('p2', false, 'Ada.png'); t.bridge().deleteChat('p3', 'Ada.png', 'chat'); t.bridge().deleteCharacter('p4', 'Ada.png'); await t.c.advance(10);
    assert.deepEqual(t.posted.filter((m) => /^p[234]$/.test(m.requestId)).map((m) => [m.requestId, m.ok, m.error]), [['p2', false, 'busy'], ['p3', false, 'busy'], ['p4', false, 'busy']]);
    await t.c.advance(8000); assert.equal(t.selects.length, 0); end(true); assert.equal(await saved, true); await t.c.advance(200); assert.equal(t.selects.length, 1); assert.deepEqual(t.errors(), []);
});

test("a page script can't start a save while another chat is being opened", async () => {
    const t = await bootStarting(); let go; t.ctx.selectCharacterById = () => new Promise((r) => { go = r; }); let asked = 0;
    t.bridge().selectCharacter('q1', 'Bo.png', null, false); await t.c.advance(200); assert.ok(go);
    assert.equal(await t.p.kit.asChatSave(async () => { asked++; return true; }), false); assert.equal(asked, 0); go(); await t.c.advance(200); assert.equal(await t.p.kit.asChatSave(async () => true), true);
});

/** SillyTavern's own chat save: takes the messages after 100 ms, and is dropped when another one still runs after 1 s. */
function chatServer(t, saveMs) {
    const files = [];
    t.ctx.saveMetadata = async () => {
        for (let ms = 0; ; ms += 100) { if (ms >= 1000) return; await new Promise((r) => t.c.setTimeout(r, 100)); if (!t.script.isChatSaving) break; }
        t.script.isChatSaving = true; const body = JSON.parse(JSON.stringify(t.ctx.chat));
        await new Promise((r) => t.c.setTimeout(r, saveMs)); files.push(body.map((m) => m.mes)); t.script.isChatSaving = false;
    };
    return files;
}

test("what the user changes during a page script's slow save is saved after it, before another chat opens", async () => {
    const t = await bootStarting(); const files = chatServer(t, 10000);
    const saved = t.p.kit.asChatSave(async () => { await t.ctx.saveMetadata(); return true; }); await t.c.advance(300);
    t.ctx.chat[0].mes = 'edited'; t.ctx.saveMetadata(); t.bridge().selectCharacter('e1', 'Bo.png', null, false);
    await t.c.advance(10000); assert.equal(await saved, true); assert.deepEqual(files, [['hello']]); assert.equal(t.selects.length, 0);
    await t.c.advance(12000); assert.deepEqual(files, [['hello'], ['edited']]); assert.equal(t.selects.length, 1); assert.deepEqual(t.errors(), []);
});

test("the chat is read again only after a change made during a page script's save is saved", async () => {
    const t = await bootStarting(); const files = chatServer(t, 10000); t.p.kit.asChatSave(async () => { await t.ctx.saveMetadata(); return true; }); await t.c.advance(300);
    t.ctx.chat[0].mes = 'edited'; t.bridge().reloadChat(false); await t.c.advance(15000); assert.equal(t.p.rereads.length, 0); await t.c.advance(9000); assert.equal(files.length, 2); assert.equal(t.p.rereads.length, 1);
});

test("a message sent during a page script's save is saved once its reply is over, and without changes there is no second save", async () => {
    const t = await bootStarting(); const files = chatServer(t, 3000);
    const quiet = t.p.kit.asChatSave(async () => { await t.ctx.saveMetadata(); return true; }); await t.c.advance(9000); await quiet; assert.equal(files.length, 1);
    t.p.kit.asChatSave(async () => { await t.ctx.saveMetadata(); return true; }); await t.c.advance(300); t.ctx.chat.push({ is_user: true, mes: 'hi', send_date: 'd1' }); startReply(t);
    await t.c.advance(90000); assert.equal(files.length, 2, 'not during the reply'); t.script.streamingProcessor = null; t.script.is_send_press = false; t.setStop(false); await t.c.advance(70000); assert.deepEqual(files.at(-1), ['hello', 'hi']);
});

test("when another chat is open by then, that chat isn't saved by mistake", async () => {
    const t = await bootStarting(); const files = chatServer(t, 3000); t.p.kit.asChatSave(async () => { await t.ctx.saveMetadata(); return true; }); await t.c.advance(300);
    t.ctx.chat[0].mes = 'x'; startReply(t); await t.c.advance(5000); t.ctx.chatMetadata = { integrity: 'other' }; t.script.streamingProcessor = null; t.script.is_send_press = false; t.setStop(false); await t.c.advance(80000); assert.equal(files.length, 1);
    t.bridge().selectCharacter('g', 'Bo.png', null, false); await t.c.advance(500); assert.equal(t.selects.length, 1, 'nothing is held any more');
});

test("Branch waits for a page script's save, and such a save waits for a branch", async () => {
    const t = await bootStarting(); let end; t.p.kit.asChatSave(() => new Promise((r) => { end = r; })); t.bridge().messageAction('b1', 0, 'd0', 'branch', 'Ada.png'); await t.c.advance(10);
    assert.equal(t.posted.find((m) => m.requestId === 'b1').error, 'busy'); end(true); await t.c.advance(10);
    t.bridge().messageAction('b2', 0, 'd0', 'branch', 'Ada.png'); await t.c.advance(10); assert.equal(await t.p.kit.asChatSave(async () => true), false); assert.equal(t.p.kit.isChatChanging(), true);
    await t.ctx.eventSource.emit('CHAT_CHANGED'); assert.equal(t.p.kit.isChatChanging(), false); assert.equal(await t.p.kit.asChatSave(async () => true), true);
});

test('a second save that never ends holds up the page for a minute at most', async () => {
    const t = await bootStarting(); let end; t.p.kit.asChatSave(() => new Promise((r) => { end = r; })); await t.c.advance(10); t.ctx.chat[0].mes = 'edited'; t.ctx.saveMetadata = () => new Promise(() => {}); end(true);
    await t.c.advance(30000); t.bridge().newChat('h1', false, 'Ada.png'); await t.c.advance(10); assert.equal(t.posted.find((m) => m.requestId === 'h1').error, 'busy');
    await t.c.advance(31000); t.bridge().selectCharacter('h2', 'Bo.png', null, false); await t.c.advance(500); assert.equal(t.selects.length, 1);
});

// -- The last redraw of a reply: whatever hides something while a reply runs (picture-offer.js) must be asked again once it is over.

/** A part that shows something only while no reply runs, as the button Make selfie does. `t.shown()`: what its last drawing showed. */
async function bootShowing() {
    let kit = null; let shown = null; let draws = 0;
    const t = await boot({ part: (k) => { kit = k; return { actions: {}, onDecorate() { draws++; shown = !k.replyRunning(k.context()); } }; } });
    t.ctx.chat.push({ is_user: true, mes: 'a selfie?', send_date: 'd0' }, { is_user: false, mes: 'Sure', send_date: 'd1' });
    t.swipe = 'none'; t.ctx.swipe = { state: () => t.swipe };
    return Object.assign(t, { kit: () => kit, shown: () => shown, draws: () => draws });
}

test('a streamed reply is shown again after its slow save', async () => {
    const t = await bootShowing();
    startReply(t); await t.c.advance(1000);
    unblockReply(t); await t.c.advance(300);
    await saveReply(t, 5000); assert.equal(t.shown(), false, 'not before the save ends');
    await t.c.advance(200); assert.equal(t.shown(), true);
    const draws = t.draws(); await t.c.advance(20000); assert.equal(t.draws(), draws, 'no redrawing goes on'); assert.deepEqual(t.saves, []);
});

test('after Regenerate the reply is shown once SillyTavern has finished its swipe', async () => {
    const t = await bootShowing();
    t.swipe = 'swiping'; startReply(t); t.setBody('swiping', true); await t.c.advance(1000);
    unblockReply(t); await saveReply(t, 3000); await t.c.advance(500); assert.equal(t.shown(), false, 'the swipe still runs');
    t.swipe = 'none'; t.setBody('swiping', false); assert.equal(t.shown(), true);
});

test('after a swipe to an existing reply, the reply is shown once its save ended, even when that failed', async () => {
    for (const status of [200, 500]) {
        const t = await bootShowing();
        t.swipe = 'swiping'; await t.ctx.eventSource.emit('MESSAGE_SWIPED', 1); assert.equal(t.shown(), false);
        t.swipe = 'none'; await t.c.advance(1000); t.completeChatSave(t.c.now(), '/api/chats/save', status);
        assert.equal(t.shown(), true, String(status));
    }
});

test("when a page script's save ends last, the reply is shown after it and after the changes it still saves", async () => {
    const t = await bootShowing(); const save = () => t.kit().asChatSave(() => new Promise((r) => { t.end = r; }));
    let done = save(); await t.c.advance(10); await t.ctx.eventSource.emit('MESSAGE_RECEIVED', 1); assert.equal(t.shown(), false);
    t.end(true); assert.equal(await done, true); assert.equal(t.shown(), true);
    let endLater = null; t.ctx.saveMetadata = () => new Promise((r) => { endLater = r; });
    done = save(); await t.c.advance(10); t.ctx.chat[1].mes = 'Sure, wait'; t.end(true); assert.equal(await done, true); await t.c.advance(1000);
    await t.ctx.eventSource.emit('MESSAGE_RECEIVED', 1); assert.ok(endLater, 'the later change is being saved'); assert.equal(t.shown(), false);
    endLater(); await t.c.advance(200); assert.equal(t.shown(), true);
});

test('the reply is shown again even when the page runs without the app', async () => {
    const t = await bootShowing(); t.dropPort();
    startReply(t); await t.c.advance(500); unblockReply(t); await saveReply(t, 2000); await t.c.advance(200); assert.equal(t.shown(), true);
});

test('when a request fails before SillyTavern shows Stop, the chat is shown again once it is over', async () => {
    const t = await bootShowing();
    t.ctx.onlineStatus = 'Valid'; t.bridge().impersonate('w1'); assert.equal(t.posted.find((m) => m.requestId === 'w1').ok, true); t.script.is_send_press = true; await t.ctx.eventSource.emit('GENERATION_STARTED', 'impersonate', {}, false);
    await t.c.advance(1000); assert.equal(t.shown(), false);
    t.script.is_send_press = false; await t.c.advance(60000); assert.equal(t.shown(), true);
    const draws = t.draws(); await t.c.advance(60000); assert.equal(t.draws(), draws);
});

/** What compress-saves.js offers: a save that left at [sentAt] was asked for at [askedAt]. */
function compressing(t, times) {
    t.window().__ttCompressSaves = { askedAt: (at) => (at in times ? times[at] : at) };
}

/** A reply ended at 1000 ms with another chat to open; `at` is now, 1100 ms after the page started. */
async function replyEndedWithSelect(t) {
    startReply(t); await t.c.advance(1000); unblockReply(t); const ended = t.c.now();
    t.bridge().selectCharacter('r1', 'Bo.png', null, false); await t.c.advance(300);
    assert.equal(t.selects.length, 0); return ended;
}

test("a compressed save asked for before the reply ended doesn't count as the reply's save", async () => {
    const t = await boot(); const ended = await replyEndedWithSelect(t);
    compressing(t, { [ended + 100]: ended - 50, [ended + 400]: ended + 200 });
    t.completeChatSave(ended + 100, '/api/chats/save', 200); await t.c.advance(300); assert.equal(t.selects.length, 0);
    t.completeChatSave(ended + 400, '/api/chats/save', 200); await t.c.advance(300); assert.equal(t.selects.length, 1);
});

test("a compressed save refused with 415 doesn't count as the reply's save, but the plain one after it does", async () => {
    const t = await boot(); const ended = await replyEndedWithSelect(t);
    compressing(t, { [ended + 100]: ended + 10, [ended + 200]: ended + 10 });
    t.completeChatSave(ended + 100, '/api/chats/save', 415); await t.c.advance(300); assert.equal(t.selects.length, 0);
    t.completeChatSave(ended + 200, '/api/chats/save', 200); await t.c.advance(300); assert.equal(t.selects.length, 1);
});

test('waiting for one compressed save ignores an older save and a 415', async () => {
    const t = await bootShowing(); await t.c.advance(1000); const now = t.c.now();
    compressing(t, { [now + 10]: now - 5, [now + 20]: now + 1, [now + 30]: now + 1 });
    const watch = t.kit().watchUpload('/api/chats/save', 60000);
    t.completeChatSave(now + 10, '/api/chats/save', 200); assert.equal(watch.isDone(), false);
    t.completeChatSave(now + 20, '/api/chats/save', 415); assert.equal(watch.isDone(), false);
    t.completeChatSave(now + 30, '/api/chats/save', 200); assert.equal(watch.isDone(), true); assert.equal(await watch.uploaded(), true);
});
