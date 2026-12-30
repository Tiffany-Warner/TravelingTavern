// Looking at a Memory Book leaves SillyTavern's own copy of the lorebook as it is.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const memory = (uid, name) => ({ uid, key: [], comment: name, content: name, stmemorybooks: true, STMB_start: uid, STMB_end: uid });

async function openWithBook() {
    return openSillyTavern({
        scripts: ['memory-books.js'],
        setUp(server) { server.books = { Memories: { entries: { 0: memory(0, 'First') } } }; },
    });
}

test('memories read while a new one is being saved leave it in the page', async () => {
    const app = await openWithBook();
    app.server.slow['/api/worldinfo/edit'] = 1000;
    app.st.module.saveWorldInfo('Memories', { entries: { 0: memory(0, 'First'), 1: memory(1, 'Second') } }, true);

    const read = await app.ask('requestMemories', ['Memories']);
    await app.wait(2000);

    assert.equal(read.ok, true);
    assert.equal(read.entries.length, 1, 'the server has only the first one yet');
    assert.equal(Object.keys((await app.st.module.loadWorldInfo('Memories')).entries).length, 2);
    assert.equal(Object.keys(app.server.books.Memories.entries).length, 2);
});

test('a lorebook that is gone has no memories, and one that can\'t be read says so', async () => {
    const app = await openWithBook();
    assert.equal((await app.ask('requestMemories', ['Gone'])).error, 'notFound');
    app.server.down['/api/worldinfo/get'] = 500;
    assert.equal((await app.ask('requestMemories', ['Memories'])).error, 'failed');
});
