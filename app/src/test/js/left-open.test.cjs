// SillyTavern's pop-ups that were left open in full SillyTavern: none covers the app's chat, and none is answered or lost.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const TYPES = { TEXT: 1, CONFIRM: 2, INPUT: 3 };

/** Full SillyTavern on view. `open(options)` opens a pop-up; `answers` has the ones that SillyTavern took for closed. */
async function openFullSillyTavern({ isWorking } = {}) {
    const popups = [];
    const answers = [];
    const state = { toastMoves: 0 };
    const app = await openSillyTavern({
        scripts: ['memory-books.js', 'left-open.js'],
        parts: [() => ({ isWorking: async () => !!isWorking })],
        setUp(server, st) {
            Object.assign(st.modules['/scripts/extensions.js'], { findExtension: () => ({ enabled: true }), getExtensionManifest: () => ({ version: '9.6.1' }) });
            st.modules['/scripts/popup.js'] = { Popup: { util: { popups } }, POPUP_TYPE: TYPES, fixToastrForDialogs: () => { state.toastMoves++; } };
        },
    });
    function open({ type = TYPES.TEXT, inside, classes = '' } = {}) {
        const dlg = app.dom.add('dialog' + classes);
        const field = app.dom.add('textarea', dlg);
        if (inside) app.dom.add(inside, dlg);
        Object.defineProperty(dlg, 'open', { get: () => dlg.hasAttribute('open') });
        dlg.showModal = () => { if (dlg.open) throw new Error('Open already'); dlg.setAttribute('open', ''); };
        dlg.close = () => { dlg.removeAttribute('open'); queueMicrotask(() => dlg.dispatchEvent(new app.dom.Event('close'))); };
        dlg.addEventListener('close', () => answers.push(dlg));
        dlg.showModal();
        popups.push({ dlg, type });
        return { dlg, type: (text) => {
            field.value = text;
            field.dispatchEvent(Object.assign(new app.dom.Event('input', { bubbles: true }), { isTrusted: true }));
        }, field };
    }
    const setFull = async (isFull) => { app.bridge.setClean(!isFull); await app.wait(100); };
    await setFull(true);
    return Object.assign(app, { open, answers, state, setFull });
}

test('a pop-up left open is hidden in the chat, without an answer, and is back in full SillyTavern with its text', async () => {
    const app = await openFullSillyTavern();
    const below = app.open();
    const editor = app.open();
    editor.type('My own prompt');

    await app.setFull(false);
    assert.deepEqual([below.dlg.open, editor.dlg.open], [false, false]);
    assert.ok(editor.dlg.isConnected && editor.dlg.classList.contains('tt-put-aside'), 'still there, and not drawn');
    assert.deepEqual(app.answers, [], 'SillyTavern never hears that it was closed');
    assert.equal(app.posted('windowLeftOpen').length, 1);
    assert.equal(app.state.toastMoves, 1, 'toasts show in the chat again');

    await app.setFull(true);
    assert.deepEqual([below.dlg.open, editor.dlg.open], [true, true]);
    assert.equal(editor.dlg.classList.contains('tt-put-aside'), false);
    assert.equal(editor.field.value, 'My own prompt');

    editor.dlg.close();
    await app.wait(0);
    assert.deepEqual(app.answers, [editor.dlg], 'its own closing works as before');
});

test('the app mentions an open window only when text was typed in it or Memory Books may be waiting for an answer', async () => {
    for (const isWorking of [false, true]) {
        const app = await openFullSillyTavern({ isWorking });
        app.open();
        await app.setFull(false);
        assert.equal(app.posted('windowLeftOpen').length, isWorking ? 1 : 0);
    }
});

test('a pop-up that SillyTavern closed meanwhile stays closed', async () => {
    const app = await openFullSillyTavern();
    const { dlg } = app.open();
    await app.setFull(false);
    dlg.remove();
    await app.setFull(true);
    assert.equal(dlg.open, false);
});

test('a pop-up that opens in the chat itself or that the app uses stays', async () => {
    const app = await openFullSillyTavern();
    const review = app.open({ inside: 'textarea#stmb-preview-content' });
    const driven = app.open({ classes: '.tt-driven' });
    const loading = app.open({ inside: 'div#loader' });
    await app.setFull(false);
    const question = app.open();
    app.bridge.setClean(true);
    assert.deepEqual([review, driven, loading, question].map(({ dlg }) => dlg.open), [true, true, true, true]);
});

test('a question that a chat save waits for stays, and another window next to it is hidden', async () => {
    const app = await openFullSillyTavern();
    const overwrite = app.open({ type: TYPES.INPUT });
    const window = app.open();
    Object.defineProperty(app.st.modules['/script.js'], 'isChatSaving', { get: () => true });
    await app.setFull(false);
    assert.deepEqual([overwrite.dlg.open, window.dlg.open], [true, false]);
});

test('Memory Books can work again while its window is hidden', async () => {
    const app = await openFullSillyTavern();
    app.open();
    await app.wait(100);
    const waiting = () => app.posted('popupWaiting').map((message) => message.waiting);
    assert.deepEqual(waiting(), [true]);
    await app.setFull(false);
    assert.deepEqual(waiting(), [true, false]);
    await app.setFull(true);
    assert.deepEqual(waiting(), [true, false, true]);
});
