// Creating, changing and deleting characters: bridge.js says "saved" only when SillyTavern has it, and changes nothing it wasn't asked to.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const HARBOR = 'Harbor.png';
const CREATE = '/api/characters/create';
const ALL = '/api/characters/all';
const FAILED = { ok: false, error: 'failed' };
const PICTURE = 'data:image/png;base64,AAAA';

/** What [work] changed in the server's cards, by avatar file. */
async function changesOf(app, work) {
    const before = structuredClone(app.server.cards);
    await work();
    const changed = {};
    for (const id of new Set([...Object.keys(before), ...Object.keys(app.server.cards)])) {
        for (const key of new Set([...Object.keys(before[id] || {}), ...Object.keys(app.server.cards[id] || {})])) {
            const [was, is] = [before[id]?.[key], app.server.cards[id]?.[key]];
            if (JSON.stringify(was) !== JSON.stringify(is)) (changed[id] ||= {})[key] = is;
        }
    }
    return changed;
}

/** SillyTavern's command [name], and the arguments of each call. */
function watchCommand(app, name) {
    const calls = [];
    const real = app.st.commands[name].callback;
    app.st.commands[name].callback = (args, text) => { calls.push(args); return real(args, text); };
    return calls;
}

test('a new character is saved as typed, and is not opened', async () => {
    const app = await openSillyTavern();
    const typed = 'Says "hi" | {{char}}\nand waves';
    const fields = { name: ' Reed ', description: typed, reminderDepth: '2', notes: 'Mine', picture: PICTURE };
    assert.deepEqual(await app.ask('createCharacter', [fields]), { ok: true, avatar: 'Reed.png', pictureSaved: true });
    assert.deepEqual(app.server.asked(CREATE).map((request) => request.body), [{ ch_name: 'Reed', description: typed, depth_prompt_depth: '2', creator_notes: 'Mine' }]);
    assert.equal(app.server.asked('/api/characters/edit-avatar')[0].body.avatar_url, 'Reed.png');
    assert.ok(app.st.characters.some((card) => card.avatar === 'Reed.png'));
    assert.equal(app.st.characterId, undefined);
});

test('a character that was not created is not reported as one, and not asked for twice', async () => {
    const app = await openSillyTavern();
    for (const fields of [{ name: ' ' }, {}, null]) assert.deepEqual(await app.ask('createCharacter', [fields]), FAILED);
    for (const [status, error] of [[500, 'failed'], [0, 'noAnswer']]) {
        app.server.requests.length = 0;
        app.server.down[CREATE] = status;
        assert.deepEqual(await app.ask('createCharacter', [{ name: 'Reed' }]), { ok: false, error });
        assert.equal(app.server.asked(CREATE).length, 1);
    }
    assert.deepEqual(Object.keys(app.server.cards), [KAI, HARBOR]);
});

test("a new character is reported although SillyTavern's list could not be read after it, or is slow", async () => {
    for (const setUp of [(server) => { server.down[ALL] = 0; }, (server) => { server.down[ALL] = 500; }, (server) => { server.slow[ALL] = 30000; }]) {
        const app = await openSillyTavern();
        setUp(app.server);
        assert.deepEqual(await app.ask('createCharacter', [{ name: 'Reed' }], 6000), { ok: true, avatar: 'Reed.png', pictureSaved: true });
        assert.equal(app.server.asked(CREATE).length, 1);
    }
});

test('a new character made while the last reply is still being saved can be opened, and keeps its other greetings', async () => {
    const app = await openSillyTavern();
    await app.open(KAI);
    app.server.slow['/api/chats/save'] = 6000;
    app.call('sendMessage', 'Hello');
    while (app.posted('generationState').at(-1)?.running !== false) await app.wait(100);
    const { avatar } = await app.ask('createCharacter', [{ name: 'Reed' }], 6000);
    assert.equal((await app.ask('saveOtherGreetings', [avatar, ['Hi.']], 15000)).ok, true);
    await app.open(avatar);
    assert.equal(app.st.characters[app.st.characterId].avatar, avatar);
    assert.equal(app.server.chats[KAI]['Kai - 1'].at(-1).mes, 'A new reply.');
});

test('a list that could not be read after a new character is read again when it is needed', async () => {
    const app = await openSillyTavern();
    app.server.down[ALL] = 500;
    const { avatar } = await app.ask('createCharacter', [{ name: 'Reed' }], 6000);
    app.server.down = {};
    assert.equal((await app.ask('saveOtherGreetings', [avatar, ['Hi.']], 4000)).ok, true);
});

test('a new character whose picture did not arrive is reported with that', async () => {
    const app = await openSillyTavern();
    for (const [avatar, status] of [['Reed.png', 500], ['Reed1.png', 0]]) {
        app.server.down['/api/characters/edit-avatar'] = status;
        const answer = await app.ask('createCharacter', [{ name: 'Reed', picture: PICTURE }], 5000);
        assert.deepEqual(answer, { ok: true, avatar, pictureSaved: false });
    }
});

// -- The list of characters

test('the list is not read again while a reply is written, so the reply is saved', async () => {
    const app = await openSillyTavern();
    app.st.listTime = 20000;
    await app.open(KAI);
    app.call('sendMessage', 'Hello');
    await app.wait(2000);
    app.page.__ttBridge.requestCharacters(true);
    await app.wait(10000);
    assert.equal(app.server.asked(ALL).length, 0);
    assert.equal(app.server.chats[KAI]['Kai - 1'].at(-1).mes, 'A new reply.');
});

test('while the list is read the app gets none, and a chat opens once it is there', async () => {
    const app = await openSillyTavern();
    app.st.listTime = 3000;
    app.page.posted.length = 0;
    app.page.__ttBridge.requestCharacters(true);
    await app.wait(1000);
    app.page.__ttBridge.requestCharacters(false);
    const opened = app.call('selectCharacter', KAI, null, false);
    await app.wait(1000);
    assert.deepEqual(app.posted('characters'), []);
    await app.wait(5000);
    assert.equal(app.posted('characters')[0].items.length, 2);
    assert.equal(app.st.characters[app.st.characterId].avatar, KAI);
    assert.ok(app.posted('chatOpened').some((message) => message.requestId === opened));
});

test('an edit sends only the fields that changed', async () => {
    const app = await openSillyTavern();
    const calls = watchCommand(app, 'char-update');
    const changes = await changesOf(app, async () => {
        assert.deepEqual(await app.ask('updateCharacter', [KAI, { scenario: 'On a boat' }]), { ok: true, avatar: KAI });
    });
    assert.deepEqual({ ...calls[0] }, { scenario: 'On a boat', char: KAI, avatarPromptResize: 'false' });
    assert.deepEqual(Object.keys(changes), [KAI]);
    assert.deepEqual(Object.keys(changes[KAI]).sort(), ['data', 'scenario']);
});

test('an edit that was not saved is not reported as saved', async () => {
    const app = await openSillyTavern();
    app.server.down['/api/characters/merge-attributes'] = 500;
    assert.deepEqual(await app.ask('updateCharacter', [KAI, { scenario: 'On a boat' }]), FAILED);
    delete app.server.down['/api/characters/merge-attributes'];
    const changes = await changesOf(app, async () => {
        for (const args of [[KAI, { name: '  ' }], ['', { scenario: 'x' }], ['Nobody.png', { scenario: 'x' }]]) {
            assert.deepEqual(await app.ask('updateCharacter', args), FAILED);
        }
    });
    assert.deepEqual(changes, {});
});

test('a picture that was not uploaded is not reported as saved', async () => {
    const app = await openSillyTavern();
    assert.deepEqual(await app.ask('updateCharacter', [KAI, { picture: PICTURE }], 5000), { ok: true, avatar: KAI });
    for (const status of [500, 0]) {
        app.server.down['/api/characters/edit-avatar'] = status;
        assert.deepEqual(await app.ask('updateCharacter', [KAI, { picture: PICTURE }], 5000), FAILED);
    }
});

test('a new name is used by the open chat, and the pictures under the old name stay found', async () => {
    const kept = [];
    const parts = [() => ({
        pictureProfiles: { keepOldName: (...names) => kept.push(['gallery', ...names]) },
        expressionPictures: { keepAfterRename: (...names) => kept.push(['expressions', ...names]) },
    })];
    const app = await openSillyTavern({ parts });
    await app.open(KAI);
    app.st.usedNames.length = 0;
    assert.deepEqual(await app.ask('updateCharacter', [KAI, { name: 'Kai the Second' }]), { ok: true, avatar: KAI });
    assert.deepEqual(app.st.usedNames, ['Kai the Second']);
    assert.deepEqual(kept, [['gallery', KAI, 'Kai', 'Kai the Second'], ['expressions', KAI, 'Kai']]);
    await app.ask('updateCharacter', [HARBOR, { name: 'Port' }]);
    assert.deepEqual(app.st.usedNames, ['Kai the Second'], 'only the open character gives the chat its name');
});

test('Other greetings are replaced as a whole, and nothing else', async () => {
    const app = await openSillyTavern({ setUp: (server) => { server.cards[KAI].data.alternate_greetings = ['One', 'Two']; } });
    const changes = await changesOf(app, async () => {
        assert.deepEqual(await app.ask('saveOtherGreetings', [KAI, ['Two']]), { ok: true, avatar: KAI });
    });
    assert.deepEqual(changes, { [KAI]: { data: { ...app.server.cards[KAI].data, alternate_greetings: ['Two'] } } });
    assert.equal(app.server.cards[KAI].data.description, 'Kai is a sailor.');
});

test('Other greetings count as saved only when the card has them', async () => {
    const app = await openSillyTavern();
    assert.deepEqual(await app.ask('saveOtherGreetings', [KAI, 'One']), FAILED);
    app.server.down['/api/characters/merge-attributes'] = 500;
    assert.deepEqual(await app.ask('saveOtherGreetings', [KAI, ['One']]), FAILED);
    delete app.server.down['/api/characters/merge-attributes'];
    app.server.down['/api/characters/get'] = 500;
    assert.deepEqual(await app.ask('saveOtherGreetings', [KAI, ['One']]), FAILED);
});

test("the form is filled from the server, not from the page's older copy", async () => {
    const app = await openSillyTavern();
    app.server.cards[KAI].description = 'Changed on the desktop';
    assert.equal((await app.ask('requestCharacterCard', [KAI])).description, 'Changed on the desktop');
    assert.deepEqual(await app.ask('requestCharacterCard', ['Nobody.png']), { ok: false, error: 'notFound' });
    app.server.down['/api/characters/get'] = 500;
    assert.deepEqual(await app.ask('requestCharacterCard', [KAI]), FAILED);
});

test('Delete removes that character with its chats, and no other', async () => {
    const app = await openSillyTavern();
    await app.open(HARBOR);
    assert.deepEqual(await app.ask('deleteCharacter', [KAI]), { ok: true, avatar: KAI });
    assert.deepEqual([Object.keys(app.server.cards), Object.keys(app.server.chats)], [[HARBOR], [HARBOR]]);
    assert.deepEqual(app.st.chat, [], 'the open chat is closed first');
    assert.deepEqual(await app.ask('deleteCharacter', [KAI]), { ok: false, error: 'notFound' });
});

test('a character that is still there is not reported as deleted', async () => {
    const app = await openSillyTavern();
    app.server.down['/api/characters/delete'] = 500;
    assert.deepEqual(await app.ask('deleteCharacter', [KAI]), FAILED);
    assert.ok(app.server.cards[KAI]);
});
