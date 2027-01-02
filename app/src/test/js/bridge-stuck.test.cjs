// When a reply may be asked for, and what the app hears when SillyTavern hangs while it saves the last one.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const vm = require('node:vm');
const { emptyElement, makeClock, run } = require('./page.cjs');

const STUCK_MS = 30000;

/** What the bridge reads from SillyTavern's modules besides script.js. */
const MODULES = {
    '/scripts/extensions/regex/engine.js': { getRegexedString: (text) => text, regex_placement: { AI_OUTPUT: 2 } },
    '/scripts/RossAscends-mods.js': { getMessageTimeStamp: () => 'now' },
};

function setUp() {
    const c = makeClock();
    const posted = [];
    const observers = [];
    const clicks = [];
    const swipes = [];
    const stop = emptyElement(); stop.style.display = 'none';
    const body = emptyElement();
    const textarea = emptyElement();
    const listeners = {};
    const st = { swipeState: 'none' };
    const requests = new Set();
    /** script.js's live exports. */
    const script = { isChatSaving: false, is_send_press: false, streamingProcessor: null };
    const chat = [{ is_user: true, mes: 'hi', send_date: 'd0' }, { is_user: false, mes: 'hello', send_date: 'd1', swipes: ['hello'] }];
    const ctx = new Proxy({
        characters: [{ avatar: 'Ada.png', name: 'Ada' }],
        characterId: '0',
        chat,
        chatMetadata: {},
        onlineStatus: 'Valid',
        eventSource: {
            on(name, fn) { (listeners[name] = listeners[name] || []).push(fn); },
            removeListener(name, fn) { listeners[name] = (listeners[name] || []).filter((f) => f !== fn); },
            async emit(name, ...args) { for (const fn of listeners[name] || []) await fn(...args); },
        },
        event_types: new Proxy({}, { get: (_, k) => String(k) }),
        swipe: { state: () => st.swipeState, to: (...args) => { swipes.push(args); return Promise.resolve(); } },
        getCurrentChatId() { return 'chat'; },
        getRequestHeaders() { return {}; },
        stopGeneration() {},
    }, { get: (t, k) => (k in t ? t[k] : () => undefined) });
    const document = emptyElement({
        body, head: emptyElement(), documentElement: emptyElement(),
        querySelector(sel) { return sel === '#mes_stop' ? stop : sel === '#send_textarea' ? textarea : null; },
        getElementById() { return null; }, createElement() { return emptyElement(); },
    });
    const jQuery = (sel) => ({ trigger(ev) { clicks.push(sel + ':' + ev); }, on() {} });
    const sandbox = {
        document, console,
        setTimeout: c.setTimeout, clearTimeout: c.clearTimeout,
        setInterval: () => 0, clearInterval() {},
        performance: { now: c.now }, Date: { now: c.now },
        location: { href: 'http://192.0.2.1:8000/' },
        URL, Promise, JSON, Object, Array, String, Number, Error, Math, Event: class {}, Uint8Array, TextDecoder,
        MutationObserver: class { constructor(fn) { this.fn = fn; observers.push(this); } observe(el, o) { this.el = el; this.opts = o; } disconnect() {} },
        PerformanceObserver: class { constructor(fn) { this.fn = fn; } observe() { requests.add(this); } disconnect() { requests.delete(this); } },
        fetch: () => Promise.resolve({ ok: true, json: () => Promise.resolve([]) }),
        getComputedStyle: () => ({ getPropertyValue: () => '' }),
        requestAnimationFrame: (fn) => c.setTimeout(fn, 16),
        importModule: async (url) => MODULES[new URL(url).pathname] || script,
        SillyTavern: { getContext: () => ctx },
        TravelingTavern: { postMessage: (m) => posted.push(JSON.parse(m)) },
        __jq: jQuery,
    };
    sandbox.globalThis = sandbox;
    const context = vm.createContext(sandbox);
    vm.runInContext('window = globalThis; window.addEventListener = function(){}; window.removeEventListener = function(){}; window.innerHeight = 800; window.innerWidth = 400; window.jQuery = __jq;', context);
    run(context, 'st-selectors.js');
    run(context, 'bridge.js');
    const fire = (el) => observers.filter((o) => o.el === el).forEach((o) => o.fn([]));
    return {
        c, posted, clicks, swipes, st, textarea, script, ctx,
        bridge: () => context.window.__ttBridge,
        /** A request of the page that started [ago] ms ago is over. */
        request(path, responseStatus, ago = 0) { [...requests].forEach((o) => o.fn({ getEntries: () => [{ name: 'http://192.0.2.1:8000' + path, startTime: c.now() - ago, responseStatus }] })); },
        bodyObserved: () => observers.some((o) => o.el === body),
        setStop(shown) { stop.style.display = shown ? 'flex' : 'none'; fire(stop); },
        setFlag(name, on) { if (on) body.setAttribute(name, 'true'); else body.removeAttribute(name); fire(body); },
        stuckPosts: () => posted.filter((m) => m.type === 'pageStuck').map((m) => m.cause),
        results: () => posted.filter((m) => m.type === 'chatResult'),
    };
}

async function boot() {
    const t = setUp();
    await t.c.advance(10);
    assert.ok(t.bridge(), 'bridge installed');
    assert.ok(t.bodyObserved(), 'body flags observed');
    return t;
}

/** SillyTavern after Stop on a swipe whose save never answers: Stop hidden, data-swiping stays. */
async function stopOnSwipeWithStuckSave(t) {
    t.st.swipeState = 'swiping';
    t.setFlag('data-swiping', true);
    t.setFlag('data-generating', true);
    t.setStop(true);
    await t.c.advance(5000);
    t.setStop(false);
    t.setFlag('data-generating', false);
}

// -- Stuck detection

test('when Send and Stop stay hidden too long, the app is told once, and again when the save ends', async () => {
    const t = await boot();
    await stopOnSwipeWithStuckSave(t);
    await t.c.advance(STUCK_MS - 1);
    assert.deepEqual(t.stuckPosts(), [], 'nothing before the bound');
    await t.c.advance(1);
    assert.deepEqual(t.stuckPosts(), ['reply']);
    await t.c.advance(STUCK_MS * 3);
    assert.deepEqual(t.stuckPosts(), ['reply'], 'reported once, no polling');

    t.st.swipeState = 'none';
    t.setFlag('data-swiping', false);
    assert.deepEqual(t.stuckPosts(), ['reply', null]);
});

test('a save that ends before the bound reports nothing and leaves no timer', async () => {
    const t = await boot();
    await stopOnSwipeWithStuckSave(t);
    await t.c.advance(STUCK_MS - 5000);
    t.st.swipeState = 'none';
    t.setFlag('data-swiping', false);
    await t.c.advance(STUCK_MS * 2);
    assert.deepEqual(t.stuckPosts(), []);
});

test('a normal reply (Stop shown the whole time) is never stuck', async () => {
    const t = await boot();
    t.setFlag('data-generating', true);
    t.setStop(true);
    await t.c.advance(STUCK_MS * 4);
    t.setStop(false);
    t.setFlag('data-generating', false);
    await t.c.advance(STUCK_MS * 2);
    assert.deepEqual(t.stuckPosts(), []);
});

test('when Stop shows again the page no longer counts as stuck, and a later time is counted anew', async () => {
    const t = await boot();
    await stopOnSwipeWithStuckSave(t);
    await t.c.advance(STUCK_MS);
    assert.deepEqual(t.stuckPosts(), ['reply']);
    t.setStop(true);
    assert.deepEqual(t.stuckPosts(), ['reply', null]);
    t.setStop(false);
    await t.c.advance(STUCK_MS);
    assert.deepEqual(t.stuckPosts(), ['reply', null, 'reply']);
});

test('a page that SillyTavern marks as generating without showing Stop counts as stuck too', async () => {
    const t = await boot();
    t.setFlag('data-generating', true);
    await t.c.advance(STUCK_MS);
    assert.deepEqual(t.stuckPosts(), ['reply']);
    t.setFlag('data-generating', false);
    assert.deepEqual(t.stuckPosts(), ['reply', null]);
});

// -- Busy check before the click

test("a message answers busy and isn't typed in while SillyTavern would ignore it", async () => {
    for (const make of [
        (t) => t.setFlag('data-swiping', true),
        (t) => t.setFlag('data-generating', true),
        (t) => t.setStop(true),
        (t) => { t.st.swipeState = 'swiping'; },
        (t) => { t.st.swipeState = 'editing'; },
    ]) {
        const t = await boot();
        make(t);
        t.bridge().sendMessage('r1', 'Good morning', null);
        assert.deepEqual(t.results(), [{ type: 'chatResult', v: 1, requestId: 'r1', ok: false, error: 'busy' }]);
        assert.equal(t.textarea.value, '', 'textarea untouched');
        assert.deepEqual(t.clicks, [], 'Send not clicked');
    }
});

test('a message is typed in and sent when SillyTavern is idle', async () => {
    const t = await boot();
    t.bridge().sendMessage('r1', 'Good morning', null);
    assert.equal(t.results()[0].ok, true);
    assert.equal(t.textarea.value, 'Good morning');
    assert.deepEqual(t.clicks, ['#send_but:click']);
});

test('Regenerate and Continue answer busy while swiping, and run when idle', async () => {
    const t = await boot();
    t.setFlag('data-swiping', true);
    t.bridge().messageAction('r1', 1, 'd1', 'regenerate', null);
    t.bridge().messageAction('r2', 1, 'd1', 'continue', null);
    await t.c.advance(10);
    assert.deepEqual(t.results().map((r) => [r.requestId, r.ok, r.error]), [['r1', false, 'busy'], ['r2', false, 'busy']]);
    assert.deepEqual(t.swipes, []);
    assert.deepEqual(t.clicks, []);

    t.setFlag('data-swiping', false);
    t.bridge().messageAction('r3', 1, 'd1', 'regenerate', null);
    await t.c.advance(31000);
    t.bridge().messageAction('r4', 1, 'd1', 'continue', null);
    await t.c.advance(10);
    assert.deepEqual(t.results().slice(2).map((r) => [r.requestId, r.ok]), [['r3', true], ['r4', true]]);
    assert.equal(t.swipes.length, 1);
    assert.deepEqual(t.clicks, ['#option_continue:click']);
});

test('other message actions are blocked only while a reply is written', async () => {
    const t = await boot();
    t.setFlag('data-swiping', true);
    t.bridge().messageAction('r1', 1, 'd1', 'copy', null);
    await t.c.advance(10);
    assert.equal(t.results()[0].ok, true);
});

// -- The last reply is still being saved: SillyTavern shows Send again before that

const SAVING = {
    'a save runs': (t) => { t.script.isChatSaving = true; },
    'a send is still in progress': (t) => { t.script.is_send_press = true; },
    'the streamed reply has ended and its save has not begun': async (t) => {
        t.script.streamingProcessor = { isFinished: true };
        t.setStop(true);
        t.setStop(false);
    },
};
for (const [name, make] of Object.entries(SAVING)) {
    test(name + ': Send, Regenerate, Continue, the snackbar and Write for me answer busy and touch nothing', async () => {
        const t = await boot();
        t.textarea.value = 'before';
        await make(t);
        t.bridge().sendMessage('send', 'Good morning', null);
        t.bridge().sendMessage('command', '/echo hi', null);
        t.bridge().messageAction('regenerate', 1, 'd1', 'regenerate', null);
        t.bridge().messageAction('continue', 1, 'd1', 'continue', null);
        t.bridge().impersonate('write', null);
        t.ctx.chat.pop();
        t.bridge().regenerateReply('snackbar', null);
        await t.c.advance(10);
        assert.deepEqual(t.results().map((r) => [r.requestId, r.ok, r.error]),
            ['send', 'command', 'regenerate', 'continue', 'write', 'snackbar'].map((id) => [id, false, 'busy']));
        assert.equal(t.textarea.value, 'before');
        assert.deepEqual(t.clicks, []);
        assert.deepEqual(t.swipes, []);
    });
}

test('after the save a new tap sends, and the refused message is never sent by itself', async () => {
    const t = await boot();
    t.script.isChatSaving = true;
    t.bridge().sendMessage('r1', 'Good morning', null);
    t.script.isChatSaving = false;
    await t.c.advance(120000);
    assert.deepEqual(t.clicks, []);
    t.bridge().sendMessage('r2', 'Good morning', null);
    assert.equal(t.results()[1].ok, true);
    assert.deepEqual(t.clicks, ['#send_but:click']);
});

test('copy and edit still work while a save runs', async () => {
    const t = await boot();
    t.script.isChatSaving = true;
    t.bridge().messageAction('r1', 1, 'd1', 'copy', null);
    await t.c.advance(10);
    assert.equal(t.results()[0].ok, true);
});

// -- A chat SillyTavern could not load (1.20)

test("in a chat that couldn't be loaded every action answers notLoaded, and the app is told that the chat is stuck", async () => {
    const t = await boot();
    t.script.chatLoadFailed = true;
    t.textarea.value = 'before';
    t.bridge().sendMessage('send', 'Good morning', null);
    t.bridge().messageAction('regenerate', 1, 'd1', 'regenerate', null);
    t.bridge().messageAction('delete', 1, 'd1', 'delete', null);
    t.bridge().impersonate('write', null);
    t.bridge().regenerateReply('snackbar', null);
    await t.c.advance(10);
    assert.deepEqual(t.results().map((r) => [r.requestId, r.ok, r.error]),
        ['send', 'regenerate', 'delete', 'write', 'snackbar'].map((id) => [id, false, 'notLoaded']));
    assert.equal(t.textarea.value, 'before');
    assert.deepEqual([t.clicks, t.swipes], [[], []]);
    await t.c.advance(STUCK_MS);
    assert.deepEqual(t.stuckPosts(), ['chat']);
    await t.c.advance(120000);
    assert.deepEqual(t.stuckPosts(), ['chat']);
});

test("SillyTavern 1.19, which doesn't report a failed load, works as before", async () => {
    const t = await boot();
    assert.equal('chatLoadFailed' in t.script, false);
    t.bridge().sendMessage('r1', 'Good morning', null);
    assert.equal(t.results()[0].ok, true);
});

test('when Send was refused because of a save that never ends, Refresh is offered until that save ends', async () => {
    const t = await boot();
    t.script.isChatSaving = true;
    await t.c.advance(120000);
    assert.deepEqual(t.stuckPosts(), [], 'slow, but nobody waits for it');
    t.bridge().sendMessage('r1', 'Good morning', null);
    await t.c.advance(29000);
    assert.deepEqual(t.stuckPosts(), []);
    await t.c.advance(2000);
    assert.deepEqual(t.stuckPosts(), ['reply']);
    t.script.isChatSaving = false;
    await t.c.advance(1500);
    assert.deepEqual(t.stuckPosts(), ['reply', null]);
});

test("two short saves in a row don't count as one long one", async () => {
    const t = await boot();
    t.script.isChatSaving = true;
    t.bridge().sendMessage('r1', 'Good morning', null);
    await t.c.advance(20000);
    t.script.isChatSaving = false;
    await t.c.advance(1500);
    t.script.isChatSaving = true;
    t.bridge().sendMessage('r2', 'Good morning', null);
    await t.c.advance(20000);
    assert.deepEqual(t.stuckPosts(), []);
});

test("in a chat that couldn't be loaded, Start new chat and the page scripts say so, and Refresh is offered", async () => {
    const t = await boot();
    t.script.chatLoadFailed = true;
    t.bridge().newChat('new', false, null);
    assert.equal(t.results()[0].error, 'notLoaded');
    await t.c.advance(31000);
    assert.deepEqual(t.stuckPosts(), ['chat']);
});

test('a second Send or a Regenerate before SillyTavern has read the first message leaves that message alone', async () => {
    const t = await boot();
    t.bridge().sendMessage('r1', 'first', null);
    await t.c.advance(3000);
    t.bridge().sendMessage('r2', 'ok', null);
    t.bridge().messageAction('r3', 1, 'd1', 'regenerate', null);
    assert.deepEqual(t.results().map((r) => [r.requestId, r.ok, r.error]), [['r1', true, undefined], ['r2', false, 'busy'], ['r3', false, 'busy']]);
    assert.equal(t.textarea.value, 'first');
    assert.deepEqual([t.clicks, t.swipes], [['#send_but:click'], []]);
    assert.deepEqual(t.stuckPosts(), []);
    await t.c.advance(40000);
    t.bridge().sendMessage('r4', 'ok', null);
    assert.equal(t.results().at(-1).error, 'busy', 'still unread after 30 s: never replaced');
    assert.equal(t.textarea.value, 'first');
    assert.deepEqual(t.stuckPosts(), ['reply'], 'and Refresh is offered');
    // SillyTavern reads it after all.
    t.textarea.value = ''; t.setStop(true); await t.c.advance(2000);
    assert.deepEqual(t.stuckPosts(), ['reply', null]);
    assert.deepEqual(t.clicks, ['#send_but:click'], 'never sent by itself');
});

test('a Send whose check of the server failed blocks nothing, and one that worked still does', async () => {
    const t = await boot();
    t.bridge().sendMessage('r1', 'first', null);
    await t.c.advance(2000); t.request('/api/ping', 200, 1500); t.request('/api/other', 500); t.request('/api/ping?extend=1', 0);
    t.bridge().sendMessage('r2', 'ok', null);
    assert.equal(t.results().at(-1).error, 'busy');
    t.request('/api/ping', 0, 1000);
    t.bridge().sendMessage('r3', 'ok', null);
    assert.equal(t.results().at(-1).ok, true);
    assert.equal(t.textarea.value, 'ok');
    await t.c.advance(120000);
    assert.deepEqual(t.stuckPosts(), []);
});
