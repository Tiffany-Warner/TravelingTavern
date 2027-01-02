// The texts and the one request a picture is made with, and what is made of the service's answer.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { pageWith, plain } = require('./page.cjs');

const request = pageWith('st-selectors.js', 'picture-request.js').__ttPictureRequest;
const PICTURE = 'data:image/png;base64,QUJD';

/** A service's answer that arrives in [pieces]. */
function answer(pieces, status = 200) {
    const body = new ReadableStream({
        start(controller) {
            pieces.forEach((piece) => controller.enqueue(new TextEncoder().encode(piece)));
            controller.close();
        },
    });
    return new Response(body, { status });
}

async function read(pieces, status) {
    return plain(await request.readAnswer(answer(pieces, status), '/chat'));
}

test('the names and Looks are filled in, and without Looks their line is left out', () => {
    const prompt = '{{char}} for {{user}}\n\nLooks: {{looks}}\n\nNow: {{moment}}';
    assert.equal(request.filledIn(prompt, { char: 'Kai', user: 'Sam', looks: 'tall', moment: 'reads' }), 'Kai for Sam\n\nLooks: tall\n\nNow: reads');
    assert.equal(request.filledIn(prompt, { char: 'Kai', user: 'Sam', looks: '', moment: 'reads' }), 'Kai for Sam\n\nNow: reads');
});

test("a prompt of the user's without a place for the moment still gets the moment", () => {
    assert.equal(request.filledIn('Draw this.', { looks: '', moment: 'Kai reads' }), 'Draw this.\n\nKai reads');
});

test('text that looks like a placeholder is put in unchanged', () => {
    assert.equal(request.filledIn('{{moment}}', { looks: '', moment: 'a sign: {{char}} $& $1', char: 'Kai' }), 'a sign: {{char}} $& $1');
});

test("the chat AI's answer is split into outfit and scene", () => {
    assert.deepEqual(plain(request.momentParts('<think>Hm. Outfit: none</think>**Outfit:** a red coat\n**Scene:** at the harbor.')), { outfit: 'a red coat', scene: 'at the harbor.' });
    assert.deepEqual(plain(request.momentParts('Kai stands at the harbor.')), { outfit: '', scene: 'Kai stands at the harbor.' });
    assert.equal(request.momentIn('Outfit: a red coat\nScene: at the harbor.'), 'Wearing: a red coat. at the harbor.');
});

test('the line in the chat keeps its beginning when the picture shows something else', () => {
    const line = request.messageText('selfie', 'a red coat', { char: 'Kai', user: 'Sam' }, false);
    assert.equal(line, '[Kai sends Sam a selfie. It shows: a red coat]');
    assert.equal(request.movedText(line, 'a blue\ncoat'), '[Kai sends Sam a selfie. It shows: a blue coat]');
    assert.equal(request.movedText('Hello there', 'a blue coat'), null);
});

test('each OpenRouter picture is asked for at only one address', () => {
    const profile = { service: 'openrouter', model: 'some/model', shape: 'wide', answersText: false };
    const now = plain(request.requestFor(profile, 'Draw this.', PICTURE, true));
    const before = plain(request.requestFor(profile, 'Draw this.', PICTURE, false));
    assert.notEqual(now.path, before.path);
    for (const { body } of [now, before]) {
        const text = JSON.stringify(body);
        for (const part of ['some/model', 'Draw this.', PICTURE, '3:2']) assert.ok(text.includes(part), part);
    }
});

test('a picture that arrives in pieces is put together', async () => {
    const data = 'data: ' + JSON.stringify({ choices: [{ delta: { images: [{ image_url: { url: PICTURE } }] } }] }) + '\n\n';
    assert.deepEqual(await read([data.slice(0, 40), data.slice(40, 70), data.slice(70)]), { picture: PICTURE });
});

test("Google's picture is read, but not a picture from its thinking", async () => {
    const part = (data, thought) => ({ thought, inlineData: { mimeType: 'image/png', data } });
    const data = { candidates: [{ content: { parts: [part('T0xE', true), part('QUJD', false)] }, finishReason: 'STOP' }] };
    assert.deepEqual(await read(['data: ' + JSON.stringify(data) + '\n\n']), { picture: PICTURE });
});

test('a refusal is shown in the words of the service', async () => {
    assert.deepEqual(await read(['data: {"choices":[{"delta":{"content":"I can\'t draw that."},"finish_reason":"stop"}]}\n\ndata: [DONE]\n\n']), { words: "I can't draw that." });
    assert.deepEqual(await read(['{"error":{"message":"Not enough credits"}}'], 402), { words: 'Not enough credits' });
});

test('an answer that broke off counts as lost, not as refused', async () => {
    assert.deepEqual(await read(['data: {"choices":[{"delta":{"content":"Here"}}]}\n\n']), { isLost: true });
});

test("a web page or a bare status number isn't shown as the service's words", () => {
    assert.equal(request.shortWords('<!DOCTYPE html><html></html>'), null);
    assert.equal(request.shortWords('Bad Gateway'), null);
    assert.equal(request.shortWords('x'.repeat(400)).length, 300);
});
