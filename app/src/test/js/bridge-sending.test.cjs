// What asks the model for something, and so may cost money: bridge.js asks once per tap, and not at all when it says no.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';

async function openKai(options) {
    const app = await openSillyTavern(options);
    await app.open(KAI);
    app.st.pressed.length = 0;
    return app;
}
const texts = (app) => app.st.chat.map((message) => message.mes);
const saved = (app) => app.server.chats[KAI]['Kai - 1'].slice(1).map((message) => message.mes);

/** Every command that asks for a reply, with the arguments of a tap that is fine. */
const ASKS = {
    sendMessage: ['Hello?', KAI],
    impersonate: [KAI],
    regenerate: ['messageAction', 2, '3', 'regenerate', KAI],
    continue: ['messageAction', 2, '3', 'continue', KAI],
};
const command = (name) => (ASKS[name][0] === 'messageAction' ? ASKS[name] : [name, ...ASKS[name]]);

test('one tap on Send asks for one reply, which is added and saved', async () => {
    const app = await openKai();
    assert.deepEqual(await app.ask('sendMessage', ['Hello?', KAI], 60000), { ok: true });
    assert.equal(app.server.replies, 1);
    assert.deepEqual(texts(app), ["I'm Kai.", 'Where are we?', 'At sea.', 'Hello?', 'A new reply.']);
    assert.deepEqual(saved(app), texts(app));
    assert.deepEqual(app.errors(), []);
});

test('a tap that comes before the reply starts asks for nothing', async () => {
    const app = await openKai();
    app.server.slow['/api/ping'] = 3000;
    const first = app.call('sendMessage', 'Hello?', KAI);
    const second = app.call('sendMessage', 'Hello?', KAI);
    await app.wait(1000);
    const third = app.call('messageAction', 2, '3', 'regenerate', KAI);
    await app.wait(60000);
    assert.deepEqual([first, second, third].map(app.result), [{ ok: true }, { ok: false, error: 'busy' }, { ok: false, error: 'busy' }]);
    assert.equal(app.server.replies, 1);
    assert.equal(texts(app).filter((text) => text === 'Hello?').length, 1);
});

test('Regenerate keeps the reply that is there and adds another', async () => {
    const app = await openKai();
    assert.deepEqual(await app.ask('messageAction', [2, '3', 'regenerate', KAI], 60000), { ok: true });
    assert.equal(app.server.replies, 1);
    assert.deepEqual(app.st.chat[2].swipes, ['On land.', 'At sea.', 'A new reply.']);
    assert.deepEqual(app.st.pressed, [], "SillyTavern's own Regenerate would throw the reply away");
});

test("Regenerate on the user's own message asks for a reply to it", async () => {
    const app = await openKai({ setUp: (server) => { server.chats[KAI]['Kai - 1'].pop(); } });
    assert.deepEqual(await app.ask('messageAction', [1, '2', 'regenerate', KAI], 60000), { ok: true });
    assert.deepEqual(texts(app), ["I'm Kai.", 'Where are we?', 'A new reply.']);
});

test('Try again after a reply that never started only runs on a message of the user', async () => {
    const app = await openKai();
    assert.deepEqual(await app.ask('regenerateReply', [KAI], 60000), { ok: false, error: 'stale' });
    assert.deepEqual(texts(app), ["I'm Kai.", 'Where are we?', 'At sea.']);
    app.st.chat.pop();
    assert.deepEqual(await app.ask('regenerateReply', [KAI], 60000), { ok: true });
    assert.deepEqual(texts(app), ["I'm Kai.", 'Where are we?', 'A new reply.']);
    assert.equal(app.server.replies, 1);
});

test('Continue goes on in the same message', async () => {
    const app = await openKai();
    await app.ask('messageAction', [2, '3', 'continue', KAI], 60000);
    assert.equal(app.server.replies, 1);
    assert.deepEqual(texts(app), ["I'm Kai.", 'Where are we?', 'At sea.A new reply.']);
});

test('Write for me gives the text to the app, with its chat, and sends nothing', async () => {
    const app = await openKai();
    await app.ask('impersonate', [KAI], 60000);
    assert.deepEqual(app.posted('impersonateReady'), [{ v: 1, type: 'impersonateReady', text: 'A new reply.', characterId: KAI, chatFile: 'Kai - 1' }]);
    assert.equal(app.server.replies, 1);
    assert.equal(app.st.chat.length, 3);
});

/** Why nothing may be asked for now: what the page is like, and what the app is told. */
const REFUSALS = {
    'another character is open': ['stale', async (app) => { await app.open('Harbor.png'); }],
    'no model is connected': ['notConnected', (app) => { app.st.onlineStatus = 'no_connection'; }],
    'a reply is written': ['busy', async (app) => { await app.ask('sendMessage', ['First', KAI]); }],
    'a swipe is under way': ['busy', (app) => { app.st.swipeState = 'swiping'; }],
    'the chat could not be loaded': ['notLoaded', (app) => { app.st.chatLoadFailed = true; }],
};

for (const [reason, [error, arrange]] of Object.entries(REFUSALS)) {
    test(`nothing is asked for while ${reason}`, async () => {
        for (const name of Object.keys(ASKS)) {
            const app = await openKai();
            await arrange(app);
            const [replies, count] = [app.server.replies, app.st.chat.length];
            app.st.pressed.length = 0;
            app.dom.document.querySelector('#send_textarea').value = '';
            const [called, ...args] = command(name);
            const answer = app.result(app.call(called, ...args));
            assert.equal(answer.ok, false, name);
            assert.equal(answer.error, error, name);
            assert.deepEqual(app.st.pressed, [], name);
            assert.equal(app.dom.document.querySelector('#send_textarea').value, '', name + ' leaves no text behind');
            assert.equal(app.server.replies, replies, name);
            assert.equal(app.st.chat.length, count, name);
        }
    });
}

test('a message that changed since the tap is left alone', async () => {
    const app = await openKai();
    for (const action of ['regenerate', 'continue', 'edit', 'delete', 'branch', 'hide', 'show', 'copy']) {
        assert.deepEqual(await app.ask('messageAction', [2, 'another date', action, KAI]), { ok: false, error: 'stale' }, action);
    }
    assert.deepEqual(app.st.pressed, []);
    assert.equal(app.server.replies, 0);
    assert.equal(app.st.chat.length, 3);
});

test("a command is sent without a model, which SillyTavern's commands don't need", async () => {
    const app = await openKai();
    app.st.onlineStatus = 'no_connection';
    assert.deepEqual(await app.ask('sendMessage', ['/help', KAI]), { ok: true });
    assert.deepEqual(app.st.pressed, ['send']);
});

test('stopping a reply keeps what there is, and the app hears when it is saved', async () => {
    const app = await openKai();
    await app.ask('sendMessage', ['Hello?', KAI], 2000);
    app.server.slow['/api/chats/save'] = 3000;
    app.bridge.interruptReply();
    await app.wait(1000);
    assert.deepEqual(app.posted('chatSaved'), []);
    await app.wait(5000);
    assert.equal(app.posted('chatSaved').length, 1);
    assert.equal(saved(app).at(-1), 'A new');
    assert.equal(app.server.replies, 1);
});

test('Connect presses the button once, and not while SillyTavern is connected or connecting', async () => {
    const app = await openKai();
    const button = app.dom.document.querySelector('#api_button_openai');
    let presses = 0;
    button.addEventListener('click', () => { presses++; });
    assert.deepEqual(await app.ask('connectModel', [], 20000), { outcome: 'alreadyConnected', connected: true });
    app.st.onlineStatus = 'no_connection';
    button.classList.add('disabled');
    assert.deepEqual(await app.ask('connectModel', [], 20000), { outcome: 'alreadyConnecting', connected: false });
    assert.equal(presses, 0);
    button.classList.remove('disabled');
    const id = app.call('connectModel');
    await app.wait(1000);
    app.st.onlineStatus = 'Valid';
    await app.events.emit('ONLINE_STATUS_CHANGED', 'Valid');
    await app.wait(0);
    assert.deepEqual(app.result(id), { outcome: 'pressed', connected: true });
    assert.equal(presses, 1);
});

test('Test Message asks once, also when it fails', async () => {
    const app = await openKai();
    assert.deepEqual(await app.ask('testMessage', []), { ok: true });
    app.server.down['/api/generate'] = 0;
    assert.deepEqual(await app.ask('testMessage', [], 60000), { ok: false });
    assert.equal(app.server.replies, 2);
});

test('Test Message counts a model that thinks before it writes as one that answered', async () => {
    const app = await openKai();
    Object.assign(app.st.model, { thinks: 400, emptyIsError: true });
    assert.deepEqual(await app.ask('testMessage', []), { ok: true }, 'there is room for the thoughts');
    Object.assign(app.st.model, { thinks: 100000, emptyIsError: false });
    assert.deepEqual(await app.ask('testMessage', []), { ok: true }, 'only thoughts are an answer too');
    app.st.model.emptyIsError = true;
    assert.deepEqual(await app.ask('testMessage', []), { ok: false }, 'an error stays an error');
});

test('opening the app, a chat or another chat asks the model for nothing', async () => {
    const app = await openKai();
    await app.open(KAI, 'Kai - 2');
    await app.open('Harbor.png');
    app.bridge.setAppState(false);
    app.bridge.setAppState(true);
    app.bridge.reloadChat(false);
    await app.wait(60000);
    assert.equal(app.server.replies, 0);
});
