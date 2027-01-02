// A character's expression pictures (expressions.js): an upload is sent once, only pictures of the chosen emotion are deleted, and a
// rename in the app doesn't lose them.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');
const { plain } = require('./page.cjs');

const KAI = 'Kai.png';
const LIST = '/api/sprites/get';
const UPLOAD = '/api/sprites/upload';
const DELETE = '/api/sprites/delete';

/** SillyTavern with the picture files of [folders] (folder → file names). */
async function openWithPictures(folders = {}) {
    const app = await openSillyTavern({
        scripts: ['character-import.js', 'picture-request.js', 'voice-services.js', 'expressions.js'],
        setUp(server) {
            const filesIn = (folder) => folders[folder] || [];
            Object.assign(server.answers, {
                [LIST]: (body, url) => {
                    const folder = url.searchParams.get('name');
                    return filesIn(folder).map((file) => ({ label: file.replace(/[-.].*$/, '').toLowerCase(), path: `/characters/${folder}/${file}?t=1` }));
                },
                [UPLOAD]: ({ name, spriteName, avatar }) => {
                    folders[name] = filesIn(name).filter((file) => file.replace(/\.[^.]*$/, '') !== spriteName).concat(avatar.name);
                    return { ok: true };
                },
                [DELETE]: ({ name, spriteName }) => {
                    if (!folders[name]) return undefined;
                    folders[name] = filesIn(name).filter((file) => file.replace(/\.[^.]*$/, '') !== spriteName);
                    return {};
                },
            });
        },
    });
    return Object.assign(app, {
        folders,
        list: (id = KAI) => app.ask('requestExpressions', [id], 2000),
        async add(emotion, type = 'webp') {
            app.bridge.startImport('picture', type);
            app.bridge.importPiece('picture', 0, Buffer.from('abc').toString('base64'));
            app.bridge.addExpression('picture', KAI, emotion, 3);
            await app.wait(3000);
            const { v, type: sent, requestId, ...answer } = app.posted('expressionResult').at(-1);
            return answer;
        },
        remove: (emotion, files) => app.ask('removeExpression', [KAI, emotion, files.map((file) => `/characters/Kai/${file}?t=1`)], 2000),
        rename: (name) => app.ask('updateCharacter', [KAI, { name }], 5000),
        overrides: () => plain(app.st.extensionSettings.expressionOverrides),
    });
}

test("the pictures come from the folder with the character's name", async () => {
    const app = await openWithPictures({ Kai: ['joy.webp'], Harbor: ['anger.webp'] });
    assert.deepEqual(plain((await app.list()).files), [{ label: 'joy', path: '/characters/Kai/joy.webp?t=1' }]);
});

test('the pictures come from the folder that is set in SillyTavern, when there is one', async () => {
    const app = await openWithPictures({ Kai: ['joy.webp'], Sailor: ['fear.webp'] });
    app.st.extensionSettings.expressionOverrides = [{ name: 'Kai', path: 'Sailor' }];
    assert.deepEqual((await app.list()).files.map((file) => file.label), ['fear']);
});

test('an error, a refused login and a lost connection are never shown as a character without pictures', async () => {
    for (const [status, error] of [[500, 'failed'], [401, 'login'], [0, 'noAnswer']]) {
        const app = await openWithPictures({ Kai: ['joy.webp'] });
        app.server.down[LIST] = status;
        assert.deepEqual(await app.list(), { ok: false, error });
    }
});

test('a new picture is saved under the name of its emotion', async () => {
    const app = await openWithPictures({ Kai: ['joy.webp'] });
    assert.deepEqual(await app.add('anger'), { ok: true });
    assert.deepEqual(app.folders.Kai, ['joy.webp', 'anger.webp']);
});

test('an upload without an answer is not sent again', async () => {
    const app = await openWithPictures();
    app.server.down[UPLOAD] = 0;
    assert.deepEqual(await app.add('anger'), { ok: false, error: 'noAnswer' });
    assert.equal(app.server.asked(UPLOAD).length, 1);
});

test('a picture with an unusual emotion name or file type is not sent', async () => {
    const app = await openWithPictures();
    assert.equal((await app.add('../joy')).ok, false);
    assert.equal((await app.add('joy', 'html')).ok, false);
    assert.equal(app.server.asked(UPLOAD).length, 0);
});

test('removing an emotion deletes all its pictures and no others', async () => {
    const app = await openWithPictures({ Kai: ['joy.webp', 'joy-2.png', 'joyful.png', 'anger.webp'] });
    assert.deepEqual(await app.remove('joy', ['joy.webp', 'joy-2.png']), { ok: true });
    assert.deepEqual(app.folders.Kai, ['joyful.png', 'anger.webp']);
});

test('nothing is deleted when one of the files belongs to another emotion', async () => {
    const app = await openWithPictures({ Kai: ['joy.webp', 'joyful.png'] });
    assert.equal((await app.remove('joy', ['joy.webp', 'joyful.png'])).ok, false);
    assert.deepEqual(app.folders.Kai, ['joy.webp', 'joyful.png']);
});

test('after a rename in the app the pictures are still found', async () => {
    const app = await openWithPictures({ Kai: ['joy.webp'] });
    assert.equal((await app.rename('Captain Kai')).ok, true);
    assert.deepEqual(app.overrides(), [{ name: 'Kai', path: 'Kai' }]);
    assert.deepEqual((await app.list()).files.map((file) => file.label), ['joy']);
});

test('a rename leaves the setting alone when the new name has pictures of its own, or another character has the old name', async () => {
    const own = await openWithPictures({ Kai: ['joy.webp'], 'Captain Kai': ['fear.webp'] });
    await own.rename('Captain Kai');
    assert.equal(own.overrides(), undefined);
    const shared = await openWithPictures({ Kai: ['joy.webp'] });
    shared.st.characters[1].name = 'Kai';
    await shared.rename('Captain Kai');
    assert.equal(shared.overrides(), undefined);
});
