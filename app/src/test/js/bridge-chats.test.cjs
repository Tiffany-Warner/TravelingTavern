// What changes, saves, opens or deletes a chat: bridge.js never saves a chat that isn't all there, never reads one again over
// something unsaved, and never touches another chat than the one the user meant.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { plain } = require('./page.cjs');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const HARBOR = 'Harbor.png';
const WHOLE = ["I'm Kai.", 'Where are we?', 'At sea.'];

async function openKai(options) {
    const app = await openSillyTavern(options);
    await app.open(KAI);
    app.st.pressed.length = 0;
    return app;
}
const texts = (app) => app.st.chat.map((message) => message.mes);
const saved = (app, chatFile = 'Kai - 1', id = KAI) => app.server.chats[id][chatFile].slice(1).map((message) => message.mes);
const files = (app, id = KAI) => Object.keys(app.server.chats[id] || {});

// -- One message

test('Delete removes the message that was tapped, and that is saved', async () => {
    const app = await openKai();
    assert.deepEqual(await app.ask('messageAction', [1, '2', 'delete', KAI], 5000), { ok: true });
    assert.deepEqual(saved(app), ["I'm Kai.", 'At sea.']);
});

test('Edit, Hide, Show and Branch press the buttons of the message that was tapped', async () => {
    const app = await openKai();
    for (const action of ['edit', 'hide', 'show', 'branch']) assert.deepEqual(await app.ask('messageAction', [1, '2', action, KAI]), { ok: true });
    assert.deepEqual(app.st.pressed, ['mes_edit 1', 'mes_hide 1', 'mes_unhide 1', 'mes_create_branch 1']);
});

/** What can't be done to a message now, and why: what the page is like. */
const REFUSALS = {
    'another character is open': ['stale', async (app) => { await app.open(HARBOR); }],
    'a reply is written': ['busy', async (app) => { await app.ask('sendMessage', ['First', KAI]); }],
    'the chat could not be loaded': ['notLoaded', (app) => { app.st.chatLoadFailed = true; }],
};
for (const [reason, [error, arrange]] of Object.entries(REFUSALS)) {
    test(`no message is changed while ${reason}`, async () => {
        const app = await openKai();
        await arrange(app);
        app.st.pressed.length = 0;
        const before = texts(app);
        for (const action of ['edit', 'hide', 'show', 'branch', 'delete']) {
            assert.deepEqual(app.result(app.call('messageAction', 1, '2', action, KAI)), { ok: false, error }, action);
        }
        await app.wait(0);
        assert.deepEqual(app.st.pressed, []);
        assert.deepEqual(texts(app), before);
    });
}

test('Copy works while a reply is written', async () => {
    const app = await openKai();
    await app.ask('sendMessage', ['First', KAI]);
    assert.deepEqual(await app.ask('messageAction', [2, '3', 'copy', KAI]), { ok: true, text: 'At sea.' });
});

// -- New chat, Restart chat, Delete chat

test('Start new chat keeps the old one, Restart chat deletes it', async () => {
    const app = await openKai();
    assert.deepEqual(await app.ask('newChat', [false, KAI], 5000), { ok: true });
    assert.deepEqual(saved(app), WHOLE);
    assert.equal(files(app).length, 3);
    const restarted = app.st.characters[app.st.characterId].chat;
    assert.deepEqual(await app.ask('newChat', [true, KAI], 5000), { ok: true });
    assert.equal(files(app).includes(restarted), false);
    assert.deepEqual(saved(app), WHOLE);
});

test('Restart chat says so when the server did not delete the old chat', async () => {
    const app = await openKai();
    app.server.down['/api/chats/delete'] = 500;
    assert.deepEqual(await app.ask('newChat', [true, KAI], 5000), { ok: false, error: 'notDeleted' });
    assert.equal(files(app).includes('Kai - 1'), true);
    assert.notEqual(app.st.characters[app.st.characterId].chat, 'Kai - 1');
});

test('Restart chat that never started a new chat is not reported as done', async () => {
    const app = await openKai();
    app.st.modules['/script.js'].doNewChat = async () => {};
    assert.deepEqual(await app.ask('newChat', [true, KAI], 5000), { ok: false, error: 'failed' });
    assert.deepEqual(files(app), ['Kai - 1', 'Kai - 2']);
});

test("SillyTavern's start page is drawn again once the open chat is deleted, not for another chat", async () => {
    const app = await openKai();
    await app.ask('deleteChat', [KAI, 'Kai - 2']);
    assert.equal(app.st.startPages.length, 0);
    await app.ask('deleteChat', [KAI, 'Kai - 1'], 20000);
    await app.wait(100);
    assert.equal(app.st.startPages.length, 1);
    assert.equal(app.st.startPages[0].force, true);
    assert.equal(app.st.startPages[0].files.includes('Kai - 1'), false);
});

test('no chat or character is thrown away while a reply is written', async () => {
    const app = await openKai();
    await app.ask('sendMessage', ['First', KAI]);
    const before = texts(app);
    const BUSY = { ok: false, error: 'busy' };
    assert.deepEqual(app.result(app.call('newChat', false, KAI)), BUSY);
    assert.deepEqual(app.result(app.call('newChat', true, KAI)), BUSY);
    assert.deepEqual(app.result(app.call('deleteChat', KAI, 'Kai - 1')), BUSY);
    assert.deepEqual(app.result(app.call('deleteCharacter', KAI)), BUSY);
    await app.wait(100);
    assert.deepEqual(texts(app), before);
    assert.deepEqual(files(app), ['Kai - 1', 'Kai - 2']);
});

test('nothing is deleted in the moment between Send and the reply', async () => {
    const app = await openKai();
    app.st.isSendPress = true;
    assert.deepEqual(await app.ask('deleteChat', [KAI, 'Kai - 1']), { ok: false, error: 'busy' });
    assert.deepEqual(await app.ask('deleteCharacter', [KAI]), { ok: false, error: 'busy' });
    assert.deepEqual(files(app), ['Kai - 1', 'Kai - 2']);
});

test("Restart chat never deletes another character's chat", async () => {
    const app = await openKai();
    await app.open(HARBOR);
    assert.deepEqual(await app.ask('newChat', [true, KAI]), { ok: false, error: 'stale' });
    assert.deepEqual(files(app, HARBOR), ['Harbor - 1']);
});

test('deleting the open chat closes it first, so nothing brings the file back', async () => {
    const app = await openKai();
    assert.deepEqual(await app.ask('deleteChat', [KAI, 'Kai - 1'], 20000), { ok: true });
    assert.deepEqual(files(app), ['Kai - 2']);
    assert.equal(app.st.characterId, undefined);
    assert.deepEqual(app.st.chat, []);
});

test('deleting a chat that is not open leaves the open one as it is, also during a reply', async () => {
    const app = await openKai();
    await app.ask('sendMessage', ['First', KAI]);
    assert.deepEqual(await app.ask('deleteChat', [KAI, 'Kai - 2']), { ok: true });
    assert.deepEqual(await app.ask('deleteChat', [HARBOR, 'Harbor - 1']), { ok: true });
    await app.wait(20000);
    assert.deepEqual(files(app), ['Kai - 1']);
    assert.deepEqual(saved(app), [...WHOLE, 'First', 'A new reply.']);
});

test('a delete that the server refused is not reported as done', async () => {
    const app = await openKai();
    app.server.down['/api/chats/delete'] = 500;
    assert.deepEqual(await app.ask('deleteChat', [KAI, 'Kai - 2']), { ok: false, error: 'failed' });
    assert.deepEqual(await app.ask('deleteChat', ['Nobody.png', 'Kai - 2']), { ok: false, error: 'failed' });
    assert.deepEqual(await app.ask('deleteChat', [KAI, '']), { ok: false, error: 'failed' });
    assert.deepEqual(files(app), ['Kai - 1', 'Kai - 2']);
});

// -- Opening and reading again

test('a chat is opened by its file, and the app hears which one is there', async () => {
    const app = await openKai();
    await app.open(KAI, 'Kai - 2');
    assert.equal(app.st.chatMetadata.integrity, 'k2');
    assert.deepEqual(app.posted('chatOpened').map((message) => message.chatFile), ['Kai - 1', 'Kai - 2']);
    await app.open(KAI, 'gone');
    assert.equal(app.posted('chatOpened').at(-1).chatFile, 'Kai - 2', 'a file that is gone leaves the open chat');
    await app.open(HARBOR);
    assert.equal(app.posted('chatOpened').at(-1).characterId, HARBOR, 'and the next one opens too');
    assert.deepEqual(app.errors(), []);
});

test('of two chats opened one after the other only the last one opens', async () => {
    const app = await openSillyTavern();
    app.server.slow['/api/chats/get'] = 500;
    const [first, second] = [app.call('selectCharacter', KAI, null, false), app.call('selectCharacter', HARBOR, null, false)];
    await app.wait(10000);
    assert.equal(app.result(first), undefined);
    assert.equal(app.result(second).characterId, HARBOR);
    assert.deepEqual(app.errors(), []);
});

test('reading the chat again shows what was written elsewhere', async () => {
    const app = await openKai();
    app.server.chats[KAI]['Kai - 1'].push({ name: 'Me', is_user: true, mes: 'From the desktop', send_date: '4' });
    app.bridge.reloadChat(false);
    await app.wait(5000);
    assert.equal(texts(app).at(-1), 'From the desktop');
});

test('the chat is not read again under a message that is being edited', async () => {
    const app = await openKai();
    const editor = app.dom.add('textarea#curEditTextarea', app.dom.document.querySelector('#chat'));
    app.bridge.reloadChat(true);
    await app.wait(5000);
    assert.equal(app.server.asked('/api/chats/get').length, 1);
    editor.remove();
    app.bridge.reloadChat(true);
    await app.wait(5000);
    assert.equal(app.server.asked('/api/chats/get').length, 2);
});

// -- An untouched greeting

const untouched = (server) => { server.chats[KAI]['Kai - 1'] = [{ chat_metadata: { integrity: 'k1' } }, { name: 'Kai', is_user: false, is_system: false, mes: 'Old greeting', send_date: '1' }]; };

test("a chat nobody wrote in gets the character's current greeting, and that is saved", async () => {
    const app = await openKai({ setUp: untouched });
    assert.deepEqual(saved(app), ["I'm Kai."]);
});

test('with other greetings it gets those too, as swipes, the way SillyTavern starts a chat', async () => {
    const app = await openKai({ setUp: (server) => { untouched(server); server.cards[KAI].data.alternate_greetings = ['Ahoy.']; } });
    assert.deepEqual(plain(app.st.chat), [{
        name: 'Kai', is_user: false, is_system: false, send_date: 'greeted', mes: "I'm Kai.", extra: {},
        swipe_id: 0, swipes: ["I'm Kai.", 'Ahoy.'], swipe_info: [{ send_date: 'greeted', extra: {} }, { send_date: 'greeted', extra: {} }],
    }]);
    app.server.cards[KAI].first_mes = '';
    await app.ask('requestCharacterCard', [KAI]);
    await app.open(KAI);
    assert.deepEqual([app.st.chat[0].mes, [...app.st.chat[0].swipes]], ['Ahoy.', ['Ahoy.']]);
});

test('a greeting is never put in the place of anything else', async () => {
    const chats = {
        'a chat that was written in, with one message left': (server) => { untouched(server); server.chats[KAI]['Kai - 1'][0].chat_metadata.tainted = true; },
        'a message of the user': (server) => { untouched(server); server.chats[KAI]['Kai - 1'][1].is_user = true; },
        'a longer chat': (server) => { delete server.chats[KAI]['Kai - 1'][0].chat_metadata.tainted; },
        'the greeting of a character without one': (server) => { untouched(server); server.cards[KAI].first_mes = ''; },
    };
    for (const [what, setUp] of Object.entries(chats)) {
        const app = await openSillyTavern({ setUp });
        const before = saved(app);
        await app.open(KAI);
        assert.deepEqual([saved(app), app.st.saves], [before, 0], what);
    }
});
