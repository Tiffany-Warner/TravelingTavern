// What a voice says for a message, and what stays of a text once its marks are taken out of it. The second is saved as the
// message, so it must never lose a word.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { pageWith } = require('./page.cjs');

const { readAloud, withoutMarks, withLabels, secondsFor } = pageWith('voice-words.js').__ttVoiceWords;
const ACTING = { sounds: { laughs: '[laughs]', sighs: '[sighs]' }, directions: false, name: 'Kai Reed' };

test('actions, formatting, code, links and HTML are not read aloud', () => {
    assert.equal(readAloud('*waves* Hello **there**, you.'), 'Hello there, you.');
    assert.equal(readAloud('See [this](http://192.0.2.1/x) `code` now'), 'See now');
    assert.equal(readAloud('<b>One</b><br>Two'), 'One\nTwo');
});

test('a text that starts with a quote is read without what is told around it', () => {
    assert.equal(readAloud('"Come in," he said. "It is cold."'), 'Come in, It is cold.');
});

test('nothing is said for a text without words', () => {
    for (const text of ['*smiles*', '...', '', null]) assert.equal(readAloud(text), '');
});

test('only a voice that can act gets marks, and only the ones it knows', () => {
    const text = 'Hi [laughs] you [softly] there';
    assert.equal(readAloud(text), 'Hi you there');
    assert.equal(readAloud(text, ACTING), 'Hi [laughs] you there');
    assert.equal(readAloud(text, { ...ACTING, directions: true }), text);
});

test('a short action that is a sound becomes one, any other is left out', () => {
    assert.equal(readAloud('*Kai laughs softly* Fine.', ACTING), '[laughs] Fine.');
    assert.equal(readAloud('*walks away* Fine.', ACTING), 'Fine.');
});

test('a long text ends with a whole sentence', () => {
    const read = readAloud('One two. '.repeat(500));
    assert.ok(read.length <= 3000 && read.length > 2900 && read.endsWith('One two.'), String(read.length));
});

test('marks go out of the text with the gap they leave', () => {
    assert.equal(withoutMarks('Hi [laughs] there'), 'Hi there');
    assert.equal(withoutMarks('Well [softly], yes'), 'Well, yes');
    assert.equal(withoutMarks('[sighs]\n\nFine.'), 'Fine.');
    assert.equal(withoutMarks('*[laughs]* Hey'), 'Hey');
});

test('everything that is no mark stays as it was written', () => {
    for (const text of ['See [this](http://192.0.2.1/x) [1]', '`[laughs]` stays', '*waves*  two  spaces', '[one two three four five six]', 'a\n\n\nb ']) {
        assert.equal(withoutMarks(text), text);
    }
});

test('the length shown before there is audio', () => {
    assert.equal(secondsFor('a'.repeat(150)), 10);
    assert.equal(secondsFor('你好你好你好你好你好'), 2);
    assert.equal(secondsFor(''), 1);
});

test('the marks of a text are shown where they stand, only those the voice in use is given', () => {
    const shown = (text, acting) => {
        const { text: marked, labels } = withLabels(text, acting);
        return marked.replace(/[\ue000-\uf8ff]/g, (standIn) => `<${labels[standIn]}>`);
    };
    const text = '[softly] Hey. *[relieved]* You [Laughing] made it `[laughs]`.';
    const all = '<softly> Hey. *<relieved>* You <Laughing> made it `[laughs]`.';
    assert.equal(shown(text, null), all);
    assert.equal(shown(text, { ...ACTING, directions: true }), all);
    assert.equal(shown(text, ACTING), 'Hey. You <Laughing> made it `[laughs]`.');
    assert.equal(shown('Hey [softly] you', ACTING), 'Hey you');
});
