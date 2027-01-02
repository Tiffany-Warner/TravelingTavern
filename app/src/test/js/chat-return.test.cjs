// What happens to the open chat when the app comes back (chat-place.js): it is left alone only while the server has exactly the same chat.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const CHAT = 'Kai - 1';
const EXPORT = '/api/chats/export';

/** Kai's chat is open. `comeBack` returns to the app and gives how often the chat was read again for it. */
async function openChat() {
    const app = await openSillyTavern({ scripts: ['chat-place.js'] });
    await app.open(KAI, CHAT);
    const reads = () => app.server.asked('/api/chats/get').length;
    async function comeBack(ms = 5000) {
        const before = reads();
        app.bridge.reloadChat(true, true);
        await app.wait(ms);
        return reads() - before;
    }
    return Object.assign(app, { reads, comeBack, saved: app.server.chats[KAI][CHAT] });
}

test('a chat that is the same on the server is not read again', async () => {
    const app = await openChat();
    assert.equal(await app.comeBack(), 0);
    assert.equal(app.server.asked(EXPORT).length, 1);
});

for (const [change, make] of Object.entries({
    'a new message': (chat) => chat.push({ name: 'Kai', is_user: false, is_system: false, mes: 'Land!', send_date: '4' }),
    'a deleted message': (chat) => chat.pop(),
    'an edited message': (chat) => { chat[2].mes = 'Where are you?'; },
    'another swipe': (chat) => { chat[3].swipe_id = 0; },
    'a hidden message': (chat) => { chat[1].is_system = true; },
    'another lorebook for the chat': (chat) => { chat[0].chat_metadata.world_info = 'Harbor'; },
})) {
    test(`${change} made on another device is read when the app comes back`, async () => {
        const app = await openChat();
        make(app.saved);
        assert.equal(await app.comeBack(), 1);
        assert.deepEqual(app.st.chat.map((message) => message.mes), app.saved.slice(1).map((message) => message.mes));
    });
}

test('what SillyTavern itself adds to a chat as it opens and draws it does not count as a change', async () => {
    const app = await openChat();
    Object.assign(app.st.chatMetadata, { note_prompt: '', note_interval: 1, timedWorldInfo: {} });
    const message = app.st.chat[1];
    Object.assign(message, { extra: {}, swipes: [message.mes], swipe_id: 0, swipe_info: [{ send_date: message.send_date, extra: {} }] });
    assert.equal(await app.comeBack(), 0);
});

test('a swipe that only the page has counts as a change', async () => {
    const app = await openChat();
    const message = app.st.chat[1];
    Object.assign(message, { swipes: [message.mes, 'Another one'], swipe_id: 0 });
    assert.equal(await app.comeBack(), 1);
});

test('when the server refuses to show the chat file, the chat is read again', async () => {
    const app = await openChat();
    app.server.down[EXPORT] = 500;
    assert.equal(await app.comeBack(), 1);
});

test('without an answer the chat file is asked for three times, and then the chat is read again', async () => {
    const app = await openChat();
    app.server.down[EXPORT] = 0;
    assert.equal(await app.comeBack(10000), 1);
    assert.equal(app.server.asked(EXPORT).length, 3);
});

test('one lost answer is not enough to read the chat again', async () => {
    const app = await openChat();
    app.server.down[EXPORT] = 0;
    assert.equal(await app.comeBack(1000), 0);
    delete app.server.down[EXPORT];
    await app.wait(5000);
    assert.equal(app.server.asked(EXPORT).length, 2);
    assert.equal(app.reads(), 1);
});

test('no message is sent until it is known whether the chat is the same', async () => {
    const app = await openChat();
    app.server.slow[EXPORT] = 5000;
    await app.comeBack(1000);
    assert.equal((await app.ask('sendMessage', ['Hello', KAI])).error, 'loading');
    assert.equal(app.server.replies, 0);
    await app.wait(6000);
    assert.equal((await app.ask('sendMessage', ['Hello', KAI])).ok, true);
});

test('another chat can be opened meanwhile, and both stay as they are on the server', async () => {
    const app = await openChat();
    app.server.slow[EXPORT] = 5000;
    app.saved.pop();
    const before = structuredClone(app.server.chats);
    await app.comeBack(1000);
    await app.open('Harbor.png', 'Harbor - 1');
    await app.wait(10000);
    assert.deepEqual(app.st.context().getCurrentChatId(), 'Harbor - 1');
    assert.deepEqual(app.server.chats, before);
});
