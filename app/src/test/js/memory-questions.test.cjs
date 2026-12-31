// The questions Memory Books asks in pop-ups of its own: what the app is told of them, and what its answers press.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const CHAT = { characterId: KAI, chatFile: 'Kai - 1' };

/** Kai's chat with Memory Books on. `popUp(title, options)` opens one of its pop-ups; `pressed` has what was pressed in them. */
async function openChat({ version = '9.7.0', settings = {}, messages = 10 } = {}) {
    const pressed = [];
    const app = await openSillyTavern({
        scripts: ['memory-books.js', 'memory-questions.js'],
        setUp(server, st) {
            Object.assign(st.modules['/scripts/extensions.js'], { findExtension: () => ({ enabled: true }), getExtensionManifest: () => ({ version }) });
            st.modules['/scripts/popup.js'] = { Popup: { util: { popups: [] } }, POPUP_TYPE: { TEXT: 1, CONFIRM: 2, INPUT: 3 } };
        },
    });
    app.bridge.setClean(true);
    await app.open(KAI, 'Kai - 1');
    const ctx = app.page.SillyTavern.getContext();
    while (ctx.chat.length < messages) ctx.chat.push({ name: 'Kai', mes: 'Hello', send_date: 'd' + ctx.chat.length });
    const own = ctx.extensionSettings.STMemoryBooks = { moduleSettings: Object.assign({ autoSummaryEnabled: true, autoSummaryInterval: 5, autoSummaryBuffer: 0 }, settings) };
    const data = ctx.chatMetadata.STMemoryBooks = {};

    function popUp(title, { ok = true, custom = false, fill } = {}) {
        const dialog = app.dom.add('dialog.popup');
        Object.defineProperty(dialog, 'open', { get: () => dialog.hasAttribute('open') });
        if (title) app.dom.add('h4', dialog).textContent = title;
        if (fill) fill(dialog, app.dom.add);
        const controls = app.dom.add('div.popup-controls', dialog);
        const button = (name, className, result) => {
            const one = app.dom.add('div.' + className, controls);
            one.setAttribute('data-result', result);
            one.addEventListener('click', () => {
                pressed.push(name);
                dialog.removeAttribute('open');
                dialog.remove();
                dialog.dispatchEvent(new app.dom.Event('close'));
            });
        };
        if (ok) button('ok', 'popup-button-ok', '1');
        button('cancel', 'popup-button-cancel', '0');
        if (custom) { button('all', 'custom', '1001'); button('affected', 'custom', '1002'); }
        dialog.setAttribute('open', '');
        return dialog;
    }
    const questions = () => app.posted('memoryQuestion').map(({ kind, start, end, manual, waits, book, count, tier, titles, isLong, tokens, next, profile }) =>
        JSON.parse(JSON.stringify({ kind, start, end, manual, waits, book, count, tier, titles, isLong, tokens, next, profile })));
    const last = () => app.posted('memoryQuestion').pop();
    const answer = (name, value = null) => app.ask('answerMemoryQuestion', [last().id, name, value]);
    return Object.assign(app, { popUp, pressed, questions, last, answer, own, data, ctx });
}

const missing = (app) => app.popUp('Memory Lorebook Missing', { ok: false });

function longMemory(app, start, end) {
    app.data.sceneStart = start;
    app.data.sceneEnd = end;
    return app.popUp('Create Memory', {
        fill(dialog, add) {
            add('div#stmb-scene-block', dialog).textContent = `Start: Message #${start} (Kai) End: Message #${end} (Kai) Messages: 5 | Estimated tokens: 42000`;
            add('div#stmb-summary-prompt', dialog);
            add('div.info-block.warning', dialog);
        },
    });
}

test('an automatic memory without a lorebook: its pop-up is closed at once, as the reply waits for it, and the app asks', async () => {
    const app = await openChat();
    const dialog = missing(app);
    await app.wait(300);
    assert.deepEqual(app.questions(), [{ kind: 'needsLorebook', manual: false, start: 0, end: 9, waits: false }]);
    assert.deepEqual(app.last().chat.chatFile, CHAT.chatFile);
    assert.deepEqual(app.pressed, ['cancel']);
    assert.equal(dialog.open, false);
    assert.equal(app.posted('memoryQuestionClosed').length, 0, 'the app still asks');
});

test('Not now keeps the question away for 20 messages', async () => {
    const app = await openChat();
    missing(app);
    await app.wait(300);
    assert.equal((await app.answer('later')).ok, true);
    assert.equal(app.data.autoSummaryNextPromptAt, 30);
    missing(app);
    await app.wait(300);
    assert.equal(app.questions().length, 1, 'not asked again');
    assert.deepEqual(app.pressed, ['cancel', 'cancel']);
});

test('the range leaves out what already is in a memory, and the newest messages Memory Books holds back', async () => {
    const app = await openChat({ settings: { autoSummaryBuffer: 2 } });
    app.data.highestMemoryProcessed = 1;
    missing(app);
    await app.wait(300);
    assert.deepEqual([app.last().start, app.last().end], [2, 7]);
});

test('without a memory that is due there is no range: something else needs the lorebook', async () => {
    const app = await openChat({ settings: { autoSummaryEnabled: false } });
    missing(app);
    await app.wait(300);
    assert.deepEqual(app.questions(), [{ kind: 'needsLorebook', manual: false, waits: false }]);
});

test('a long automatic memory is let go, and made at the user\'s yes without a second question', async () => {
    const app = await openChat();
    longMemory(app, 0, 9);
    await app.wait(300);
    assert.deepEqual(app.questions(), [{ kind: 'confirmMemory', start: 0, end: 9, isLong: true, tokens: 42000, waits: false }]);
    assert.deepEqual(app.pressed, ['cancel'], 'nothing is made without the tap');
    assert.equal((await app.answer('make')).ok, true);
    assert.deepEqual(app.pressed, ['cancel']);
    // One that didn't come from the app's own request isn't covered by that yes.
    longMemory(app, 0, 9);
    await app.wait(300);
    assert.deepEqual(app.pressed, ['cancel', 'cancel']);
});

test('Memory Books\' main window shows the marked messages too, but asks nothing', async () => {
    const app = await openChat();
    app.data.sceneStart = 0;
    app.data.sceneEnd = 9;
    const dialog = app.popUp('Memory Books', {
        fill(window, add) {
            add('div#stmb-scene-block', window).textContent = 'Start: Message #0 (Kai) End: Message #9 (Kai) Messages: 10 | Estimated tokens: 900';
            add('div#stmb-summary-prompt', window);
            add('select#stmb-profile-select', window);
        },
    });
    await app.wait(300);
    assert.deepEqual(app.questions(), []);
    assert.deepEqual(app.pressed, []);
    assert.equal(dialog.open, true);
});

test('enough memories for an Arc: the kind and the number, and no request', async () => {
    const app = await openChat();
    app.data.autoConsolidationLastPromptKey = '1:6';
    app.popUp('Consolidation Available');
    await app.wait(300);
    assert.deepEqual(app.questions(), [{ kind: 'suggestSummary', tier: 1, count: 6, waits: false }]);
    assert.equal((await app.answer('choose')).ok, true);
    assert.deepEqual(app.pressed, ['cancel']);
});

const SCOPE = 'Deleting 2 message(s) from the middle of the chat affects 3 Memory entry or entries.';
const scope = (app) => app.popUp('Choose memory rollback scope', { ok: false, custom: true, fill: (dialog) => { dialog.textContent = SCOPE; } });

test('memories are only deleted by the button that says so', async () => {
    for (const [answer, button] of [['later', 'cancel'], ['affected', 'affected'], ['all', 'all']]) {
        const app = await openChat({ settings: { autoRollbackDeleteLastMemory: true } });
        const dialog = scope(app);
        await app.wait(300);
        assert.deepEqual(app.questions(), [{ kind: 'rollBackMemories', count: 3, waits: true }]);
        assert.deepEqual(app.pressed, [], 'nothing before the answer');
        assert.ok(dialog.classList.contains('tt-asked'));
        assert.equal((await app.answer(answer)).ok, true);
        assert.deepEqual(app.pressed, [button]);
        assert.equal(app.posted('memoryQuestionClosed').length, 1);
    }
});

test('an answer the pop-up does not have presses nothing, and gives it back', async () => {
    const app = await openChat({ settings: { autoRollbackDeleteLastMemory: true } });
    const dialog = scope(app);
    await app.wait(300);
    assert.equal((await app.answer('remove')).ok, false);
    assert.deepEqual(app.pressed, []);
    assert.equal(dialog.open, true);
});

test('an answer to a question that is over presses nothing', async () => {
    const app = await openChat({ settings: { autoRollbackDeleteLastMemory: true } });
    scope(app);
    await app.wait(300);
    const first = app.last().id;
    await app.answer('later');
    scope(app);
    await app.wait(300);
    assert.equal((await app.ask('answerMemoryQuestion', [first, 'all', null])).error, 'gone');
    assert.deepEqual(app.pressed, ['cancel']);
});

test('the summaries that would go too are named', async () => {
    const app = await openChat();
    app.popUp('Delete dependent consolidations?', { fill(dialog, add) { add('li', add('ul', dialog)).textContent = 'The harbor \u2014 Harbor memories (tier 1)'; } });
    await app.wait(300);
    assert.deepEqual(app.questions(), [{ kind: 'rollBackSummaries', titles: ['The harbor'], waits: true }]);
    assert.equal((await app.answer('remove')).ok, true);
    assert.deepEqual(app.pressed, ['ok']);
});

test('in full SillyTavern the pop-up is Memory Books\' own, and the app asks once the chat is back', async () => {
    const app = await openChat({ settings: { autoRollbackDeleteLastMemory: true } });
    app.bridge.setClean(false);
    await app.wait(100);
    const dialog = scope(app);
    await app.wait(300);
    assert.equal(app.questions().length, 0);
    assert.equal(dialog.classList.contains('tt-asked'), false);
    app.bridge.setClean(true);
    await app.wait(300);
    assert.equal(app.questions().length, 1);
    app.bridge.setClean(false);
    await app.wait(100);
    assert.equal(dialog.classList.contains('tt-asked'), false, 'seen again');
    assert.deepEqual(app.pressed, []);
});

test('pop-ups of others, and of a version the app does not know, are left alone', async () => {
    const app = await openChat();
    const other = app.popUp('Rename chat');
    await app.wait(300);
    assert.equal(other.classList.contains('tt-asked'), false);
    const newer = await openChat({ version: '9.8.0' });
    missing(newer);
    await newer.wait(300);
    assert.deepEqual([app.questions(), newer.questions(), app.pressed, newer.pressed], [[], [], [], []]);
});

test('the delete dialog learns when a memory would go without a question', async () => {
    for (const [settings, boundary, expected] of [
        [{ autoRollbackEnabled: true, autoRollbackDeleteLastMemory: true }, 9, true],
        [{ autoRollbackEnabled: true, autoRollbackDeleteLastMemory: true }, 8, false],
        [{ autoRollbackEnabled: true, autoRollbackDeleteLastMemory: false }, 9, false],
        [{ autoRollbackEnabled: false, autoRollbackDeleteLastMemory: true }, 9, false],
    ]) {
        const app = await openChat({ settings });
        app.data.highestMemoryProcessed = boundary;
        app.st.draw();
        app.dom.document.querySelector('.mes[mesid="9"]').click();
        await app.wait(100);
        assert.equal(app.posted('messageTapped').pop().deletesMemory, expected, JSON.stringify([settings, boundary]));
    }
});
