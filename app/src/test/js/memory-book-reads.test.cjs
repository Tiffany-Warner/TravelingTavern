// Looking at a Memory Book leaves SillyTavern's own copy of the lorebook as it is, and a memory is only made of the open chat.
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

test('without a chat open no memory is asked for', async () => {
    const app = await openWithBook();
    let asked = 0;
    ['nextmemory', 'scenememory'].forEach((name) => { app.st.commands[name] = { callback: async () => { asked++; } }; });
    assert.equal((await app.ask('makeMemory', [null, null])).error, 'loading');
    assert.equal(asked, 0);
    await app.open('Kai.png', 'Kai - 1');
    app.call('makeMemory', null, null);
    await app.wait(1000);
    assert.equal(asked, 1);
});

test('the chat\'s own lorebook is named apart from the book Memory Books saves into', async () => {
    const app = await openWithBook();
    await app.open('Kai.png', 'Kai - 1');
    app.st.chatMetadata.world_info = 'Memories';
    const automatic = await app.ask('requestMemoryBook', ['Kai.png', 'Kai - 1']);
    assert.deepEqual([automatic.book, automatic.chatLorebook], ['Memories', 'Memories']);

    app.st.extensionSettings.STMemoryBooks = { moduleSettings: { manualModeEnabled: true } };
    app.st.chatMetadata.STMemoryBooks = { manualLorebook: 'Memories' };
    app.st.chatMetadata.world_info = 'City';
    const manual = await app.ask('requestMemoryBook', ['Kai.png', 'Kai - 1']);
    assert.deepEqual([manual.book, manual.chatLorebook, manual.manual], ['Memories', 'City', true]);
});
