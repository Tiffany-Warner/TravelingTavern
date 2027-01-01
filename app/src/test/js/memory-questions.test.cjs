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

/** Memory Books' Consolidation recovery with a row per record; `resume(record)` is what its Resume does. */
function recovery(app, records, resume = () => 'completed') {
    app.own.consolidationCheckpoints = records.map((one) => ({
        id: one.id, status: one.status || 'pending', lorebookName: 'Harbor', candidate: { title: one.title }, options: { targetTier: one.tier || 1 },
    }));
    return app.popUp('Consolidation recovery', {
        ok: false,
        fill(dialog, add) {
            const list = add('div#stmb-recovery-list', dialog);
            for (const record of app.own.consolidationCheckpoints) {
                const row = add('div.info_block', list);
                row.setAttribute('data-checkpoint-id', record.id);
                const isUnsure = record.status === 'needsReview';
                const button = add(isUnsure ? 'button.stmb-dismiss-consolidation' : 'button.stmb-resume-consolidation', row);
                button.addEventListener('click', () => {
                    app.pressed.push((isUnsure ? 'dismiss ' : 'resume ') + record.id);
                    button.disabled = true;
                    app.page.setTimeout(() => {
                        if (!isUnsure) record.status = resume(record);
                        if (isUnsure || record.status === 'completed') row.remove();
                        else button.disabled = false;
                    }, 50);
                });
            }
        },
    });
}
const unfinished = (app) => app.posted('memoryQuestion').map(({ kind, tier, book, title, unsure, waits }) => JSON.parse(JSON.stringify({ kind, tier, book, title, unsure, waits })));

test('an Arc that was cut off while it was saved is asked about, and only saved after a yes', async () => {
    const app = await openChat();
    const dialog = recovery(app, [{ id: 'a', title: 'Act one' }]);
    await app.wait(300);
    assert.deepEqual(unfinished(app), [{ kind: 'unfinishedSummary', tier: 1, book: 'Harbor', title: 'Act one', unsure: false, waits: true }]);
    assert.ok(dialog.classList.contains('tt-asked'));
    assert.deepEqual(app.pressed, []);
    assert.equal((await app.answer('save')).ok, true);
    assert.deepEqual(app.pressed, ['resume a', 'cancel']);
    assert.equal(app.posted('memoryQuestionClosed').length, 1);
});

test('Not now leaves a cut-off Arc for the next time', async () => {
    const app = await openChat();
    recovery(app, [{ id: 'a', title: 'Act one' }]);
    await app.wait(300);
    assert.equal((await app.answer('later')).ok, true);
    assert.deepEqual(app.pressed, ['cancel']);
});

test('several cut-off summaries are asked about one after the other', async () => {
    const app = await openChat();
    recovery(app, [{ id: 'a', title: 'Act one' }, { id: 'b', title: 'Act two', tier: 2 }]);
    await app.wait(300);
    assert.equal((await app.answer('save')).ok, true);
    assert.deepEqual(unfinished(app).map((one) => one.title), ['Act one', 'Act two']);
    assert.equal((await app.answer('save')).ok, true);
    assert.deepEqual(app.pressed, ['resume a', 'resume b', 'cancel']);
});

test('one that could not be saved stays open, and one Memory Books is not sure of any more asks that', async () => {
    const app = await openChat();
    let status = 'pending';
    const dialog = recovery(app, [{ id: 'a', title: 'Act one' }], () => status);
    await app.wait(300);
    assert.equal((await app.answer('save')).error, 'failed');
    assert.equal(unfinished(app).length, 1);
    assert.equal(dialog.open, true);
    status = 'needsReview';
    assert.equal((await app.answer('save')).ok, true);
    assert.deepEqual(unfinished(app).map((one) => one.unsure), [false, true]);
    assert.equal((await app.answer('forget')).ok, true);
    assert.deepEqual(app.pressed, ['resume a', 'resume a', 'cancel']);
});

test('one Memory Books is not sure of is forgotten after Got it', async () => {
    const app = await openChat();
    recovery(app, [{ id: 'a', title: 'Act one', status: 'needsReview' }]);
    await app.wait(300);
    assert.equal(unfinished(app)[0].unsure, true);
    assert.equal((await app.answer('forget')).ok, true);
    assert.deepEqual(app.pressed, ['dismiss a', 'cancel']);
});

test('one that is in its lorebook already is ticked off without asking', async () => {
    const app = await openChat();
    const dialog = recovery(app, [{ id: 'a', title: 'Act one', status: 'completed' }, { id: 'b', title: 'Act two' }]);
    await app.wait(600);
    assert.deepEqual(app.pressed, ['resume a']);
    assert.deepEqual(unfinished(app).map((one) => one.title), ['Act two']);
    assert.ok(dialog.classList.contains('tt-asked'));
});

test('a cut-off Arc is asked about in whichever chat is open', async () => {
    const app = await openChat();
    const dialog = recovery(app, [{ id: 'a', title: 'Act one' }]);
    await app.wait(300);
    app.server.chats[KAI + '/Kai - 2'] = app.server.chats[KAI + '/Kai - 1'];
    await app.open(KAI, 'Kai - 2');
    await app.wait(300);
    assert.deepEqual(app.posted('memoryQuestion').map((one) => one.chat.chatFile), ['Kai - 1', 'Kai - 2']);
    assert.deepEqual(app.pressed, []);
    assert.equal((await app.answer('save')).ok, true);
    assert.equal(dialog.open, false);
});

/** Memory Books' hash of an entry without the two fields that turn it off. */
function contentHash({ disable, disabledBySummaryId, ...entry }) {
    const sorted = (value) => Array.isArray(value) ? value.map(sorted)
        : value && typeof value === 'object' ? Object.fromEntries(Object.keys(value).sort().map((key) => [key, sorted(value[key])])) : value;
    let hash = 0x811c9dc5;
    for (const char of JSON.stringify(sorted(entry))) hash = Math.imul(hash ^ char.charCodeAt(0), 0x01000193);
    return (hash >>> 0).toString(16).padStart(8, '0');
}

test('a memory whose character filter SillyTavern rewrote counts as the same, one the user changed does not', async () => {
    const memory = (uid, filter, more) => ({ uid, key: ['bridge'], content: 'They met', disable: false, ...(filter ? { characterFilter: filter } : {}), ...more });
    const old = { isExclude: false, names: ['Kai'], tags: [] };
    const before = [memory(0), memory(1, old), memory(2)];
    const now = [memory(0, []), memory(1, [{ type: 'character', name: 'Kai', state: 'oneOf' }]), memory(2, [], { content: 'Edited' })];
    const app = await openChat();
    app.server.books.Harbor = { entries: Object.fromEntries(now.map((entry) => [entry.uid, entry])) };
    recovery(app, [{ id: 'a', title: 'Act one' }]);
    const record = app.own.consolidationCheckpoints[0];
    record.sources = before.map((entry) => ({ uid: String(entry.uid), hash: 'other', contentHash: contentHash(entry) }));
    await app.wait(300);
    assert.equal((await app.answer('save')).ok, true);
    assert.deepEqual(record.sources.map((source) => source.contentHash), [contentHash(now[0]), contentHash(now[1]), contentHash(before[2])]);
    assert.deepEqual(record.sources.map((source) => source.hash), ['other', 'other', 'other']);
});
