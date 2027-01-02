// The emotion of the newest reply (emotions.js): worked out by SillyTavern's own small model only, and asked for once per text.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const CHAT = 'Kai - 1';
const CLASSIFY = '/api/extra/classify';

/** SillyTavern whose small model finds joy in every text that has "sea" in it, else anger. Kai's chat is open and watched. */
async function openWatched({ isReady = true, session, down, time } = {}) {
    const app = await openSillyTavern({
        session,
        scripts: ['voice-services.js', 'voice-words.js', 'emotions.js'],
        setUp(server, st) {
            if (down !== undefined) server.down[CLASSIFY] = down;
            server.slow[CLASSIFY] = time;
            server.answers[CLASSIFY] = ({ text }) => ({ classification: [{ label: text.includes('sea') ? 'joy' : 'anger', score: 0.9 }, { label: 'fear', score: 0.1 }] });
            Object.assign(st.modules['/scripts/utils.js'], { trimToEndSentence: (text) => text, trimToStartSentence: (text) => text });
        },
    });
    await app.open(KAI, CHAT);
    app.bridge.watchEmotion({ characterId: KAI, isReady });
    await app.wait(1000);
    return Object.assign(app, {
        asked: () => app.server.asked(CLASSIFY).map((request) => request.body.text),
        told: () => app.posted('emotion').map((message) => [message.chatFile, message.label]),
        async say(message) {
            app.st.chat.push({ name: 'Kai', is_user: false, is_system: false, send_date: 'x', ...message });
            app.st.draw();
            await app.wait(1000);
        },
    });
}

test("the emotion of the newest reply comes from SillyTavern's small model, never from the chat's AI", async () => {
    const app = await openWatched();
    assert.deepEqual(app.asked(), ['At sea.']);
    assert.deepEqual(app.told().at(-1), [CHAT, 'joy']);
    assert.equal(app.server.replies, 0);
});

test('a new reply is asked for, and the same text is never asked for twice', async () => {
    const app = await openWatched();
    await app.say({ mes: 'Go away.' });
    assert.deepEqual(app.told().at(-1), [CHAT, 'anger']);
    await app.say({ mes: 'At sea.' });
    assert.deepEqual(app.told().at(-1), [CHAT, 'joy']);
    assert.deepEqual(app.asked(), ['At sea.', 'Go away.']);
});

test('a text that got no answer is not asked for again, not even after the page was loaded anew', async () => {
    const session = new Map();
    const first = await openWatched({ session, down: 0 });
    assert.equal(first.asked().length, 1);
    const second = await openWatched({ session });
    assert.deepEqual(second.asked(), []);
});

test('a text whose answer is still on its way as the page is loaded anew is not asked for again', async () => {
    const session = new Map();
    const first = await openWatched({ session, time: 15000 });
    assert.deepEqual([first.asked().length, first.told()], [1, [[CHAT, null]]]);
    const second = await openWatched({ session });
    assert.deepEqual(second.asked(), []);
});

test("what the page remembers of a text doesn't contain the text", async () => {
    const session = new Map();
    await openWatched({ session });
    assert.match([...session.values()].join(), /joy/);
    assert.doesNotMatch([...session.values()].join(), /sea/);
});

test("the user's message, a hidden message and the narrator's line are skipped", async () => {
    const app = await openWatched();
    await app.say({ mes: 'I hate it.', is_user: true });
    await app.say({ mes: 'I hate it.', is_system: true });
    await app.say({ mes: 'I hate it.', extra: { type: 'narrator' } });
    assert.deepEqual(app.asked(), ['At sea.']);
});

test('a secret thought in a reply is left out of the text', async () => {
    const app = await openWatched();
    await app.say({ mes: 'Go away.\n> 💭 I love the sea.\n> So much.' });
    assert.equal(app.asked().at(-1), 'Go away.');
});

test('nothing is asked for while a reply is written', async () => {
    const app = await openWatched();
    app.st.press.send();
    await app.wait(3000);
    await app.say({ mes: 'Go aw' });
    assert.deepEqual(app.asked(), ['At sea.']);
});

test('nothing is asked for once the app stops watching', async () => {
    const app = await openWatched();
    app.bridge.watchEmotion(null);
    await app.say({ mes: 'Go away.' });
    assert.deepEqual(app.asked(), ['At sea.']);
});

test('a model that has answered is not got ready again, and a failed download is reported', async () => {
    const app = await openWatched({ isReady: false });
    app.server.requests.length = 0;
    assert.equal((await app.ask('prepareEmotions', [])).ok, true);
    assert.equal(app.asked().length, 0, 'it has answered already');
    const failing = await openWatched({ isReady: false, down: 500 });
    assert.deepEqual(await failing.ask('prepareEmotions', []), { ok: false, error: 'failed' });
});
