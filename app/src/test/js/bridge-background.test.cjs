// What lies behind the chat: the character's picture (visual novel mode) comes first, then the app's own background, then SillyTavern's.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { emptyPage, run, scriptsInOrder } = require('./page.cjs');
const { makeDom } = require('./dom.cjs');

const LOOK = { immersion: false, full: false, top: 200, tint: '#202a30', typing: false };

/** The page's calls and a look at its classes. [picture]: SillyTavern's own background. */
function page(picture) {
    const dom = makeDom();
    const background = dom.add('div#bg1');
    if (picture) background.style.backgroundImage = `url("${picture}")`;
    const window = emptyPage();
    Object.assign(window, {
        document: dom.document, Element: dom.Element, Event: dom.Event, MutationObserver: dom.MutationObserver, innerWidth: 400, innerHeight: 800,
        Image: class {}, getComputedStyle: () => ({ getPropertyValue: () => '', backgroundImage: 'none' }),
    });
    scriptsInOrder().forEach((name) => run(window, name));
    const has = (name) => dom.document.body.classList.contains(name);
    return { bridge: window.__ttBridge, look: () => ['tt-vn', 'tt-own-bg', 'tt-has-bg'].filter(has) };
}

test('the app\'s own background makes the page see-through and its text light, with or without one of SillyTavern\'s', () => {
    [null, 'backgrounds/forest.jpg'].forEach((picture) => {
        const { bridge, look } = page(picture);
        bridge.setChatBackground(true);
        assert.deepEqual(look(), ['tt-own-bg', 'tt-has-bg']);
        bridge.setChatBackground(false);
        assert.deepEqual(look(), picture ? ['tt-has-bg'] : []);
    });
});

test('it never shows together with visual novel mode, whichever is asked for first, and is back once that is off', () => {
    const { bridge, look } = page('backgrounds/forest.jpg');
    bridge.setChatBackground(true);
    bridge.setVisualNovel(LOOK);
    assert.deepEqual(look(), ['tt-vn']);
    bridge.setChatBackground(false);
    bridge.setChatBackground(true);
    assert.deepEqual(look(), ['tt-vn']);
    bridge.setVisualNovel(null);
    assert.deepEqual(look(), ['tt-own-bg', 'tt-has-bg']);
});
