// Presets (presets.js): picking one leaves the connection alone, a new one never replaces another, and a rename never loses one.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const SAVE = '/api/presets/save';
const DELETE = '/api/presets/delete';
/** SillyTavern's list of what a preset holds: selector, setting, is it a checkbox, is it connection. */
const KEYS = {
    chat_completion_source: ['#source', 'chat_completion_source', false, true], custom_url: ['#url', 'custom_url', false, true],
    temperature: ['#temp', 'temp_openai', false, false],
};
const preset = (temperature) => ({ temperature, chat_completion_source: 'claude', custom_url: 'http://192.0.2.9/v1' });
const CONNECTION = { chat_completion_source: 'custom', custom_url: 'http://192.0.2.1/v1' };

/** SillyTavern with the presets Calm (in use) and Wild. `settings` are its settings, and `presets` the files on the server. */
async function openWithPresets({ keys = KEYS } = {}) {
    const settings = { preset_settings_openai: 'Calm', bind_preset_to_connection: true, temp_openai: 1, ...CONNECTION };
    const presets = { Calm: preset(1), Wild: preset(2) };
    const allowed = new Set();
    const app = await openSillyTavern({
        scripts: ['character-import.js', 'presets.js'],
        setUp(server, st) {
            const settingsAnswer = server.answers['/api/settings/get'];
            Object.assign(server.answers, {
                '/api/settings/get': () => ({
                    ...settingsAnswer(), openai_setting_names: Object.keys(presets), openai_settings: Object.values(presets).map((one) => JSON.stringify(one)),
                }),
                '/api/files/sanitize-filename': ({ fileName }) => ({ fileName: fileName.replace(/[/:*?"<>|\\]/g, '') }),
                // Replaces a preset of that name without asking.
                [SAVE]: ({ name, preset: saved }) => { presets[name] = structuredClone(saved); return { name }; },
                [DELETE]: ({ name }) => { delete presets[name]; return {}; },
            });
            const list = { presets: Object.values(structuredClone(presets)), preset_names: { Calm: 0, Wild: 1 } };
            const nameAt = (index) => Object.keys(list.preset_names).find((name) => String(list.preset_names[name]) === String(index));
            let selected = '0';
            const manager = {
                getPresetList: () => list,
                getSelectedPresetName: () => nameAt(selected),
                findPreset: (name) => (Object.hasOwn(list.preset_names, name) ? String(list.preset_names[name]) : undefined),
                async selectPreset(value) {
                    selected = value;
                    const applied = structuredClone(list.presets[value]);
                    await st.context().eventSource.emit('OAI_PRESET_CHANGED_BEFORE', { preset: applied, presetName: nameAt(value) });
                    settings.preset_settings_openai = nameAt(value);
                    Object.entries(KEYS).forEach(([key, [, setting, , isConnection]]) => {
                        if (key in applied && (!isConnection || settings.bind_preset_to_connection)) settings[setting] = applied[key];
                    });
                    await st.context().eventSource.emit('OAI_PRESET_CHANGED_AFTER');
                },
            };
            const context = st.context;
            st.context = () => ({ ...context(), chatCompletionSettings: settings, accountStorage: { setItem() {} }, getPresetManager: () => manager });
            Object.assign(st.modules, {
                '/scripts/openai.js': {
                    settingsToUpdate: keys,
                    getChatCompletionPreset: () => Object.fromEntries(Object.entries(KEYS).map(([key, [, setting]]) => [key, settings[setting]])),
                },
                '/scripts/PromptManager.js': { chatCompletionDefaultPrompts: { prompts: [] } },
                '/scripts/extensions/regex/engine.js': {
                    isPresetScriptsAllowed: (api, name) => allowed.has(name), allowPresetScripts: (api, name) => allowed.add(name), disallowPresetScripts: (api, name) => allowed.delete(name),
                },
            });
        },
    });
    app.dom.add('select#chat_completion_source');
    const dropdown = app.dom.add('select#settings_preset_openai');
    Object.defineProperty(dropdown, 'options', { get: () => dropdown.children });
    Object.keys(presets).forEach((name, index) => Object.assign(app.dom.add('option', dropdown), { value: String(index), textContent: name }));
    return Object.assign(app, {
        settings, presets, allowed,
        connection: () => ({ chat_completion_source: settings.chat_completion_source, custom_url: settings.custom_url }),
        pick: (name, changes = null) => app.ask('selectPreset', [name, changes], 20000),
        rename: (from, to) => app.ask('renamePreset', [from, to], 40000),
        async add(name, content, useRules = false) {
            const bytes = Buffer.from(JSON.stringify(content));
            app.bridge.startImport('file', 'json');
            app.bridge.importPiece('file', 0, bytes.toString('base64'));
            app.bridge.addPreset('file', bytes.length, name, useRules);
            await app.wait(5000);
            const { v, type, requestId, ...answer } = app.posted('presetResult').at(-1);
            return answer;
        },
    });
}

test('picking a preset changes its settings but not the connection', async () => {
    const app = await openWithPresets();
    assert.deepEqual(await app.pick('Wild'), { ok: true });
    assert.deepEqual([app.settings.preset_settings_openai, app.settings.temp_openai], ['Wild', 2]);
    assert.deepEqual(app.connection(), CONNECTION);
    assert.equal(app.settings.bind_preset_to_connection, true, 'the user\'s own choice is back');
});

test("no preset is picked while SillyTavern's list of connection settings can't be read", async () => {
    const app = await openWithPresets({ keys: null });
    assert.deepEqual(await app.pick('Wild'), { ok: false, error: 'failed' });
    assert.equal(app.settings.preset_settings_openai, 'Calm');
});

test('changed settings are asked about first, and kept in a new preset when the user wants that', async () => {
    const app = await openWithPresets();
    app.settings.temp_openai = 1.5;
    assert.deepEqual(await app.pick('Wild'), { ok: false, error: 'unsaved' });
    assert.equal(app.settings.temp_openai, 1.5);
    assert.deepEqual(await app.pick('Wild', 'keep'), { ok: true });
    assert.deepEqual(app.presets['Calm (my changes)'], { temperature: 1.5 });
    assert.equal(app.settings.temp_openai, 2);
});

test("when the copy of changed settings can't be saved, the preset isn't switched", async () => {
    const app = await openWithPresets();
    app.settings.temp_openai = 1.5;
    app.server.down[SAVE] = 500;
    assert.deepEqual(await app.pick('Wild', 'keep'), { ok: false, error: 'copyFailed' });
    assert.deepEqual([app.settings.preset_settings_openai, app.settings.temp_openai], ['Calm', 1.5]);
});

test('an imported preset is saved without its connection and is not put in use', async () => {
    const app = await openWithPresets();
    assert.deepEqual(await app.add('Story', preset(0.5)), { ok: true, name: 'Story' });
    assert.deepEqual(app.presets.Story, { temperature: 0.5 });
    assert.equal(app.settings.preset_settings_openai, 'Calm');
});

test('an imported preset never replaces one, not even one that only the server has', async () => {
    const app = await openWithPresets();
    app.presets['calm (2)'] = preset(3);
    assert.equal((await app.add('calm', preset(0.5))).name, 'calm (3)');
    assert.deepEqual([app.presets.Calm, app.presets['calm (2)']], [preset(1), preset(3)]);
});

test("nothing is imported while SillyTavern's list of connection settings can't be read", async () => {
    const app = await openWithPresets({ keys: null });
    assert.deepEqual(await app.add('Story', preset(0.5)), { ok: false, error: 'failed' });
    assert.equal(app.server.asked(SAVE).length, 0);
});

test("an import without an answer is unsure and isn't sent again, and its text rules stay off", async () => {
    const app = await openWithPresets();
    app.allowed.add('Story');
    app.server.down[SAVE] = 0;
    assert.deepEqual(await app.add('Story', preset(0.5)), { ok: false, error: 'unsure' });
    assert.equal(app.server.asked(SAVE).length, 1);
    assert.equal(app.allowed.has('Story'), false, 'left on by a deleted preset of that name');
});

test("an imported preset's text rules run only when the user turned them on", async () => {
    const app = await openWithPresets();
    const withRules = { ...preset(1), extensions: { regex_scripts: [{ scriptName: 'Dashes' }] } };
    await app.add('Story', withRules);
    assert.equal(app.allowed.has('Story'), false);
    await app.add('Poem', withRules, true);
    assert.equal(app.allowed.has('Poem'), true);
});

test('a renamed preset keeps its content, and its old file goes last', async () => {
    const app = await openWithPresets();
    app.allowed.add('Calm');
    assert.deepEqual(await app.rename('Calm', 'Quiet'), { ok: true });
    assert.deepEqual(app.presets, { Wild: preset(2), Quiet: preset(1) });
    assert.deepEqual([app.settings.preset_settings_openai, app.allowed.has('Quiet')], ['Quiet', true]);
    const order = app.server.requests.map((request) => request.path).filter((path) => [SAVE, DELETE, '/api/settings/save'].includes(path));
    assert.deepEqual(order, [SAVE, '/api/settings/save', DELETE]);
});

test('a preset can\'t be renamed to a name that is taken or empty', async () => {
    const app = await openWithPresets();
    assert.equal((await app.rename('Calm', 'wild')).error, 'taken');
    assert.equal((await app.rename('Calm', '???')).error, 'empty');
    assert.deepEqual(app.presets, { Calm: preset(1), Wild: preset(2) });
});

for (const [what, error, breakIt] of [
    ['the new file was not saved', 'unsure', (app) => { app.server.down[SAVE] = 500; }],
    ['the new file reads differently', 'unsure', (app) => { app.server.answers[SAVE] = ({ name }) => { app.presets[name] = preset(9); return { name }; }; }],
    ["SillyTavern's settings were not saved", 'both', (app) => { app.server.down['/api/settings/save'] = 500; }],
]) {
    test(`a rename keeps the old preset when ${what}`, async () => {
        const app = await openWithPresets();
        breakIt(app);
        assert.deepEqual(await app.rename('Calm', 'Quiet'), { ok: false, error });
        assert.deepEqual(app.presets.Calm, preset(1));
        assert.equal(app.server.asked(DELETE).length, 0);
    });
}
