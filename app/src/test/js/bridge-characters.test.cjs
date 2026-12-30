// Creating, changing and deleting characters: bridge.js says "saved" only when SillyTavern has it, and changes nothing it wasn't asked to.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';
const HARBOR = 'Harbor.png';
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

test('a new character is saved as typed, without a pop-up in the hidden page, and is not opened', async () => {
    const app = await openSillyTavern();
    const calls = watchCommand(app, 'char-create');
    const typed = 'Says "hi" | {{char}}\nand waves';
    assert.deepEqual(await app.ask('createCharacter', [{ name: 'Reed', description: typed, picture: PICTURE }]), { ok: true, avatar: 'Reed.png', pictureSaved: true });
    assert.deepEqual({ ...calls[0] }, { name: 'Reed', description: typed, firstMessage: '', select: 'false', avatar: PICTURE, avatarPromptResize: 'false' });
    assert.equal(calls.length, 1);
    assert.equal(app.server.cards['Reed.png'].description, typed);
    assert.equal(app.st.characterId, undefined);
});

test('a character that was not created is not reported as one, and not asked for twice', async () => {
    const app = await openSillyTavern();
    for (const fields of [{ name: ' ' }, {}, null]) assert.deepEqual(await app.ask('createCharacter', [fields]), FAILED);
    for (const status of [500, 0]) {
        app.server.requests.length = 0;
        app.server.down['/api/characters/create'] = status;
        assert.deepEqual(await app.ask('createCharacter', [{ name: 'Reed' }]), FAILED);
        assert.equal(app.server.asked('/api/characters/create').length, 1);
    }
    assert.deepEqual(Object.keys(app.server.cards), [KAI, HARBOR]);
});

test('a new character whose picture did not arrive is reported with that', async () => {
    const app = await openSillyTavern();
    for (const status of [500, 0]) {
        app.server.down['/api/characters/edit-avatar'] = status;
        const answer = await app.ask('createCharacter', [{ name: 'Reed', picture: PICTURE }], 5000);
        assert.deepEqual(answer, { ok: true, avatar: 'Reed.png', pictureSaved: false });
    }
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
