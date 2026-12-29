// Loads the app's page scripts (assets/web) into a stand-in for SillyTavern's page, without a browser. Its document is empty:
// nothing is found in it and nothing happens in it, which is enough for scripts to define their functions.
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const MAIN = path.join(__dirname, '../../main');
const KOTLIN = path.join(MAIN, 'java/com/tiffles/travelingtavern');

function emptyElement() {
    return {
        style: { setProperty() {}, removeProperty() {} }, dataset: {}, children: [], childNodes: [],
        classList: { add() {}, remove() {}, toggle() {}, contains: () => false },
        addEventListener() {}, removeEventListener() {}, setAttribute() {}, removeAttribute() {}, getAttribute: () => null,
        appendChild: (child) => child, append() {}, remove() {}, matches: () => false, closest: () => null,
        querySelector: () => null, querySelectorAll: () => [],
    };
}

/** A page with nothing in it. [posted]: the messages the scripts sent to the app. */
function emptyPage() {
    const posted = [];
    const page = {
        console, URL, TextEncoder, TextDecoder, Blob, AbortController, atob, btoa, performance,
        posted,
        TravelingTavern: { postMessage: (message) => posted.push(JSON.parse(message)) },
        location: new URL('http://192.0.2.1:8000/'),
        navigator: { userAgent: '' },
        document: {
            ...emptyElement(), readyState: 'complete', body: emptyElement(), head: emptyElement(), documentElement: emptyElement(),
            createElement: emptyElement, getElementById: () => null,
        },
        MutationObserver: class { observe() {} disconnect() {} },
        ResizeObserver: class { observe() {} disconnect() {} },
        sessionStorage: { getItem: () => null, setItem() {}, removeItem() {} },
        fetch: () => new Promise(() => {}),
        // Nothing runs later: a test never waits for a script's own timers.
        setTimeout: () => 0, clearTimeout() {}, setInterval: () => 0, clearInterval() {}, requestAnimationFrame: () => 0,
        addEventListener() {}, removeEventListener() {}, matchMedia: () => ({ matches: false, addEventListener() {} }),
        getComputedStyle: () => ({ getPropertyValue: () => '' }),
    };
    page.window = page;
    return vm.createContext(page);
}

/** Runs the script [name] of assets/web in [page]. */
function run(page, name) {
    vm.runInContext(fs.readFileSync(path.join(MAIN, 'assets/web', name), 'utf8'), page, { filename: name });
}

/** An empty page after the scripts [names] ran in it, in that order. */
function pageWith(...names) {
    const page = emptyPage();
    names.forEach((name) => run(page, name));
    return page;
}

/** The page's scripts in the order the app puts them in (BridgeInstaller.kt). */
function scriptsInOrder() {
    const list = /SCRIPT_ASSETS = listOf\(([^)]*)\)/.exec(fs.readFileSync(path.join(KOTLIN, 'data/bridge/BridgeInstaller.kt'), 'utf8'))[1];
    return Array.from(list.matchAll(/"web\/([^"]+)"/g), (match) => match[1]);
}

/** What a page script returned, as a value of this test's own: one made in the page never counts as equal to one made here. */
function plain(value) {
    return value === undefined ? undefined : JSON.parse(JSON.stringify(value));
}

module.exports = { KOTLIN, MAIN, emptyPage, pageWith, plain, run, scriptsInOrder };
