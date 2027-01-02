// When the button Make selfie or Make picture shows under a reply: it must not show for what isn't a request.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { pageWith } = require('./page.cjs');

const asked = pageWith('picture-ask.js').__ttPictureAsked;

function assertAll(expected, texts) {
    assert.deepEqual(texts.filter((text) => asked(text) !== expected).map((text) => `${text} → ${asked(text)}`), []);
}

test('asking for a picture of the character offers a selfie', () => {
    assertAll('selfie', [
        'send me a selfie', 'Selfie?', 'Can you send me a selfie please', 'Hey babe, send a selfie please 😘', 'I want to see a photo of you',
        'Good night! Can you send me a photo of you?', "send me a pic of what you're wearing", 'gimme another selfie',
    ]);
});

test('asking for a picture of something else offers a picture of it', () => {
    assertAll('picture', ['Can you send me a pic of the beach?', 'Can I see a picture of your dog?', 'take a picture of the sunset']);
});

test('a refusal, a story about a picture, a withdrawn wish or a picture that exists already offers nothing', () => {
    assertAll(null, [
        "don't send me a selfie", 'I took a selfie yesterday', 'You sent me a selfie', 'She said: send me a selfie', 'never mind, send me a selfie later',
        'send me a selfie, just kidding', 'send me that picture you took', 'What a nice picture',
    ]);
});

test('actions, quotes and words that only sound like asking offer nothing', () => {
    assertAll(null, ['*sends you a selfie*', '"Send me a selfie," my ex wrote', 'send me a selfie stick', 'selfie', 'Hello', '']);
});
