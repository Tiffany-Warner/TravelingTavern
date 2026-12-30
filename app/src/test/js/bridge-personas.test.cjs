// Creating and changing personas: bridge.js says "saved" only when the server has the texts and the picture.
'use strict';
const assert = require('node:assert/strict');
const { test } = require('node:test');
const { openSillyTavern } = require('./sillytavern.cjs');

const ME = 'me.png';
const PICTURE = 'data:image/png;base64,AAAA';
const FAILED = { ok: false, error: 'failed' };
const SETTINGS = '/api/settings/save';
const UPLOAD = '/api/avatars/upload';

const openPersonas = () => openSillyTavern({ setUp(server) {
    server.personas = { personas: { [ME]: 'Me' }, persona_descriptions: { [ME]: { title: 'Bard', description: 'Sings.', position: 3 } } };
} });
const namesOf = (app) => Object.values(app.server.personas.personas);

test('an edit changes only what it names, and is on the server when the app hears that it is saved', async () => {
    const app = await openPersonas();
    app.server.slow[SETTINGS] = 8000;
    const id = app.call('savePersona', ME, { description: 'Says "hi" | {{char}}' });
    await app.wait(7000);
    assert.equal(app.result(id), undefined);
    await app.wait(3000);
    assert.deepEqual(app.result(id), { ok: true });
    assert.deepEqual(app.server.personas, { personas: { [ME]: 'Me' }, persona_descriptions: { [ME]: { title: 'Bard', description: 'Says "hi" | {{char}}', position: 3 } } });
});

test('texts or a picture that did not arrive are not reported as saved, and a second try sends them again', async () => {
    for (const path of [SETTINGS, UPLOAD]) {
        for (const status of [500, 0]) {
            const app = await openPersonas();
            app.server.down[path] = status;
            const fields = { description: 'Hums.', picture: PICTURE };
            assert.deepEqual(await app.ask('savePersona', [ME, fields], 5000), FAILED, `${path} ${status}`);
            delete app.server.down[path];
            assert.deepEqual(await app.ask('savePersona', [ME, fields], 5000), { ok: true });
            assert.equal(app.server.personas.persona_descriptions[ME].description, 'Hums.');
        }
    }
});

test('a save that takes long is not undone by the list being read again meanwhile', async () => {
    const app = await openPersonas();
    app.server.slow[SETTINGS] = 20000;
    const id = app.call('savePersona', ME, { description: 'Hums.' });
    await app.wait(10000);
    app.bridge.requestPersonas(true);
    await app.wait(30000);
    assert.deepEqual(app.result(id), { ok: true });
    assert.equal(app.st.personas.persona_descriptions[ME].description, 'Hums.');
});

test('a new persona is saved with its picture, or the app is told which one lacks it', async () => {
    const app = await openPersonas();
    const made = await app.ask('createPersona', [{ name: 'Ash', picture: PICTURE }], 5000);
    assert.deepEqual([made.ok, made.pictureSaved, app.server.personas.personas[made.avatarId]], [true, true, 'Ash']);

    let tries = 0;
    const post = app.server.post;
    app.server.post = (path, body) => {
        app.server.down = path === UPLOAD && ++tries === 1 ? { [UPLOAD]: 500 } : {};
        return post(path, body);
    };
    const second = await app.ask('createPersona', [{ name: 'Bea', picture: PICTURE }], 5000);
    assert.deepEqual([second.ok, second.pictureSaved, app.server.personas.personas[second.avatarId]], [true, false, 'Bea']);
});

test('a new persona that was not saved is gone from the page too, so a second try makes one and not two', async () => {
    for (const path of [SETTINGS, UPLOAD]) {
        for (const status of [500, 0]) {
            const app = await openPersonas();
            app.server.down[path] = status;
            assert.deepEqual(await app.ask('createPersona', [{ name: 'Ash', picture: PICTURE }], 5000), FAILED, `${path} ${status}`);
            app.server.down = {};
            await app.wait(5000);
            assert.deepEqual(namesOf(app), ['Me']);
            assert.equal((await app.ask('createPersona', [{ name: 'Ash', picture: PICTURE }], 5000)).ok, true);
            assert.deepEqual(namesOf(app), ['Me', 'Ash']);
        }
    }
});

/** A new persona whose texts the server refused, with its picture file there; the server is fine again after it. */
async function openWithRefused(fields) {
    const app = await openPersonas();
    app.server.down[SETTINGS] = 500;
    assert.deepEqual(await app.ask('createPersona', [fields], 5000), FAILED);
    app.server.down = {};
    await app.wait(5000);
    return Object.assign(app, { left: Object.keys(app.server.personaPictures)[0] });
}

test('a second try uses the picture file of the refused one, so no unnamed persona is left behind', async () => {
    const other = 'data:image/png;base64,BBBB';
    for (const [first, second, file] of [[PICTURE, PICTURE, PICTURE], [PICTURE, other, other], [undefined, PICTURE, PICTURE], [undefined, undefined, 'default']]) {
        const app = await openWithRefused({ name: 'Ash', title: 'Cook', description: 'Hums.', picture: first });
        app.server.down[SETTINGS] = 500;
        assert.deepEqual(await app.ask('createPersona', [{ name: 'Ash', title: '', description: '', picture: first }], 5000), FAILED);
        app.server.down = {};
        const made = await app.ask('createPersona', [{ name: 'Bea', title: '', description: 'Sings.', picture: second }], 5000);
        assert.deepEqual([made.ok, made.avatarId, made.pictureSaved], [true, app.left, true]);
        assert.deepEqual(namesOf(app), ['Me', 'Bea']);
        assert.deepEqual(app.server.personas.persona_descriptions[app.left], { title: '', description: 'Sings.', position: 0 });
        assert.deepEqual(app.server.personaPictures, { [app.left]: file });
        const next = await app.ask('createPersona', [{ name: 'Cal', picture: PICTURE }], 5000);
        assert.notEqual(next.avatarId, app.left);
        assert.deepEqual(namesOf(app), ['Me', 'Bea', 'Cal']);
    }
});

test('the file of a refused persona is used while SillyTavern lists it as unnamed, and left alone once somebody uses it', async () => {
    for (const [name, description, isReused] of [['[Unnamed Persona]', '', true], ['[Unnamed Persona]', 'Mine.', false], ['Dee', '', false]]) {
        const app = await openWithRefused({ name: 'Ash', picture: PICTURE });
        app.st.personas.personas[app.left] = name;
        app.st.personas.persona_descriptions[app.left] = { title: '', description, position: 0 };
        const made = await app.ask('createPersona', [{ name: 'Ash', picture: PICTURE }], 5000);
        assert.equal(made.avatarId === app.left, isReused, `${name} ${description}`);
        if (!isReused) assert.equal(app.server.personas.personas[app.left], name);
    }
});

test('a new persona without a picture never gets the picture of a refused one, nor a file that was deleted', async () => {
    const app = await openWithRefused({ name: 'Ash', picture: PICTURE });
    const made = await app.ask('createPersona', [{ name: 'Bea' }], 5000);
    assert.notEqual(made.avatarId, app.left);
    assert.equal(app.server.personaPictures[made.avatarId], 'default');

    const second = await openWithRefused({ name: 'Ash' });
    second.st.personas.personas[second.left] = '[Unnamed Persona]';
    second.st.personas.persona_descriptions[second.left] = { title: '', description: '', position: 0 };
    assert.equal((await second.ask('deletePersona', [second.left], 5000)).ok, true);
    const again = await second.ask('createPersona', [{ name: 'Bea' }], 5000);
    assert.equal(second.server.personaPictures[again.avatarId], 'default');
});
