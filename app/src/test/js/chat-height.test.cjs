// The newest message stays in view as the chat's height changes, with visual novel mode off (visual-novel.js).
'use strict';
const assert = require('node:assert');
const { test } = require('node:test');
const { emptyElement, emptyPage, run } = require('./page.cjs');

/** A chat of 2000 px that is [height] tall and stands [away] px above its end, with what visual-novel.js does to it. */
function openChat({ height, away, clean = true }) {
    const page = emptyPage();
    const listeners = {};
    let observed = null;
    const chat = emptyElement({
        scrollHeight: 2000, clientHeight: height, scrollTop: 2000 - height - away,
        addEventListener: (type, listener) => { listeners[type] = listener; },
    });
    let place = chat.scrollTop;
    const inRange = (top) => Math.max(0, Math.min(top, chat.scrollHeight - chat.clientHeight));
    Object.defineProperty(chat, 'scrollTop', { get: () => inRange(place), set: (top) => { place = inRange(top); } });
    run(page, 'st-selectors.js');
    const S = page.__ttSelectors;
    page.document.querySelector = (selector) => (selector === S.dom.chat ? chat : null);
    page.document.body.classList.contains = (name) => clean && name === S.cleanClass;
    page.ResizeObserver = class { constructor(work) { observed = work; } observe() {} };
    run(page, 'visual-novel.js');
    page.__ttBridgeParts.at(-1)({ post() {}, refreshBackground() {}, keepReadingPlace: (change) => change() }).onReady();
    return {
        away: () => chat.scrollHeight - chat.scrollTop - chat.clientHeight,
        /** The chat gets [next] tall. [movedBy]: how far SillyTavern then moves it up by itself. */
        resize(next, movedBy) {
            chat.clientHeight = next;
            chat.scrollTop -= movedBy;
            listeners.scroll();
            observed();
        },
    };
}

test('a chat at its end stays there when SillyTavern moves it up once more as the keyboard closes', () => {
    const chat = openChat({ height: 400, away: 0 });
    chat.resize(700, 300);
    assert.strictEqual(chat.away(), 0);
});

test('a chat that was scrolled up keeps its lower edge as the keyboard opens and closes', () => {
    const chat = openChat({ height: 700, away: 300 });
    chat.resize(400, -300);
    assert.strictEqual(chat.away(), 300);
    chat.resize(700, 300);
    assert.strictEqual(chat.away(), 300);
});

test('a chat that was scrolled up by less than the keyboard takes does not jump to its end', () => {
    const chat = openChat({ height: 700, away: 100 });
    chat.resize(400, -300);
    chat.resize(700, 0);
    assert.strictEqual(chat.away(), 100);
});

test("in full SillyTavern the app doesn't change how the chat moves", () => {
    const chat = openChat({ height: 400, away: 0, clean: false });
    chat.resize(700, 300);
    assert.strictEqual(chat.away(), 300);
});
