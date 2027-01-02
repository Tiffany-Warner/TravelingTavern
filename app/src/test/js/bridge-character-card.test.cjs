// Every text field of a character's card on its way to SillyTavern and back, the change of an old card to the new format, and a new name.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const vm = require('node:vm');
const { emptyElement, plain, run } = require('./page.cjs');

const NASTY = 'She said "hi" \\ back\n{{char}} | {{user}} 🍞';

const v2 = (over = {}) => ({
    spec: 'chara_card_v3', name: 'Ash', description: 'D', first_mes: 'F', personality: 'P', scenario: 'S', tags: ['a', 'b c'],
    data: {
        creator_notes: 'N', system_prompt: 'SP', post_history_instructions: 'PH', creator: 'me', character_version: '1.0',
        extensions: { depth_prompt: { prompt: 'R', depth: 2, role: 'user' }, other: { kept: true } },
    },
    ...over,
});

/** [file]: the card on the server. [open]: the avatar of the open character. Log: every write, in order. */
function setUp({ file, open, getFails = false, mergeStatus = 200, updateReturns, lazy = false, uploadStatus, merges = true, part } = {}) {
    const posted = [], log = [], names = [], handlers = {}, held = [];
    const served = () => ({ ...plain(file), avatar: 'Ash.png', json_data: JSON.stringify(file) });
    const listed = lazy ? { avatar: 'Ash.png', name: file.name, shallow: true, data: {} } : served();
    const characters = [{ avatar: 'Bob.png', name: 'Bob', data: {}, json_data: '{"spec":"chara_card_v2"}' }, listed];
    const reads = [];
    const commands = {
        'char-update': {
            callback: async (args) => {
                log.push(['update', plain(args)]);
                if (args.name) file.name = args.name;
                characters[1] = served();
                return updateReturns === undefined ? args.char : updateReturns;
            },
        },
    };
    const ctx = new Proxy({
        characters, characterId: open === undefined ? undefined : characters.findIndex((c) => c.avatar === open),
        chat: [], chatMetadata: {}, SlashCommandParser: { commands },
        eventSource: { on(e, f) { (handlers[e] ||= []).push(f); }, removeListener() {}, async emit() {} },
        event_types: new Proxy({}, { get: (_, k) => String(k) }),
        getRequestHeaders() { return {}; }, getCurrentChatId() { return 'chat'; },
        async getOneCharacter(id) { reads.push(id); if (ctx.holdReads === true) await new Promise((r) => held.push(r)); if (!getFails) characters[characters.findIndex((c) => c.avatar === id)] = served(); },
    }, { get: (t, k) => (k in t ? t[k] : () => undefined) });
    const window = { SillyTavern: { getContext: () => ctx }, TravelingTavern: { postMessage: (m) => posted.push(JSON.parse(m)) } };
    const fetch = async (path, init) => {
        if (path === '/api/characters/merge-attributes') {
            const body = JSON.parse(init.body);
            log.push(['merge', body]);
            if (mergeStatus === 200 && merges && body.data && 'alternate_greetings' in body.data) file.data = { ...file.data, ...body.data };
            return { ok: mergeStatus === 200, status: mergeStatus, json: async () => ({}) };
        }
        if (path === '/api/characters/create') {
            log.push(['create', JSON.parse(init.body)]);
            return { ok: true, text: async () => 'New.png' };
        }
        return { ok: true, json: async () => [] };
    };
    const observers = [];
    const sandbox = {
        window, document: emptyElement({ body: emptyElement(), head: emptyElement(), documentElement: emptyElement(), getElementById() { return null; }, createElement() { return emptyElement(); } }),
        console, setTimeout: (f, ms) => { const t = setTimeout(f, ms); t.unref(); return t; }, clearTimeout, setInterval: () => 0, clearInterval() {},
        performance: { now: () => 0 }, Date, location: { href: 'http://192.0.2.1:8000/', origin: 'http://192.0.2.1:8000' },
        URL, Promise, JSON, Object, Array, String, Number, Error, TypeError, Math, Event: class {}, Uint8Array, TextDecoder,
        MutationObserver: class { observe() {} disconnect() {} },
        PerformanceObserver: class {
            constructor(cb) { this.cb = cb; observers.push(this); } disconnect() {}
            observe() {
                if (uploadStatus) this.cb({ getEntries: () => [{ name: 'http://192.0.2.1:8000/api/characters/edit-avatar', startTime: 1, responseStatus: uploadStatus }] });
            }
        },
        fetch, getComputedStyle: () => ({ getPropertyValue: () => '' }), requestAnimationFrame: () => 0,
        importModule: (url) => Promise.resolve(url.endsWith('/script.js') ? { setCharacterName: (n) => names.push(n) } : {}),
    };
    Object.assign(sandbox, { SillyTavern: window.SillyTavern, TravelingTavern: window.TravelingTavern });
    const context = vm.createContext(sandbox);
    vm.runInContext('window = globalThis; window.addEventListener = function(){}; window.removeEventListener = function(){}; window.innerHeight = 800; window.innerWidth = 400; window.SillyTavern = SillyTavern; window.TravelingTavern = TravelingTavern; window.jQuery = function(){ return { trigger(){}, on(){} }; };', context);
    run(context, 'st-selectors.js');
    if (part) context.window.__ttBridgeParts = [() => part];
    run(context, 'bridge.js');
    return { posted, log, names, reads, characters, ctx, handlers, held, bridge: context.window.__ttBridge, writes: () => log.map((w) => w[0]) };
}

async function answer(t, type) {
    for (let i = 0; i < 100; i++) {
        const result = t.posted.find((m) => m.type === type && m.requestId === 'r1');
        if (result) return result;
        await new Promise((r) => setImmediate(r));
    }
    throw new Error('no ' + type);
}
const update = (t, fields) => { t.bridge.updateCharacter('r1', 'Ash.png', fields); return answer(t, 'characterResult'); };
const read = (t) => { t.bridge.requestCharacterCard('r1', 'Ash.png'); return answer(t, 'characterCard'); };

const ARGS = {
    name: 'name', description: 'description', firstMessage: 'firstMessage', personality: 'personality', scenario: 'scenario',
    reminder: 'depthPrompt', reminderDepth: 'depthPromptDepth', reminderFrom: 'depthPromptRole', startInstructions: 'systemPrompt',
    endInstructions: 'postHistoryInstructions', notes: 'creatorNotes', tags: 'tags', madeBy: 'creator', version: 'characterVersion',
    exampleChats: 'messageExamples',
};

/** The names of the same fields in the request that creates a character. */
const NEW = {
    name: 'ch_name', description: 'description', firstMessage: 'first_mes', personality: 'personality', scenario: 'scenario',
    reminder: 'depth_prompt_prompt', reminderDepth: 'depth_prompt_depth', reminderFrom: 'depth_prompt_role', startInstructions: 'system_prompt',
    endInstructions: 'post_history_instructions', notes: 'creator_notes', tags: 'tags', madeBy: 'creator', version: 'character_version',
    exampleChats: 'mes_example',
};

test('create sends every field under its name, exactly as typed', async () => {
    const t = setUp({ file: v2() });
    const fields = Object.fromEntries(Object.keys(ARGS).map((f) => [f, f + NASTY]));
    t.bridge.createCharacter('r1', fields);
    assert.equal((await answer(t, 'characterResult')).avatar, 'New.png');
    const expected = Object.fromEntries(Object.entries(NEW).map(([f, a]) => [a, f + NASTY]));
    assert.deepEqual(t.log, [['create', expected]]);
});

for (const [field, arg] of Object.entries(ARGS)) {
    test(`update of only ${field} sends only ${arg}`, async () => {
        const t = setUp({ file: v2() });
        assert.equal((await update(t, { [field]: NASTY })).ok, true);
        assert.deepEqual(t.log, [['update', { [arg]: NASTY, char: 'Ash.png', avatarPromptResize: 'false' }]]);
        assert.deepEqual(t.reads, []);
    });
}

test('an empty string is sent, so the field is cleared', async () => {
    const t = setUp({ file: v2() });
    await update(t, { scenario: '' });
    assert.equal(t.log[0][1].scenario, '');
});

test('a blank name is refused before anything is written, on create and update', async () => {
    const t = setUp({ file: v2({ spec: undefined }) });
    assert.equal((await update(t, { name: '  ', scenario: 'x' })).ok, false);
    assert.deepEqual(t.log, []);
    const c = setUp({ file: v2() });
    c.bridge.createCharacter('r1', { name: ' ' });
    assert.equal((await answer(c, 'characterResult')).ok, false);
    assert.deepEqual(c.log, []);
});

test('an old V1 card is made V2 with all its data before an edit, from a fresh read', async () => {
    const file = v2({ spec: undefined });
    const t = setUp({ file });
    assert.equal((await update(t, { startInstructions: 'x' })).ok, true);
    assert.deepEqual(t.writes(), ['merge', 'update']);
    assert.deepEqual(t.log[0][1], { spec: 'chara_card_v2', spec_version: '2.0', data: file.data, avatar: 'Ash.png' });
    assert.deepEqual(t.reads, ['Ash.png']);
});

test('a card that became V2 elsewhere since the page read it is not rewritten', async () => {
    const file = v2({ spec: undefined });
    const t = setUp({ file });
    file.spec = 'chara_card_v2';
    await update(t, { scenario: 'x' });
    assert.deepEqual(t.writes(), ['update']);
});

test('a card that is only partly loaded is read in full first, and is made V2 if it turns out to be V1', async () => {
    const t = setUp({ file: v2({ spec: undefined }), lazy: true });
    await update(t, { scenario: 'x' });
    assert.deepEqual(t.writes(), ['merge', 'update']);
});

test('when the V1 write or the read before it fails, nothing else is written', async () => {
    const merge = setUp({ file: v2({ spec: undefined }), mergeStatus: 500 });
    assert.equal((await update(merge, { scenario: 'x' })).ok, false);
    assert.deepEqual(merge.writes(), ['merge']);
    const get = setUp({ file: v2({ spec: undefined }), getFails: true });
    assert.equal((await update(get, { scenario: 'x' })).ok, false);
    assert.deepEqual(get.writes(), []);
});

test('clearing the notes also clears the old V1 notes when the card has any', async () => {
    const t = setUp({ file: v2({ creatorcomment: 'old' }) });
    await update(t, { notes: '' });
    assert.deepEqual(t.log[0], ['merge', { creatorcomment: '', avatar: 'Ash.png' }]);
    assert.deepEqual(t.writes(), ['merge', 'update']);
    const changed = setUp({ file: v2({ creatorcomment: 'old' }) });
    await update(changed, { notes: 'new' });
    assert.deepEqual(changed.writes(), ['update']);
    const none = setUp({ file: v2() });
    await update(none, { notes: '' });
    assert.deepEqual(none.writes(), ['update']);
});

test('a rename gives the page the new name only for the open character', async () => {
    const open = setUp({ file: v2(), open: 'Ash.png' });
    assert.equal((await update(open, { name: 'Ashley' })).avatar, 'Ash.png');
    assert.deepEqual(open.names, ['Ashley']);
    const other = setUp({ file: v2(), open: 'Bob.png' });
    await update(other, { name: 'Ashley' });
    assert.deepEqual(other.names, []);
    const none = setUp({ file: v2() });
    await update(none, { name: 'Ashley' });
    assert.deepEqual(none.names, []);
    const noRename = setUp({ file: v2(), open: 'Ash.png' });
    await update(noRename, { scenario: 'x' });
    assert.deepEqual(noRename.names, []);
});

test('a failed rename leaves the page name alone; a failed picture after it does not', async () => {
    const failed = setUp({ file: v2(), open: 'Ash.png', updateReturns: '' });
    assert.equal((await update(failed, { name: 'Ashley' })).ok, false);
    assert.deepEqual(failed.names, []);
    const picture = setUp({ file: v2(), open: 'Ash.png', uploadStatus: 500 });
    assert.equal((await update(picture, { name: 'Ashley', picture: 'data:image/png;base64,AA==' })).ok, false);
    assert.deepEqual(picture.names, ['Ashley']);
});

test('a rename in the app keeps the old name; it never fails the rename', async () => {
    const kept = []; const pictures = (keepOldName) => ({ actions: {}, pictureProfiles: { keepOldName } });
    const t = setUp({ file: v2(), part: pictures((...a) => kept.push(a)) }); assert.equal((await update(t, { name: 'Ashley' })).ok, true); assert.deepEqual(kept, [['Ash.png', 'Ash', 'Ashley']]);
    const lazy = setUp({ file: v2(), lazy: true, getFails: false, part: pictures((...a) => kept.push(a)) }); await update(lazy, { name: 'B' }); assert.deepEqual(kept[1], ['Ash.png', 'Ash', 'B']);
    await update(setUp({ file: v2(), part: pictures((...a) => kept.push(a)) }), { scenario: 'x' }); assert.equal((await update(setUp({ file: v2(), updateReturns: '', part: pictures((...a) => kept.push(a)) }), { name: 'C' })).ok, false); assert.equal(kept.length, 2);
    assert.equal((await update(setUp({ file: v2(), part: pictures(() => { throw new Error('x'); }) }), { name: 'C' })).ok, true); assert.equal((await update(setUp({ file: v2() }), { name: 'C' })).ok, true);
});

test('the card is read with every field as text', async () => {
    const { type, v, requestId, ...card } = await read(setUp({ file: v2() }));
    assert.deepEqual(card, {
        ok: true, name: 'Ash', description: 'D', firstMessage: 'F', personality: 'P', scenario: 'S', reminder: 'R', reminderDepth: '2',
        reminderFrom: 'user', startInstructions: 'SP', endInstructions: 'PH', notes: 'N', tags: 'a, b c', madeBy: 'me', version: '1.0',
        exampleChats: '', otherGreetings: [], lorebookEntries: 0,
    });
});

test('missing fields read as empty, a depth of 0 stays 0, and V1 notes are used when the newer ones are missing', async () => {
    const empty = await read(setUp({ file: { spec: 'chara_card_v2', name: 'Ash', creatorcomment: 'old' } }));
    assert.equal(empty.ok, true);
    assert.deepEqual([empty.reminder, empty.reminderDepth, empty.reminderFrom, empty.tags, empty.startInstructions, empty.scenario], ['', '', '', '', '', '']);
    assert.equal(empty.notes, 'old');
    const file = v2(); file.data.extensions.depth_prompt.depth = 0;
    assert.equal((await read(setUp({ file }))).reminderDepth, '0');
});

const greet = (t, list) => { t.bridge.saveOtherGreetings('r1', 'Ash.png', list); return answer(t, 'characterResult'); };

test('saving greetings sends only the greetings, exactly as typed, and is ok when the card holds them afterwards', async () => {
    const t = setUp({ file: v2() });
    assert.deepEqual(plain(await greet(t, [NASTY, 'b'])).avatar, 'Ash.png');
    assert.deepEqual(t.log, [['merge', { avatar: 'Ash.png', data: { alternate_greetings: [NASTY, 'b'] } }]]);
    assert.deepEqual(t.reads, ['Ash.png']);
});

test('an empty list of greetings is saved too', async () => {
    const file = v2(); file.data.alternate_greetings = ['a'];
    const t = setUp({ file });
    assert.equal((await greet(t, [])).ok, true);
    assert.deepEqual(t.log[0][1].data, { alternate_greetings: [] });
});

test("saving greetings fails on an error, when the card kept other greetings, or when it can't be read again", async () => {
    assert.equal((await greet(setUp({ file: v2(), mergeStatus: 400 }), ['a'])).ok, false);
    const file = v2(); file.data.alternate_greetings = ['a', 'c'];
    for (const list of [['a'], ['a', 'b'], ['c', 'a'], []]) assert.equal((await greet(setUp({ file, merges: false }), list)).ok, false);
    assert.equal((await greet(setUp({ file: v2(), getFails: true }), ['a'])).ok, false);
});

test('a V1 card is made V2 before its greetings are written', async () => {
    const file = v2({ spec: undefined });
    const t = setUp({ file });
    const data = plain(file.data);
    await greet(t, ['a']);
    assert.deepEqual(t.log[0][1], { spec: 'chara_card_v2', spec_version: '2.0', data, avatar: 'Ash.png' });
    assert.deepEqual(t.log[1][1], { avatar: 'Ash.png', data: { alternate_greetings: ['a'] } });
    const failing = setUp({ file: v2({ spec: undefined }), mergeStatus: 500 });
    assert.equal((await greet(failing, ['a'])).ok, false);
    assert.equal(failing.log.length, 1);
});

test('greetings and examples are read as they are; greetings that are no list of texts read as null', async () => {
    const file = v2({ mes_example: '<START>\n' + NASTY }); file.data.alternate_greetings = [NASTY, ''];
    const card = await read(setUp({ file }));
    assert.deepEqual(plain(card.otherGreetings), [NASTY, '']);
    assert.equal(card.exampleChats, '<START>\n' + NASTY);
    for (const odd of ['text', { a: 1 }, ['a', 3]]) {
        const other = v2(); other.data.alternate_greetings = odd;
        assert.equal((await read(setUp({ file: other }))).otherGreetings, null);
    }
});

test('reading the open character again keeps the chat on screen; another character takes the server\'s', async () => {
    for (const [open, kept] of [['Ash.png', 'on screen'], ['Bob.png', 'before']]) {
        const t = setUp({ file: { ...v2(), chat: 'before' }, open }); t.characters[1].chat = 'on screen';
        await read(t); assert.deepEqual(t.reads, ['Ash.png']); assert.equal(t.characters[1].chat, kept);
    }
});

test('a read that arrives very late keeps the chat opened meanwhile, also while that one is still loading', async () => {
    const tick = async () => { for (let i = 0; i < 20; i++) await new Promise((r) => setImmediate(r)); };
    for (const loaded of [true, false]) {
        const t = setUp({ file: { ...v2(), chat: 'on the server' }, open: 'Ash.png' }); let file = 'A';
        t.ctx.getCurrentChatId = () => t.characters[1].chat;
        const announce = () => { t.ctx.chatMetadata = { integrity: file }; for (const f of t.handlers.CHAT_CHANGED) f(file); };
        t.characters[1].chat = 'A'; announce();
        t.ctx.holdReads = true; t.bridge.requestCharacterCard('late', 'Ash.png'); await tick(); assert.equal(t.held.length, 1);
        if (loaded) { t.ctx.holdReads = false; await read(t); assert.equal(t.characters[1].chat, 'A'); }
        file = 'B'; t.characters[1].chat = 'B'; t.ctx.chatMetadata = {}; if (loaded) announce();
        t.held[0](); await tick(); assert.equal(t.characters[1].chat, 'B', 'loaded: ' + loaded);
    }
});

test('two reads that overlap: the later one keeps the chat opened after the first, while that chat is still loading', async () => {
    const tick = async () => { for (let i = 0; i < 20; i++) await new Promise((r) => setImmediate(r)); };
    const t = setUp({ file: { ...v2(), chat: 'on the server' }, open: 'Ash.png' });
    t.ctx.getCurrentChatId = () => t.characters[1].chat;
    t.characters[1].chat = 'A'; t.ctx.chatMetadata = { integrity: 'A' }; for (const f of t.handlers.CHAT_CHANGED) f('A');
    t.ctx.holdReads = true; t.bridge.requestCharacterCard('late', 'Ash.png'); await tick(); t.bridge.requestCharacterCard('later', 'Ash.png'); await tick(); assert.equal(t.held.length, 2);
    t.held[0](); await tick(); assert.equal(t.characters[1].chat, 'A');
    t.characters[1].chat = 'B'; t.ctx.chatMetadata = {}; // SillyTavern opens B, whose messages are on their way
    t.held[1](); await tick(); assert.equal(t.characters[1].chat, 'B');
});

test('the chat announced for another character is never put in this one\'s card', async () => {
    const t = setUp({ file: { ...v2(), chat: 'on the server' }, open: 'Bob.png' });
    t.ctx.getCurrentChatId = () => 'Bob\'s'; t.ctx.chatMetadata = { integrity: 'b' }; for (const f of t.handlers.CHAT_CHANGED) f('b');
    // Ash is open now and has loaded, but nobody was told yet.
    t.ctx.characterId = 1; t.characters[1].chat = 'Ash\'s'; t.ctx.chatMetadata = { integrity: 'a' };
    await read(t); assert.equal(t.characters[1].chat, 'Ash\'s');
});
