// Deleting a chat's lorebook along with the chat (delete-chat-lorebook.js): memories can't be brought back, so any doubt keeps it.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const CHAT = 'Kai - 1';
const BOOK = 'Kai memories';
const RECENT = '/api/chats/recent';

/** Kai's first chat has the lorebook [BOOK], with one memory and one entry of the user's own. Another chat is open. */
async function openWithLorebook({ isBusy = false } = {}) {
    const app = await openSillyTavern({
        scripts: ['memory-books.js', 'delete-chat-lorebook.js'],
        parts: [() => ({ busy: async () => isBusy, onChange() {} })],
        setUp(server) {
            server.books = {
                [BOOK]: { entries: { 0: { uid: 0, comment: '001 - At sea', content: 'x', stmemorybooks: true }, 1: { uid: 1, comment: 'Harbor', content: 'y' } } },
                Other: { entries: {} },
            };
            server.chats[KAI][CHAT][0].chat_metadata.world_info = BOOK;
            server.answers[RECENT] = () => Object.entries(server.chats).flatMap(([avatar, chats]) => Object.entries(chats)
                .map(([file, rows]) => ({ avatar, file_id: file, chat_metadata: structuredClone(rows[0].chat_metadata) })));
        },
    });
    await app.open('Harbor.png', 'Harbor - 1');
    return Object.assign(app, {
        look: () => app.ask('requestDeletableLorebook', [KAI, CHAT], 3000),
        /** Deletes the chat and then its lorebook, as the app does. */
        async deleteBoth(name = BOOK) {
            delete app.server.chats[KAI][CHAT];
            return app.ask('deleteUnusedLorebook', [name], 5000);
        },
        isThere: () => Object.hasOwn(app.server.books, BOOK),
    });
}

/** Each way something else can use the lorebook, and what the app is told. */
const USES = {
    'all chats use it': ['allChats', (app) => { app.st.globalBooks = [BOOK]; }],
    "it is a character's Primary lorebook": ['character', (app) => { app.st.characters[1].data.extensions.world = BOOK; }],
    'it is an Additional lorebook of a character': ['character', (app) => { app.st.charLore = [{ name: 'Harbor', extraBooks: [BOOK] }]; }],
    'a persona uses it': ['persona', (app) => {
        app.st.personas.personas['me.png'] = 'Me';
        app.st.personas.persona_descriptions['me.png'] = { lorebook: BOOK };
    }],
    'another chat uses it': ['chat', (app) => { app.server.chats[KAI]['Kai - 2'][0].chat_metadata.world_info = BOOK; }],
    "the open chat uses it and isn't saved yet": ['chat', (app) => { app.st.chatMetadata.world_info = BOOK; }],
};

test('a lorebook that nothing else uses can go, and the app learns how many memories are in it', async () => {
    const app = await openWithLorebook();
    assert.deepEqual(await app.look(), { ok: true, name: BOOK, memories: 1, otherEntries: 1 });
    assert.equal((await app.deleteBoth()).ok, true);
    assert.deepEqual(Object.keys(app.server.books), ['Other']);
});

test('a chat without a lorebook has none to delete', async () => {
    const app = await openWithLorebook();
    assert.deepEqual(await app.ask('requestDeletableLorebook', [KAI, 'Kai - 2'], 3000), { ok: true });
});

for (const [name, [usedBy, use]] of Object.entries(USES)) {
    test(`the lorebook stays when ${name}`, async () => {
        const app = await openWithLorebook();
        use(app);
        assert.deepEqual(await app.look(), { ok: true, name: BOOK, usedBy });
        assert.deepEqual(await app.deleteBoth(), { ok: false, error: 'failed' });
        assert.equal(app.isThere(), true);
    });
}

test('the lorebook stays while a memory is being made', async () => {
    const app = await openWithLorebook({ isBusy: true });
    assert.equal((await app.look()).usedBy, 'memoryBooks');
    assert.equal((await app.deleteBoth()).ok, false);
    assert.equal(app.isThere(), true);
});

test('the lorebook stays while its own chat is still there', async () => {
    const app = await openWithLorebook();
    assert.equal((await app.ask('deleteUnusedLorebook', [BOOK], 5000)).ok, false);
    assert.equal(app.isThere(), true);
});

test("the lorebook stays when the list of chats can't be read", async () => {
    for (const status of [500, 0]) {
        const app = await openWithLorebook();
        app.server.down[RECENT] = status;
        assert.equal((await app.look()).ok, false);
        assert.equal((await app.deleteBoth()).ok, false);
        assert.equal(app.isThere(), true);
    }
});
