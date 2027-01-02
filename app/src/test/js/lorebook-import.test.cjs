// Importing a lorebook file (lorebook-import.js): it is always added and never replaces one, and it only counts as added once all of it
// is on the server.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const LISTS = '/api/settings/get';
const entries = (count) => Object.fromEntries(Array.from({ length: count }, (_, uid) => [uid, { uid, key: ['k' + uid], content: 'c' + uid }]));
const FILE = { entries: entries(3) };

/** SillyTavern with the lorebooks [books]. `importLorebook` hands a file over as the app does, and answers what the app is told. */
async function openWithBooks(books = {}) {
    let changeOnServer = null;
    const app = await openSillyTavern({
        scripts: ['character-import.js', 'lorebook-import.js'],
        setUp(server, st) {
            server.books = structuredClone(books);
            // SillyTavern's own import replaces a lorebook of that name without a word, and doesn't say when it failed.
            server.answers['/api/worldinfo/import'] = ({ name, data }) => {
                server.books[name] = changeOnServer ? changeOnServer(data) : data;
                return { name };
            };
            st.module.importWorldInfo = async (file) => {
                const data = JSON.parse(await file.text());
                const response = await server.post('/api/worldinfo/import', { name: file.name.replace(/\.json$/, ''), data }).catch(() => null);
                if (response && response.ok) await st.module.updateWorldInfoList();
            };
        },
    });
    let last = 0;
    function handOver(text) {
        const id = 'f' + ++last;
        const bytes = Buffer.from(text);
        app.bridge.startImport(id, 'json');
        app.bridge.importPiece(id, 0, bytes.toString('base64'));
        return { id, size: bytes.length };
    }
    async function importLorebook(name, file = FILE, { count = Object.keys(file.entries).length, isCard = false, meanwhile = () => {} } = {}) {
        const { id, size } = handOver(JSON.stringify(file));
        app.bridge.importLorebook(id, size, name, count, isCard);
        await meanwhile(id);
        await app.wait(10000);
        const { v, type, requestId, ...answer } = app.posted('lorebookResult').find((message) => message.requestId === id);
        return answer;
    }
    return Object.assign(app, { importLorebook, sent: () => app.server.asked('/api/worldinfo/import').length, loseOnTheWay: (change) => { changeOnServer = change; } });
}

test('a lorebook file is added with all its entries, as it is in the file', async () => {
    const app = await openWithBooks();
    assert.deepEqual(await app.importLorebook('Harbor'), { ok: true, name: 'Harbor' });
    assert.deepEqual(app.server.books, { Harbor: FILE });
});

test('a lorebook whose name is taken gets a number, and the one that has the name stays as it is', async () => {
    const own = { entries: entries(1) };
    const app = await openWithBooks({ Harbor: own, 'harbor (2)': own });
    assert.equal((await app.importLorebook('Harbor')).name, 'Harbor (3)');
    assert.deepEqual(app.server.books, { Harbor: own, 'harbor (2)': own, 'Harbor (3)': FILE });
});

test('a name that was taken on another device since the page loaded counts as taken', async () => {
    const app = await openWithBooks();
    app.server.books.Harbor = { entries: entries(1) };
    assert.equal((await app.importLorebook('Harbor')).name, 'Harbor (2)');
    assert.deepEqual(app.server.books.Harbor, { entries: entries(1) });
});

test("a lorebook isn't sent when the names on the server can't be read", async () => {
    for (const status of [500, 0]) {
        const app = await openWithBooks();
        app.server.down[LISTS] = status;
        assert.deepEqual(await app.importLorebook('Harbor'), { ok: false, error: 'failed' });
        assert.equal(app.sent(), 0);
    }
});

test('a lorebook that arrived without some of its entries counts as failed, and is not sent again', async () => {
    const app = await openWithBooks();
    app.loseOnTheWay((data) => ({ entries: { 0: data.entries[0] } }));
    assert.deepEqual(await app.importLorebook('Harbor'), { ok: false, error: 'failed' });
    assert.equal(app.sent(), 1);
});

test('a lorebook that the server refused counts as failed, and is not sent again', async () => {
    const app = await openWithBooks();
    app.server.down['/api/worldinfo/import'] = 500;
    assert.deepEqual(await app.importLorebook('Harbor'), { ok: false, error: 'failed' });
    assert.equal(app.sent(), 1);
});

test("when the new lorebook can't be read back, it isn't reported as added or as failed", async () => {
    const app = await openWithBooks();
    app.server.down['/api/worldinfo/get'] = 500;
    assert.deepEqual(await app.importLorebook('Harbor'), { ok: false, error: 'unsure' });
});

test('a lorebook cancelled before it was sent is never sent', async () => {
    const app = await openWithBooks();
    const meanwhile = async (id) => {
        await app.wait(500);
        app.bridge.cancelImport(id);
    };
    assert.deepEqual(await app.importLorebook('Harbor', FILE, { meanwhile }), { ok: false, error: 'incomplete' });
    assert.equal(app.sent(), 0);
});

test('a file in the format of a character card is converted to a lorebook first', async () => {
    const app = await openWithBooks();
    const file = { entries: [{ id: 0, keys: ['sea'], content: 'Salt.' }, { id: 1, keys: ['land'], content: 'Sand.' }] };
    assert.equal((await app.importLorebook('Harbor', file, { isCard: true })).ok, true);
    assert.deepEqual(Object.values(app.server.books.Harbor.entries).map((entry) => entry.content), ['Salt.', 'Sand.']);
});

test("a new lorebook can't take the name of one that is on its way to the server", async () => {
    const app = await openWithBooks();
    app.server.slow['/api/worldinfo/import'] = 4000;
    let created = null;
    const meanwhile = async () => {
        await app.wait(2000);
        assert.equal(app.sent(), 1);
        created = app.call('createLorebook', 'Harbor');
    };
    assert.equal((await app.importLorebook('Harbor', FILE, { meanwhile })).ok, true);
    assert.equal(app.result(created).ok, false);
    assert.deepEqual(app.server.books, { Harbor: FILE });
});
