// A character's voice note whose message was changed in a browser on a computer, where SillyTavern keeps the app's mark: the audio of
// other words is never played.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const CHAT = 'Kai - 1';
const FILE = '/user/files/tt-voice-1.m4a';
const AUDIO = { path: FILE, seconds: 4, wave: Array(25).fill(50), by: 'phone:one' };

const markIn = (holder) => holder.extra?.travelingtavern?.voice;
const withMark = (extra, change) => ({ ...extra, travelingtavern: { voice: change(markIn({ extra })) } });

/** Kai's chat, whose last reply is a voice note with audio that the app has marked. `saved` is that reply on the server. */
async function openWithNote() {
    const app = await openSillyTavern({
        scripts: ['scene.js', 'voice-services.js', 'voice-own.js', 'voice-fix.js', 'voice-to-text.js', 'voice-words.js', 'voice.js'],
        setUp(server, st) {
            const context = st.context;
            const extensionSettings = { travelingtavern: { voice: { v: 1, service: 'phone' } } };
            st.context = () => ({ ...context(), extensionSettings });
            const reply = server.chats[KAI][CHAT][3];
            reply.extra = { travelingtavern: { voice: { v: 1, from: 'character' } } };
            reply.swipe_info = [{ send_date: '2', extra: {} }, { send_date: '3', extra: structuredClone(reply.extra) }];
        },
    });
    app.dom.document.body.classList.add('tt-clean');
    await app.open(KAI, CHAT);
    // The app writes the mark for the text it has, and the audio is made for it.
    const shown = () => app.st.context().chat[2];
    await app.events.emit('MESSAGE_EDITED', 2);
    [shown(), shown().swipe_info[1]].forEach((holder) => { holder.extra = withMark(holder.extra, (mark) => ({ ...mark, ...AUDIO })); });
    app.st.saveChat();
    await app.wait(1000);

    /** Changes the reply on the server as SillyTavern in a browser would, and has the app read the chat again. */
    async function changeElsewhere(change) {
        const saved = app.server.chats[KAI][CHAT][3];
        change(saved);
        saved.swipes[saved.swipe_id] = saved.mes;
        saved.swipe_info[saved.swipe_id] = { send_date: saved.send_date, extra: structuredClone(saved.extra) };
        await app.open('Harbor.png', 'Harbor - 1');
        await app.open(KAI, CHAT);
    }
    const card = () => app.dom.document.querySelectorAll('div.mes')[2];
    return Object.assign(app, { shown, changeElsewhere, isNote: () => card().classList.contains('tt-voice-note'), state: () => card().querySelector('.tt-voice').getAttribute('data-state') });
}

test("a voice note that wasn't changed keeps its audio, even when only its date differs", async () => {
    const app = await openWithNote();
    await app.changeElsewhere(() => {});
    assert.deepEqual([app.isNote(), app.state()], [true, 'ready']);
    await app.changeElsewhere((reply) => { reply.send_date = '9'; });
    assert.deepEqual([app.isNote(), app.state()], [true, 'ready']);
});

test('a voice note whose text was edited elsewhere stays one, but without audio', async () => {
    const app = await openWithNote();
    await app.changeElsewhere((reply) => { reply.mes = 'On the river.'; });
    assert.deepEqual([app.isNote(), app.state()], [true, 'empty']);
});

test('a different or longer reply is an ordinary message, and the swipe before it keeps its audio', async () => {
    const app = await openWithNote();
    await app.changeElsewhere((reply) => { Object.assign(reply, { swipe_id: 2, mes: 'In a tent.', send_date: '9' }); });
    assert.equal(app.isNote(), false);
    await app.events.emit('MESSAGE_EDITED', 2);
    assert.equal(app.isNote(), false, 'an edit doesn\'t make it one');
    await app.changeElsewhere((reply) => { Object.assign(reply, { swipe_id: 1, mes: reply.swipes[1], send_date: '3', extra: reply.swipe_info[1].extra }); });
    assert.deepEqual([app.isNote(), app.state()], [true, 'ready']);
});

test('editing a voice note in the app deletes its audio, unless another swipe uses the file', async () => {
    const app = await openWithNote();
    app.shown().mes = 'On the river.';
    app.shown().swipe_info[0].extra = structuredClone(app.shown().extra);
    await app.events.emit('MESSAGE_EDITED', 2);
    await app.wait(1000);
    assert.equal(app.state(), 'empty');
    assert.deepEqual(app.server.deletedFiles, []);

    const other = await openWithNote();
    other.shown().mes = 'On the river.';
    await other.events.emit('MESSAGE_EDITED', 2);
    await other.wait(1000);
    assert.deepEqual(other.server.deletedFiles, [FILE]);
});
