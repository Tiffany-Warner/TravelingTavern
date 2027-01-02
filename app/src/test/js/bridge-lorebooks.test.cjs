// Creating, changing and deleting lorebooks and their entries: bridge.js never replaces one lorebook with another, changes only what the
// user changed, and says "saved" only when the server has it.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { plain } = require('./page.cjs');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const HARBOR = 'Harbor.png';
const OK = { ok: true };
const FAILED = { ok: false, error: 'failed' };
const NOT_FOUND = { ok: false, error: 'notFound' };
const EDIT = '/api/worldinfo/edit';

/** Two lorebooks, Isles with fields that only SillyTavern's own editor knows. */
function twoBooks(server, st) {
    server.books = {
        Isles: { entries: {
            0: { uid: 0, key: ['cove'], comment: 'The cove', content: 'Quiet.', disable: false, order: 7, probability: 30 },
            1: { uid: 1, key: ['reef'], comment: 'The reef', content: 'Sharp.', disable: false, order: 100 },
        }, extensions: { other: { kept: true } } },
        Ports: { entries: {} },
    };
    st.charLore = [{ name: 'Kai', extraBooks: ['Isles', 'Ports'] }, { name: 'Harbor', extraBooks: ['Isles'] }];
}
const openBooks = (setUp) => openSillyTavern({ setUp(server, st) { twoBooks(server, st); if (setUp) setUp(server, st); } });

/** SillyTavern's own copy of lorebook [name], which it reads from the server when it has none. */
async function load(app, name) {
    const read = app.st.module.loadWorldInfo(name);
    await app.wait(100);
    return read;
}

// -- Lorebooks

test('a new lorebook is empty, and the app gets the name SillyTavern saved it under', async () => {
    const app = await openBooks();
    assert.deepEqual(await app.ask('createLorebook', ['Tides']), { ok: true, name: 'Tides' });
    assert.deepEqual(app.server.books.Tides, { entries: {} });
});

test('a new lorebook never replaces one, also not one made elsewhere since the page loaded', async () => {
    const app = await openBooks();
    app.server.books['Made elsewhere'] = { entries: { 0: { uid: 0 } } };
    const before = structuredClone(app.server.books);
    for (const name of ['Isles', 'isles', 'Is:les', 'Made elsewhere']) assert.deepEqual(await app.ask('createLorebook', [name]), { ok: false, error: 'exists' }, name);
    app.server.down['/api/settings/get'] = 500;
    assert.deepEqual(await app.ask('createLorebook', ['Tides']), FAILED, 'the names on the server are not known');
    assert.deepEqual(app.server.books, before);
});

test('two new lorebooks with the same name, one tapped right after the other, are one', async () => {
    const app = await openBooks();
    app.server.slow[EDIT] = 3000;
    const first = app.call('createLorebook', 'Tides');
    await app.wait(100);
    const second = app.call('createLorebook', 'Tides');
    await app.wait(10000);
    assert.deepEqual([first, second].map(app.result), [{ ok: true, name: 'Tides' }, { ok: false, error: 'exists' }]);
    assert.equal(app.server.asked(EDIT).length, 1);
});

test('Delete removes that lorebook, unties it, and deletes its photo unless another lorebook shows it', async () => {
    const photo = 'user/images/tt-lorebooks/tt-1.jpg';
    const withPhoto = (book) => { book.extensions = { travelingtavern: { picture: { type: 'image', path: photo } } }; };
    for (const isShared of [false, true]) {
        const app = await openBooks((server) => {
            server.photos = [photo];
            withPhoto(server.books.Isles);
            if (isShared) withPhoto(server.books.Ports);
        });
        assert.deepEqual(await app.ask('deleteLorebook', ['Isles']), OK);
        assert.deepEqual(Object.keys(app.server.books), ['Ports']);
        assert.deepEqual(plain(app.st.charLore), [{ name: 'Kai', extraBooks: ['Ports'] }]);
        assert.equal(app.st.settingsSaves, 1);
        assert.deepEqual(app.server.photos, isShared ? [photo] : []);
    }
});

test('a lorebook that could not be deleted keeps its characters', async () => {
    const app = await openBooks();
    app.server.down['/api/worldinfo/delete'] = 500;
    assert.deepEqual(await app.ask('deleteLorebook', ['Isles']), FAILED);
    assert.equal(app.st.charLore.length, 2);
    assert.equal(app.st.settingsSaves, 0);
});

// -- Entries

test('an entry gets what the user typed and keeps every field the app does not show', async () => {
    const app = await openBooks();
    const entry = { uid: 0, title: 'Cove', keys: ['cove', 'bay'], content: 'Loud.', enabled: false };
    assert.deepEqual(await app.ask('saveLorebookEntry', ['Isles', entry]), { ok: true, uid: 0 });
    assert.deepEqual(app.server.books.Isles, { entries: {
        0: { uid: 0, key: ['cove', 'bay'], comment: 'Cove', content: 'Loud.', disable: true, order: 7, probability: 30 },
        1: { uid: 1, key: ['reef'], comment: 'The reef', content: 'Sharp.', disable: false, order: 100 },
    }, extensions: { other: { kept: true } } });
});

test('a new entry is added next to the others', async () => {
    const app = await openBooks();
    const entry = { uid: null, title: 'Fog', keys: ['fog'], content: 'Thick.', enabled: true };
    assert.deepEqual(await app.ask('saveLorebookEntry', ['Isles', entry]), { ok: true, uid: 2 });
    assert.deepEqual(Object.values(app.server.books.Isles.entries).map((one) => one.comment), ['The cove', 'The reef', 'Fog']);
});

test("what the app saved stays when the same lorebook is changed in SillyTavern's own editor afterwards", async () => {
    const app = await openBooks();
    await app.ask('createLorebook', ['Tides']);
    const entry = { uid: null, title: 'Ebb', keys: ['ebb'], content: 'Low water.', enabled: true };
    await app.ask('saveLorebookEntry', ['Tides', entry]);
    await app.ask('setLorebookPicture', ['Tides', { type: 'character', avatar: KAI }]);
    app.st.module.changeInEditor((data) => { data.entries[1] = { uid: 1, comment: 'Flood' }; });
    await app.wait(100);
    assert.deepEqual(Object.values(app.server.books.Tides.entries).map((one) => one.comment), ['Ebb', 'Flood']);
    assert.equal(app.server.books.Tides.extensions.travelingtavern.picture.avatar, KAI);

    await app.ask('clearLorebookEntries', ['Tides', [0, 1]]);
    app.st.module.changeInEditor((data) => { data.entries[2] = { uid: 2, comment: 'Slack' }; });
    await app.wait(100);
    assert.deepEqual(Object.keys(app.server.books.Tides.entries), ['2']);
});

test("a change in the app leaves SillyTavern's own editor alone when it shows another lorebook", async () => {
    const app = await openBooks();
    await app.ask('createLorebook', ['Tides']);
    await app.ask('deleteLorebookEntry', ['Isles', 0]);
    assert.equal(app.st.module.editor.name, 'Tides');
});

test('Delete removes that entry only', async () => {
    const app = await openBooks();
    assert.deepEqual(await app.ask('deleteLorebookEntry', ['Isles', 0]), OK);
    assert.deepEqual(Object.keys(app.server.books.Isles.entries), ['1']);
});

test('an entry changed on the server since the app read it is neither saved over nor deleted before the user says so', async () => {
    const app = await openBooks();
    const loaded = (await app.ask('requestLorebook', ['Isles'])).entries.find((entry) => entry.uid === 0);
    const mine = { ...loaded, content: 'Mine.' };
    const other = await load(app, 'Isles');
    other.entries[0].content = 'Changed by an extension.';
    app.st.module.saveWorldInfo('Isles', other, true);
    await app.wait(100);
    app.server.requests.length = 0;
    assert.deepEqual(await app.ask('saveLorebookEntry', ['Isles', mine, loaded]), { ok: false, error: 'changed' });
    assert.deepEqual(await app.ask('deleteLorebookEntry', ['Isles', 0, loaded]), { ok: false, error: 'changed' });
    assert.equal(app.server.asked(EDIT).length, 0);
    assert.deepEqual(await app.ask('saveLorebookEntry', ['Isles', mine, null]), { ok: true, uid: 0 });
    // The same save once more, as after an answer that got lost.
    assert.deepEqual(await app.ask('saveLorebookEntry', ['Isles', mine, loaded]), { ok: true, uid: 0 });
    assert.deepEqual(await app.ask('deleteLorebookEntry', ['Isles', 0, mine]), OK);
});

test('nothing is saved for an entry or a lorebook that is gone, or one that could not be read', async () => {
    const app = await openBooks();
    const entry = { uid: 5, title: 'x', keys: [], content: 'x', enabled: true };
    assert.deepEqual(await app.ask('saveLorebookEntry', ['Isles', entry]), NOT_FOUND);
    assert.deepEqual(await app.ask('saveLorebookEntry', ['Gone', { ...entry, uid: null }]), NOT_FOUND);
    assert.deepEqual(await app.ask('deleteLorebookEntry', ['Isles', 5]), NOT_FOUND);
    app.st.module.worldInfoCache.clear();
    app.server.down['/api/worldinfo/get'] = 500;
    assert.equal((await app.ask('saveLorebookEntry', ['Isles', { ...entry, uid: null }])).ok, false);
    assert.equal((await app.ask('deleteLorebookEntry', ['Isles', 0])).ok, false);
    assert.equal(app.server.asked(EDIT).length, 0);
});

test('an entry the server refused, or gave no answer for, is not reported as saved or deleted, and is not saved along with a later change', async () => {
    for (const status of [500, 0]) {
        const app = await openBooks();
        const entry = { uid: null, title: 'Fog', keys: ['fog'], content: 'Thick.', enabled: true };
        app.server.down[EDIT] = status;
        assert.deepEqual(await app.ask('saveLorebookEntry', ['Isles', entry]), FAILED);
        assert.deepEqual(await app.ask('deleteLorebookEntry', ['Isles', 0]), FAILED);
        delete app.server.down[EDIT];
        assert.deepEqual(await app.ask('saveLorebookEntry', ['Isles', entry]), { ok: true, uid: 2 });
        assert.deepEqual(Object.values(app.server.books.Isles.entries).map((one) => one.comment), ['The cove', 'The reef', 'Fog']);
    }
});

test('an entry is saved or deleted only once what the page still saves in that lorebook is on the server', async () => {
    for (const change of [['saveLorebookEntry', ['Isles', { uid: 0, title: 'The cove', keys: [], content: 'Mine.', enabled: true }, null]], ['deleteLorebookEntry', ['Isles', 0, null]]]) {
        const app = await openBooks();
        const more = await load(app, 'Isles');
        more.entries[2] = { uid: 2, key: [], comment: 'New memory', content: 'New.', disable: false };
        app.server.slow[EDIT] = 3000;
        app.st.module.saveWorldInfo('Isles', more, true);
        assert.equal((await app.ask(change[0], change[1], 15000)).ok, true);
        assert.equal(app.server.books.Isles.entries[2].content, 'New.');
        assert.notEqual(app.server.books.Isles.entries[0]?.content, 'Quiet.');
    }
});

test('two entries saved right after each other are both kept', async () => {
    const app = await openBooks();
    app.server.slow[EDIT] = 3000;
    const [cove, reef] = [0, 1].map((uid) => ['Isles', { uid, title: 'New', keys: [], content: 'Mine ' + uid, enabled: true }, null]);
    app.call('saveLorebookEntry', ...cove);
    app.call('saveLorebookEntry', ...reef);
    await app.wait(15000);
    assert.deepEqual([0, 1].map((uid) => app.server.books.Isles.entries[uid].content), ['Mine 0', 'Mine 1']);
});

test('a save that never ends does not keep the app from saving in another lorebook', async () => {
    const app = await openBooks();
    app.server.slow[EDIT] = 10 * 60 * 1000;
    app.call('saveLorebookEntry', 'Isles', { uid: 0, title: 'New', keys: [], content: 'Mine.', enabled: true }, null);
    await app.wait(2000);
    app.server.slow = {};
    assert.equal((await app.ask('saveLorebookEntry', ['Ports', { uid: null, title: 'New', keys: [], content: 'Mine.', enabled: true }, null], 12000)).ok, true);
});

test('a copy in the page that never becomes the server\'s stops the first save, and the next one goes by the server', async () => {
    const app = await openBooks();
    await load(app, 'Isles');
    app.server.books.Isles.entries[1].content = 'Changed on the desktop.';
    const save = ['Isles', { uid: 0, title: 'The cove', keys: [], content: 'Mine.', enabled: true }, null];
    assert.deepEqual(await app.ask('saveLorebookEntry', save, 12000), FAILED);
    assert.equal(app.server.asked(EDIT).length, 0);
    assert.equal((await app.ask('saveLorebookEntry', save)).ok, true);
    assert.equal(app.server.books.Isles.entries[1].content, 'Changed on the desktop.');
});

test('reading a lorebook or the list while one is being saved keeps the new copy in the page', async () => {
    for (const read of [['requestLorebook', 'r1', 'Isles'], ['requestLorebooks']]) {
        const app = await openBooks();
        const more = await load(app, 'Isles');
        more.entries[2] = { uid: 2, key: [], comment: 'New memory', content: 'New.', disable: false };
        app.server.slow[EDIT] = 3000;
        app.st.module.saveWorldInfo('Isles', more, true);
        app.bridge[read[0]](...read.slice(1));
        await app.wait(1000);
        assert.equal(Object.keys((await load(app, 'Isles')).entries).length, 3, read[0]);
        await app.wait(12000);
    }
});

test('the entries are read from the server each time, in the order of its editor', async () => {
    const app = await openBooks();
    app.server.books.Isles.entries[0].displayIndex = 4;
    app.server.books.Isles.entries[1].content = 'Changed on the desktop';
    const answer = await app.ask('requestLorebook', ['Isles']);
    assert.deepEqual(answer.entries.map((entry) => [entry.uid, entry.content]), [[1, 'Changed on the desktop'], [0, 'Quiet.']]);
    assert.deepEqual(await app.ask('requestLorebook', ['Gone']), NOT_FOUND);
});

// -- Pictures

const PATH = 'user/images/tt-lorebooks/';
const photoOf = (app, name) => app.server.books[name].extensions.travelingtavern?.picture?.path;

test('a new photo is saved in the lorebook before the old one is deleted', async () => {
    const app = await openBooks();
    assert.deepEqual(await app.ask('setLorebookPhoto', ['Isles', 'data:image/jpeg;base64,AAAA']), OK);
    const first = photoOf(app, 'Isles');
    assert.ok(first.startsWith(PATH));
    assert.deepEqual(await app.ask('setLorebookPhoto', ['Isles', 'data:image/jpeg;base64,BBBB']), OK);
    assert.notEqual(photoOf(app, 'Isles'), first);
    assert.deepEqual(app.server.photos, [photoOf(app, 'Isles')]);
    assert.deepEqual([app.server.books.Isles.extensions.other, Object.keys(app.server.books.Isles.entries)], [{ kept: true }, ['0', '1']]);
    assert.deepEqual(await app.ask('setLorebookPicture', ['Isles', null]), OK);
    assert.deepEqual([app.server.photos, app.server.books.Isles.extensions], [[], { other: { kept: true } }]);
});

test('a photo is only ever set by uploading one', async () => {
    const app = await openBooks();
    assert.deepEqual(await app.ask('setLorebookPicture', ['Isles', { type: 'image', path: PATH + 'tt-1.jpg' }]), FAILED);
    assert.equal(app.server.asked(EDIT).length, 0);
});

test('a photo that was not saved in the lorebook leaves the old one', async () => {
    const app = await openBooks();
    await app.ask('setLorebookPhoto', ['Isles', 'data:image/jpeg;base64,AAAA']);
    const old = photoOf(app, 'Isles');
    app.server.down[EDIT] = 500;
    assert.deepEqual(await app.ask('setLorebookPhoto', ['Isles', 'data:image/jpeg;base64,BBBB']), FAILED);
    assert.deepEqual([photoOf(app, 'Isles'), app.server.photos], [old, [old]]);
    assert.deepEqual(await app.ask('setLorebookPicture', ['Isles', null]), FAILED);
    assert.deepEqual(app.server.photos, [old]);
});

test('a picture does not bring back a lorebook that was deleted elsewhere', async () => {
    const app = await openBooks();
    delete app.server.books.Isles;
    assert.deepEqual(await app.ask('setLorebookPhoto', ['Isles', 'data:image/jpeg;base64,AAAA']), NOT_FOUND);
    assert.deepEqual(await app.ask('setLorebookPicture', ['Isles', null]), NOT_FOUND);
    assert.deepEqual(Object.keys(app.server.books), ['Ports']);
    assert.equal(app.server.asked('/api/images/upload').length, 0);
});

// -- Characters and chats

test('the app sees which lorebooks there are and what each is tied to', async () => {
    const app = await openBooks((server, st) => { cardWith('Ports')(server); st.globalBooks = ['Ports']; });
    app.server.books['Made elsewhere'] = { entries: {} };
    app.bridge.requestLorebooks();
    await app.wait(1000);
    const none = { entryCount: 0, global: false, characterIds: [], primaryCharacterIds: [], personaNames: [], picture: null };
    assert.deepEqual(app.posted('lorebooks').at(-1).items, [
        { ...none, name: 'Isles', entryCount: 2, characterIds: [KAI, HARBOR] },
        { ...none, name: 'Ports', global: true, characterIds: [KAI], primaryCharacterIds: [KAI] },
        { ...none, name: 'Made elsewhere' },
    ]);
});

test("a lorebook is turned on for all chats in SillyTavern's own list, and only that one", async () => {
    const app = await openBooks();
    const list = app.dom.document.querySelector('#world_info');
    const options = [0, 1].map((value) => {
        const option = app.dom.add('option', list);
        option.setAttribute('value', value);
        return option;
    });
    list.addEventListener('change', () => { app.st.globalBooks = app.st.bookNames.filter((name, i) => options[i].selected); });
    assert.deepEqual(await app.ask('setLorebookGlobal', ['Ports', true]), OK);
    assert.deepEqual(app.st.globalBooks, ['Ports']);
    assert.deepEqual(await app.ask('setLorebookGlobal', ['Ports', false]), OK);
    assert.deepEqual(app.st.globalBooks, []);
    assert.deepEqual(await app.ask('setLorebookGlobal', ['Gone', true]), NOT_FOUND);
});

test('a character is tied to one more lorebook, or to one less, and keeps the others', async () => {
    const app = await openBooks((server, st) => { st.charLore = [{ name: 'Kai', extraBooks: ['Ports'] }]; });
    const books = () => plain(app.st.charLore);
    assert.deepEqual(await app.ask('setCharacterLorebook', [KAI, 'Isles', true]), OK);
    assert.deepEqual(books(), [{ name: 'Kai', extraBooks: ['Ports', 'Isles'] }]);
    await app.ask('setCharacterLorebook', [KAI, 'Isles', true]);
    assert.deepEqual(books(), [{ name: 'Kai', extraBooks: ['Ports', 'Isles'] }]);
    assert.deepEqual(await app.ask('setCharacterLorebook', [KAI, 'Ports', false]), OK);
    assert.deepEqual(books(), [{ name: 'Kai', extraBooks: ['Isles'] }]);
    assert.deepEqual(await app.ask('setCharacterLorebook', [KAI, 'Gone', true]), NOT_FOUND);
    assert.deepEqual(await app.ask('setCharacterLorebook', ['Nobody.png', 'Isles', true]), NOT_FOUND);
    app.st.menuType = 'create';
    assert.deepEqual(await app.ask('setCharacterLorebook', [KAI, 'Ports', true]), FAILED);
    assert.deepEqual(books(), [{ name: 'Kai', extraBooks: ['Isles'] }]);
});

const BOOK = { name: 'Isles', entries: [{ id: 0, keys: ['cove'], content: 'Quiet.' }, { id: 0, keys: ['fog'], content: 'Thick.' }] };
const cardWith = (world, book) => (server) => {
    server.cards[KAI].data.extensions.world = world;
    server.cards[KAI].data.character_book = structuredClone(book);
};
const primary = (app) => app.server.cards[KAI].data.extensions.world;

test('the Primary lorebook is untied only when it still is the one the user saw', async () => {
    const app = await openBooks(cardWith('Isles', BOOK));
    app.server.cards[KAI].data.extensions.world = 'Ports';
    assert.deepEqual(await app.ask('untiePrimaryLorebook', [KAI, 'Isles']), FAILED);
    assert.equal(primary(app), 'Ports');
    assert.deepEqual(await app.ask('untiePrimaryLorebook', [KAI, 'Ports']), OK);
    assert.equal(primary(app), '');
    assert.equal(app.server.cards[KAI].data.character_book, undefined);
    assert.deepEqual(Object.keys(app.server.books), ['Isles', 'Ports'], 'the lorebooks stay');
});

test("after a change of the open character's card SillyTavern's own form is filled again, or it would write the old values back", async () => {
    const app = await openBooks(cardWith('Isles', BOOK));
    await app.ask('untiePrimaryLorebook', [KAI, 'Isles']);
    assert.deepEqual(app.st.pressed, [], 'no character is open');
    await app.open(KAI);
    app.server.cards[KAI].data.extensions.world = 'Ports';
    assert.deepEqual(await app.ask('untiePrimaryLorebook', [KAI, 'Ports']), OK);
    assert.deepEqual(app.st.pressed, ['editor 0']);
});

test("a card's own lorebook is added under a free name, with all its entries, and becomes the Primary", async () => {
    const app = await openBooks(cardWith('', BOOK));
    const isles = structuredClone(app.server.books.Isles);
    assert.deepEqual(await app.ask('addCardLorebook', [KAI, false]), { ok: true, name: 'Isles (2)' });
    assert.deepEqual(app.server.books.Isles, isles);
    assert.deepEqual(Object.values(app.server.books['Isles (2)'].entries).map((entry) => entry.content), ['Quiet.', 'Thick.']);
    assert.equal(primary(app), 'Isles (2)');
});

test('another try after a link that failed uses the lorebook that is there already', async () => {
    const app = await openBooks(cardWith('', BOOK));
    app.server.down['/api/characters/merge-attributes'] = 500;
    assert.deepEqual(await app.ask('addCardLorebook', [KAI, false]), FAILED);
    delete app.server.down['/api/characters/merge-attributes'];
    assert.deepEqual(await app.ask('addCardLorebook', [KAI, true]), { ok: true, name: 'Isles (2)' });
    assert.deepEqual(await app.ask('addCardLorebook', [KAI, true]), { ok: true, name: 'Isles (2)' });
    assert.deepEqual(Object.keys(app.server.books), ['Isles', 'Ports', 'Isles (2)']);
});

test("a card's lorebook that did not arrive is not linked, and one no longer wanted is not saved", async () => {
    const app = await openBooks(cardWith('', BOOK));
    app.server.down[EDIT] = 500;
    assert.deepEqual(await app.ask('addCardLorebook', [KAI, false]), FAILED);
    delete app.server.down[EDIT];
    app.server.slow['/api/characters/get'] = 500;
    const request = app.call('addCardLorebook', KAI, false);
    await app.wait(100);
    app.bridge.stopCardLorebook();
    await app.wait(5000);
    assert.deepEqual(app.result(request), FAILED);
    assert.equal(primary(app), '');
    assert.deepEqual(Object.keys(app.server.books), ['Isles', 'Ports']);
});

const metadata = (app) => app.server.chats[KAI]['Kai - 1'][0].chat_metadata;

test("a chat's lorebook is saved with the whole chat, and removed again", async () => {
    const app = await openBooks();
    await app.open(KAI);
    assert.deepEqual(await app.ask('setChatLorebook', [KAI, 'Kai - 1', 'Isles'], 5000), OK);
    assert.deepEqual(metadata(app), { integrity: 'k1', tainted: true, world_info: 'Isles' });
    assert.equal(app.server.chats[KAI]['Kai - 1'].length, 4);
    assert.deepEqual(await app.ask('setChatLorebook', [KAI, 'Kai - 1', null], 5000), OK);
    assert.deepEqual(metadata(app), { integrity: 'k1', tainted: true });
});

test("a chat's lorebook that was not saved goes back to the one before", async () => {
    const app = await openBooks();
    await app.open(KAI);
    await app.ask('setChatLorebook', [KAI, 'Kai - 1', 'Isles'], 5000);
    for (const status of [500, 0]) {
        app.server.down['/api/chats/save'] = status;
        assert.deepEqual(await app.ask('setChatLorebook', [KAI, 'Kai - 1', 'Ports'], 5000), FAILED);
        assert.equal(app.st.chatMetadata.world_info, 'Isles');
    }
});

test("a chat's lorebook is not set in another chat, during a reply or while the chat is read", async () => {
    const app = await openBooks();
    await app.open(KAI);
    assert.deepEqual(await app.ask('setChatLorebook', [KAI, 'Kai - 2', 'Isles']), NOT_FOUND);
    assert.deepEqual(await app.ask('setChatLorebook', [HARBOR, 'Harbor - 1', 'Isles']), NOT_FOUND);
    assert.deepEqual(await app.ask('setChatLorebook', [KAI, 'Kai - 1', 'Gone']), FAILED);
    app.st.reloadMutex.isBusy = true;
    assert.deepEqual(await app.ask('setChatLorebook', [KAI, 'Kai - 1', 'Isles']), { ok: false, error: 'loading' });
    app.st.reloadMutex.isBusy = false;
    assert.equal(app.st.saves, 0);
    await app.ask('sendMessage', ['Hello?', KAI]);
    assert.deepEqual(await app.ask('setChatLorebook', [KAI, 'Kai - 1', 'Isles']), { ok: false, error: 'busy' });
    await app.wait(20000);
    assert.equal(metadata(app).world_info, undefined);
});

// -- The app's photos

for (const change of ['deleteLorebook', 'setLorebookPicture']) test('a memory being saved in another lorebook survives ' + change + ' of one with a photo', async () => {
    const app = await openBooks();
    assert.deepEqual(await app.ask('setLorebookPhoto', ['Ports', 'data:image/jpeg;base64,AAAA']), OK);
    await app.wait(3000);

    const book = await load(app, 'Isles');
    book.entries[2] = { uid: 2, key: [], comment: 'New memory', content: 'New.', disable: false };
    app.server.slow[EDIT] = 3000;
    app.st.module.saveWorldInfo('Isles', book, true);
    app.server.slow[EDIT] = 0;
    await app.wait(50);
    app.call(change, 'Ports', null);
    await app.wait(15000);

    const next = await load(app, 'Isles');
    next.entries[3] = { uid: 3, key: [], comment: 'Next memory', content: 'Later.', disable: false };
    app.st.module.saveWorldInfo('Isles', next, true);
    await app.wait(5000);
    assert.deepEqual(Object.keys(app.server.books.Isles.entries), ['0', '1', '2', '3']);
});
