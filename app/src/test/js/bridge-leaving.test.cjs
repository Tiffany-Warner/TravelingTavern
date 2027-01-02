// What is new in a chat is saved, and what was sent stays with its chat, when the connection is slow or breaks and another chat is opened.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const HARBOR = 'Harbor.png';

async function openKai(options) {
    const app = await openSillyTavern(options);
    await app.open(KAI);
    return app;
}
const saved = (app, chatFile = 'Kai - 1', id = KAI) => app.server.chats[id][chatFile].slice(1);
const texts = (messages) => messages.map((message) => message.mes);
const isOpen = (app, id) => app.st.characters[app.st.characterId].avatar === id;

/** A save of the open chat that takes [ms] has begun. */
async function slowSave(app, ms) {
    app.server.slow['/api/chats/save'] = ms;
    app.st.saveChat();
    await app.wait(50);
    app.server.slow['/api/chats/save'] = 10;
}

// -- A change while the chat is being saved

for (const [name, action, check] of [
    ['hidden', 'hide', (messages) => messages[1].is_system === true],
    ['deleted', 'delete', (messages) => messages.length === 2],
]) {
    test(`a message ${name} during a slow save is saved after it`, async () => {
        const app = await openKai();
        await slowSave(app, 5000);
        assert.deepEqual(await app.ask('messageAction', [1, '2', action, KAI]), { ok: true });
        await app.wait(10000);
        assert.equal(check(saved(app)), true);
        assert.deepEqual(app.errors(), []);
    });
}

test('another chat opens only once such a change is saved', async () => {
    const app = await openKai();
    await slowSave(app, 5000);
    app.call('messageAction', 1, '2', 'delete', KAI);
    await app.open(HARBOR);
    await app.wait(10000);
    assert.equal(isOpen(app, HARBOR), true);
    assert.equal(saved(app).length, 2);
});

test("when the app comes back during such a save, the chat isn't read again from the old file", async () => {
    const app = await openKai();
    await slowSave(app, 5000);
    app.call('messageAction', 1, '2', 'delete', KAI);
    app.bridge.reloadChat(false, false);
    await app.wait(20000);
    assert.equal(app.st.chat.length, 2);
    assert.equal(saved(app).length, 2);
});

test("a change that SillyTavern saved itself isn't saved a second time", async () => {
    const app = await openKai();
    const before = app.server.asked('/api/chats/save').length;
    app.call('messageAction', 1, '2', 'hide', KAI);
    await app.wait(10000);
    assert.equal(app.server.asked('/api/chats/save').length, before + 1);
});

// -- A chat whose last save failed

/** Kai's chat has a reply that couldn't be saved. */
async function withUnsavedReply() {
    const app = await openKai();
    app.call('sendMessage', 'Hello?', KAI);
    await app.wait(3000);
    app.server.down['/api/chats/save'] = 500;
    await app.wait(20000);
    assert.equal(texts(app.st.chat).at(-1), 'A new reply.');
    assert.equal(texts(saved(app)).at(-1), 'Hello?');
    return app;
}

test('a reply whose save failed is saved before another chat opens', async () => {
    const app = await withUnsavedReply();
    app.server.down = {};
    await app.open(HARBOR);
    assert.equal(isOpen(app, HARBOR), true);
    assert.equal(texts(saved(app)).at(-1), 'A new reply.');
});

test("a chat that still can't be saved stays open and the app is told, and the user can leave it all the same", async () => {
    const app = await withUnsavedReply();
    await app.open(HARBOR);
    assert.equal(isOpen(app, KAI), true);
    assert.equal(texts(app.st.chat).at(-1), 'A new reply.');
    assert.equal(app.posted('error').at(-1).source, 'unsavedChat');
    app.call('selectCharacter', HARBOR, null, false, true);
    await app.wait(5000);
    assert.equal(isOpen(app, HARBOR), true);
});

test('New chat saves such a reply first, and starts nothing when it cannot', async () => {
    const app = await withUnsavedReply();
    assert.deepEqual(await app.ask('newChat', [false, KAI], 5000), { ok: false, error: 'unsaved' });
    assert.equal(texts(app.st.chat).at(-1), 'A new reply.');
    app.server.down = {};
    assert.deepEqual(await app.ask('newChat', [false, KAI], 5000), { ok: true });
    assert.equal(texts(saved(app)).at(-1), 'A new reply.');
});

test('Restart chat works without that save, since it deletes the chat', async () => {
    const app = await withUnsavedReply();
    app.server.down = {};
    const before = app.server.asked('/api/chats/save').length;
    assert.deepEqual(await app.ask('newChat', [true, KAI], 5000), { ok: true });
    assert.equal(app.server.asked('/api/chats/save').length, before + 1, "only the new chat's own");
});

// -- A message that SillyTavern hasn't taken yet

test('a message goes to the chat it was sent in, also when another one is opened before SillyTavern has read it', async () => {
    const app = await openKai();
    app.server.slow['/api/ping'] = 4000;
    app.call('sendMessage', 'Hello?', KAI);
    await app.wait(500);
    app.call('selectCharacter', HARBOR, null, false);
    await app.wait(60000);
    assert.equal(texts(saved(app)).includes('Hello?'), true);
    assert.equal(texts(saved(app, 'Harbor - 1', HARBOR)).includes('Hello?'), false);
});

test("Regenerate under the user's own message, then another chat: that chat keeps its last reply", async () => {
    const app = await openKai({ setUp: (server) => { server.chats[KAI]['Kai - 1'].pop(); } });
    app.server.slow['/api/ping'] = 4000;
    app.call('messageAction', 1, '2', 'regenerate', KAI);
    await app.wait(500);
    app.call('selectCharacter', HARBOR, null, false);
    await app.wait(60000);
    assert.equal(texts(saved(app, 'Harbor - 1', HARBOR)).at(-1), 'At sea.');
});

test('New chat waits for a message that is on its way', async () => {
    const app = await openKai();
    app.server.slow['/api/ping'] = 4000;
    app.call('sendMessage', 'Hello?', KAI);
    await app.wait(500);
    assert.deepEqual(await app.ask('newChat', [false, KAI]), { ok: false, error: 'busy' });
    await app.wait(60000);
    assert.equal(texts(saved(app)).includes('Hello?'), true);
});

test("text that SillyTavern never takes doesn't block other chats for good, and the app is told that the chat didn't open", async () => {
    const app = await openKai();
    app.server.slow['/api/ping'] = 600000;
    app.call('sendMessage', 'Hello?', KAI);
    await app.wait(500);
    app.call('selectCharacter', HARBOR, null, false);
    await app.wait(40000);
    assert.equal(app.posted('error').at(-1).source, 'selectCharacter');
});

const states = (app) => app.posted('sendState').map(({ v, type, ...rest }) => rest);
const WAITING = { state: 'waiting', text: 'Hello?', characterId: KAI, chatFile: 'Kai - 1' };

test('the app hears that a message waits, and that SillyTavern has taken it', async () => {
    const app = await openKai();
    app.call('sendMessage', 'Hello?', KAI);
    await app.wait(3000);
    assert.deepEqual(states(app), [WAITING, { state: 'taken' }]);
});

test('a message that SillyTavern gives up on goes back to the app, and is not left in its field', async () => {
    const app = await openKai();
    app.server.down['/api/ping'] = 0;
    app.call('sendMessage', 'Hello?', KAI);
    await app.wait(3000);
    assert.deepEqual(states(app), [WAITING, { state: 'failed' }]);
    assert.equal(app.dom.document.querySelector('#send_textarea').value, '');
    assert.equal(app.server.replies, 0);
});
