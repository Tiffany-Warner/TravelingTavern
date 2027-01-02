// Importing a character card (character-import.js): SillyTavern adds it once, and nobody is asked anything in the hidden page.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const IMPORT = '/api/characters/import';
const BYTES = Buffer.from('a character card');

/** SillyTavern, which makes a character Wren of any card. `kept` is what the page remembers as asked. */
async function openForImport() {
    const kept = {};
    const app = await openSillyTavern({
        scripts: ['character-import.js'],
        setUp(server, st) {
            server.answers[IMPORT] = ({ avatar }) => {
                server.cards['Wren.png'] = { ...server.cards['Kai.png'], name: 'Wren', avatar: 'Wren.png' };
                server.sentFile = avatar;
                return { file_name: 'Wren' };
            };
            const context = st.context;
            st.context = () => ({ ...context(), accountStorage: { getItem: (key) => kept[key] ?? null, setItem: (key, value) => { kept[key] = value; } } });
        },
    });
    return Object.assign(app, {
        kept,
        handOver(pieces = [BYTES.subarray(0, 5), BYTES.subarray(5)]) {
            app.bridge.startImport('card', 'png');
            return pieces.map((piece, index) => app.bridge.importPiece('card', index, piece.toString('base64')));
        },
        async send(size = BYTES.length) {
            app.bridge.sendImport('card', size);
            await app.wait(15000);
            return app.result('card');
        },
        sent: () => app.server.asked(IMPORT),
    });
}

test('a card that arrives in pieces is sent to SillyTavern whole, and the new character is in the list', async () => {
    const app = await openForImport();
    app.handOver();
    assert.deepEqual(await app.send(), { ok: true, avatar: 'Wren.png' });
    assert.equal(await app.server.sentFile.text(), 'a character card');
    assert.equal(app.st.characters.some((character) => character.avatar === 'Wren.png'), true);
});

test("an import never asks SillyTavern to replace a character", async () => {
    const app = await openForImport();
    app.handOver();
    await app.send();
    assert.equal('preserved_name' in app.sent()[0].body, false);
});

test('a card with a missing, damaged or misplaced piece is not sent', async () => {
    const missing = await openForImport();
    missing.handOver([BYTES.subarray(0, 5)]);
    assert.deepEqual(await missing.send(), { ok: false, error: 'incomplete' });
    const misplaced = await openForImport();
    misplaced.handOver([BYTES.subarray(0, 5)]);
    assert.equal(misplaced.bridge.importPiece('card', 2, 'YQ=='), false);
    assert.deepEqual(await misplaced.send(5), { ok: false, error: 'incomplete' });
    const damaged = await openForImport();
    damaged.bridge.startImport('card', 'png');
    assert.equal(damaged.bridge.importPiece('card', 0, '%%%'), false);
    [missing, misplaced, damaged].forEach((app) => assert.equal(app.sent().length, 0));
});

test('a card is not sent while a reply is written', async () => {
    const app = await openForImport();
    await app.open('Kai.png');
    app.st.press.send();
    await app.wait(1000);
    app.handOver();
    assert.deepEqual(await app.send(), { ok: false, error: 'busy' });
    assert.equal(app.sent().length, 0);
});

test('an import without a clear answer is reported as unanswered and is not sent again', async () => {
    for (const status of [0, 502]) {
        const app = await openForImport();
        app.handOver();
        app.server.down[IMPORT] = status;
        assert.deepEqual(await app.send(), { ok: false, error: 'noAnswer' });
        assert.equal(app.sent().length, 1);
    }
});

test('a file in which SillyTavern finds no character is reported as such', async () => {
    const app = await openForImport();
    app.handOver();
    app.server.down[IMPORT] = 400;
    assert.deepEqual(await app.send(), { ok: false, error: 'noCharacter' });
});

test("a new character's scripts stay off, even when a deleted one with the same file name had them on", async () => {
    const app = await openForImport();
    app.st.extensionSettings.character_allowed_regex = ['Wren.png', 'Kai.png'];
    app.handOver();
    await app.send();
    assert.deepEqual(app.st.extensionSettings.character_allowed_regex, ['Kai.png']);
    assert.equal(Object.keys(app.kept).length > 0 && Object.keys(app.kept).every((key) => key.endsWith('Wren.png')), true, "SillyTavern's questions count as asked");
});

test('which characters there are comes from the server, and a list that can\'t be read is never empty', async () => {
    const app = await openForImport();
    delete app.server.cards['Harbor.png'];
    assert.deepEqual(await app.ask('requestCharacterIds', []), { ok: true, ids: ['Kai.png'] });
    app.server.down['/api/characters/all'] = 500;
    assert.deepEqual(await app.ask('requestCharacterIds', []), { ok: false });
});
