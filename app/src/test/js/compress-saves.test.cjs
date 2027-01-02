// SillyTavern's chat saves on their way out. A save must arrive whole, once, and never after a newer one.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const zlib = require('node:zlib');
const { emptyPage, run } = require('./page.cjs');

const SAVE = '/api/chats/save';
const LARGE = JSON.stringify({ chat: 'text '.repeat(10000) });

/** One turn for everything that is waiting to run. */
const turn = () => new Promise((resolve) => setImmediate(resolve));

/**
 * The script in a page whose server answers each request with the next of [answers], a status, and 200 after them. [sent]: what
 * the server got. The lease, when on, wraps `fetch` right after the script, as in the app.
 */
async function started({ answers = [], isLeaseOn = true } = {}) {
    const sent = [];
    const page = emptyPage();
    Object.assign(page, { top: page, Request, Response, Headers, CompressionStream, DOMException, setTimeout, clearTimeout, queueMicrotask });
    page.document.baseURI = String(page.location);
    page.fetch = async (input, init) => {
        const encoding = new Headers(init.headers).get('Content-Encoding');
        sent.push({ encoding, headers: new Headers(init.headers), text: encoding === 'gzip' ? zlib.gunzipSync(Buffer.from(init.body)).toString() : init.body });
        const status = answers.length > 0 ? await answers.shift() : 200;
        return new Response(null, { status });
    };
    run(page, 'compress-saves.js');
    if (isLeaseOn) {
        const send = page.fetch;
        page.fetch = (input, init) => send(input, init);
    }
    await turn();
    const save = (body, more) => page.fetch(SAVE, { method: 'POST', body, headers: { 'X-CSRF-Token': 't' }, ...more });
    return { sent, save, fetch: page.fetch };
}

test('a large save goes out compressed, with the same text and its other headers', async () => {
    const { sent, save } = await started();
    assert.equal((await save(LARGE)).status, 200);
    assert.equal(sent.length, 1);
    assert.equal(sent[0].encoding, 'gzip');
    assert.equal(sent[0].text, LARGE);
    assert.equal(sent[0].headers.get('X-CSRF-Token'), 't');
});

test('a small save and every other request are sent unchanged', async () => {
    const { sent, save, fetch } = await started();
    await save('{"chat":[]}');
    await fetch('/api/settings/save', { method: 'POST', body: LARGE });
    await fetch('http://192.0.2.9:8000' + SAVE, { method: 'POST', body: LARGE });
    assert.deepEqual(sent.map((entry) => entry.encoding), [null, null, null]);
    assert.equal(sent[1].text, LARGE);
});

test('a server that refuses a compressed save gets the same save once more, plain, and only plain ones after that', async () => {
    const { sent, save } = await started({ answers: [415] });
    assert.equal((await save(LARGE)).status, 200);
    await save(LARGE);
    assert.deepEqual(sent.map((entry) => entry.encoding), ['gzip', null, null]);
    assert.equal(sent[1].text, LARGE);
});

test('any other error is the answer, and the save is not sent again', async () => {
    const { sent, save } = await started({ answers: [500] });
    assert.equal((await save(LARGE)).status, 500);
    assert.equal(sent.length, 1);
});

test('a small save asked for after a large one never overtakes it', async () => {
    const { sent, save } = await started();
    await Promise.all([save(LARGE), save('{"chat":"newer"}')]);
    assert.deepEqual(sent.map((entry) => entry.text), [LARGE, '{"chat":"newer"}']);
});

test('without the lease a save waits for the answer to the one before, so an older save never replaces a newer one', async () => {
    let refuse;
    const { sent, save } = await started({ answers: [new Promise((resolve) => { refuse = () => resolve(415); })], isLeaseOn: false });
    const both = Promise.all([save(LARGE), save('{"chat":"newer"}')]);
    while (sent.length === 0) await turn();
    await turn();
    assert.equal(sent.length, 1);
    refuse();
    await both;
    assert.deepEqual(sent.map((entry) => entry.text), [LARGE, LARGE, '{"chat":"newer"}']);
});

test('a save that was cancelled while it waited is never sent', async () => {
    const { sent, save } = await started();
    const controller = new AbortController();
    const cancelled = save(LARGE, { signal: controller.signal });
    controller.abort();
    await assert.rejects(cancelled, { name: 'AbortError' });
    await save('{"chat":"newer"}');
    assert.deepEqual(sent.map((entry) => entry.text), ['{"chat":"newer"}']);
});
