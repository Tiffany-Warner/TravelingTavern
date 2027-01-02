// API connections: what the app shows of SillyTavern's connection, and what Connect does with a key and an address.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const { openSillyTavern } = require('./sillytavern.cjs');

/**
 * SillyTavern 1.20's Custom connection. [tied]: a profile of it was picked, so a request takes the key it is tied to, at the
 * address that key was picked for, and no other. Null is what older versions do: the key that was saved last goes along.
 */
async function openCustom(tied, url = 'https://models.example/v1') {
    const app = await openSillyTavern();
    const { st } = app;
    // Connect counts its waits in the page's own time.
    vm.runInContext('Date.now = performance.now', app.page);
    const settings = { chat_completion_source: 'custom', custom_url: url };
    if (tied) settings.custom_provider_state = { version: 1, active: { auth: { mode: 'bearer', required: false }, credential: tied } };
    const active = () => (settings.custom_provider_state || {}).active;
    const keys = [{ id: 'old', active: true }];
    const popups = [];
    const sent = [];
    // The page keeps the module it loaded at its start.
    Object.assign(st.modules['/scripts/secrets.js'], {
        SECRET_KEYS: { CUSTOM: 'api_key_custom' }, secret_state: { api_key_custom: keys },
        async writeSecret() {
            keys.forEach((key) => { key.active = false; });
            keys.push({ id: 'new', active: true });
            return 'new';
        },
    });
    st.modules['/scripts/popup.js'] = { Popup: { util: { popups } } };
    st.modules['/scripts/openai.js'] = {
        async bindCustomCredential(key, id) {
            if (!active()) throw new Error('No managed Custom connection is selected.');
            const endpoint = settings.custom_url;
            if (endpoint.startsWith('http:')) {
                const isYes = await new Promise((resolve) => { popups.push({ completeAffirmative: () => { popups.length = 0; resolve(true); } }); });
                if (!isYes) return;
            }
            active().credential = { mode: 'reference', key, id, endpoint };
        },
    };
    st.commands['api-url'] = { async callback(args, value) {
        if (settings.custom_url !== value && active() && active().credential.id) active().credential = { mode: 'unbound' };
        settings.custom_url = value;
        return value;
    } };
    const button = app.dom.document.querySelector('#api_button_openai');
    button.addEventListener('click', () => {
        const credential = active() && active().credential;
        st.onlineStatus = 'no_connection';
        if (credential && credential.mode === 'unbound') return;
        sent.push({ url: settings.custom_url, key: credential ? credential.id : keys.find((key) => key.active).id });
        st.onlineStatus = 'Valid';
    });
    const context = app.page.SillyTavern.getContext;
    app.page.SillyTavern.getContext = () => Object.assign(context(), { chatCompletionSettings: settings, CONNECT_API_MAP: { custom: { selected: 'openai', source: 'custom' } } });
    const connect = (request) => app.ask('connectApi', [{ api: 'openai', source: 'custom', ...request }], 20000);
    return Object.assign(app, { connect, sent, keys, popups, settings });
}

const TIED = { mode: 'reference', key: 'api_key_custom', id: 'old', endpoint: 'https://models.example/v1' };
const CONNECTED = { outcome: 'connected', connected: true };

test('a new key is the one SillyTavern uses, with and without a picked Custom profile', async () => {
    for (const tied of [null, TIED, { mode: 'legacy-custom', id: null }, { mode: 'unbound' }]) {
        const app = await openCustom(tied);
        assert.deepEqual(await app.connect({ key: 'typed' }), CONNECTED);
        assert.deepEqual(app.sent, [{ url: 'https://models.example/v1', key: 'new' }], JSON.stringify(tied));
    }
});

test('another page script saves a key for its service in SillyTavern', async () => {
    let kit = null;
    const app = await openSillyTavern({ parts: [(own) => { kit = own; return {}; }] });
    const saved = [];
    Object.assign(app.st.modules['/scripts/secrets.js'], {
        SECRET_KEYS: { MAKERSUITE: 'api_key_makersuite', OPENROUTER: 'api_key_openrouter' },
        async writeSecret(slot, key) { saved.push([slot, key]); return key === 'refused' ? null : 'new'; },
    });
    assert.equal(await kit.saveApiKey('makersuite', 'typed'), true);
    assert.equal(await kit.saveApiKey('openrouter', 'refused'), false);
    assert.deepEqual(saved, [['api_key_makersuite', 'typed'], ['api_key_openrouter', 'refused']]);
});

test('a new address connects, with the key the connection had', async () => {
    for (const tied of [null, TIED, { mode: 'legacy-custom', id: 'old' }]) {
        const app = await openCustom(tied);
        assert.deepEqual(await app.connect({ url: 'https://other.example/v1' }), CONNECTED);
        assert.deepEqual(app.sent, [{ url: 'https://other.example/v1', key: 'old' }], JSON.stringify(tied));
    }
});

test('where SillyTavern asks before it sends a key without encryption, the app asks first and nothing is saved before', async () => {
    const app = await openCustom(TIED);
    const request = { key: 'typed', url: 'http://192.0.2.1:5001/v1' };
    assert.deepEqual(await app.connect(request), { outcome: 'askUnencrypted', connected: false });
    assert.deepEqual([app.keys.length, app.settings.custom_url, app.sent], [1, 'https://models.example/v1', []]);
    assert.deepEqual(await app.connect({ ...request, unencrypted: true }), CONNECTED);
    assert.deepEqual(app.sent, [{ url: 'http://192.0.2.1:5001/v1', key: 'new' }]);
    assert.equal(app.popups.length, 0);
});

test("the app asks nothing in the cases where SillyTavern doesn't ask either", async () => {
    const plain = 'http://192.0.2.1:5001/v1';
    const untied = await openCustom(null, plain);
    assert.deepEqual(await untied.connect({ key: 'typed' }), CONNECTED);
    const noNewKey = await openCustom({ ...TIED, endpoint: plain }, plain);
    assert.deepEqual(await noNewKey.connect({}), CONNECTED);
    assert.deepEqual(noNewKey.sent, [{ url: plain, key: 'old' }]);
});

test("a connection that SillyTavern didn't check shows as not checked in the app", async () => {
    const app = await openCustom(null);
    const statuses = {
        'Valid': false, 'Status check bypassed': true, 'Not checked; use Test Message': true,
        'Key saved; press "Test Message" to verify.': true, 'Invalid endpoint URL. Requests may fail.': true,
    };
    for (const [status, bypassed] of Object.entries(statuses)) {
        app.st.onlineStatus = status;
        app.bridge.requestApiConnection();
        await app.wait(1000);
        const { connected, bypassed: isBypassed } = app.posted('apiConnection').at(-1);
        assert.deepEqual([connected, isBypassed], [true, bypassed], status);
    }
});
