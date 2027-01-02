// Loads the app's page scripts (assets/web) into a stand-in for SillyTavern's page, without a browser. Its document is empty:
// nothing is found in it and nothing happens in it, which is enough for scripts to define their functions.
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const MAIN = path.join(__dirname, '../../main');
const KOTLIN = path.join(MAIN, 'java/com/tiffles/travelingtavern');

/** An element that finds nothing and does nothing, but keeps its attributes. [extra]: what a test wants to be different. */
function emptyElement(extra) {
    const attributes = new Map();
    return Object.assign({
        style: { display: '', setProperty() {}, removeProperty() {} }, dataset: {}, children: [], childNodes: [], value: '',
        scrollHeight: 0, scrollTop: 0, clientHeight: 0,
        classList: { add() {}, remove() {}, toggle() {}, contains: () => false },
        addEventListener() {}, removeEventListener() {}, dispatchEvent() {},
        setAttribute: (name, value) => { attributes.set(name, String(value)); }, removeAttribute: (name) => { attributes.delete(name); },
        getAttribute: (name) => attributes.get(name) ?? null, hasAttribute: (name) => attributes.has(name),
        appendChild: (child) => child, insertBefore: (child) => child, append() {}, remove() {}, matches: () => false, closest: () => null, contains: () => false,
        querySelector: () => null, querySelectorAll: () => [],
        getBoundingClientRect: () => ({ top: 0, bottom: 0, left: 0, right: 0, height: 0, width: 0 }),
    }, extra);
}

/** Time that only passes in `advance`, which runs the timers that are due on the way. */
function makeClock() {
    const timers = new Map();
    let now = 0;
    let lastId = 0;
    const settle = () => new Promise((resolve) => setImmediate(resolve));
    return {
        now: () => now,
        pending: () => timers.size,
        setTimeout(work, ms) { timers.set(++lastId, { at: now + Math.max(0, ms || 0), work }); return lastId; },
        clearTimeout(id) { timers.delete(id); },
        async advance(ms) {
            const end = now + ms;
            for (;;) {
                await settle();
                let next = null;
                for (const [id, timer] of timers) if (timer.at <= end && (!next || timer.at < next[1].at)) next = [id, timer];
                if (!next) break;
                timers.delete(next[0]);
                now = next[1].at;
                next[1].work();
            }
            now = end;
            await settle();
        },
    };
}

/** A page with nothing in it. [posted]: the messages the scripts sent to the app. */
function emptyPage() {
    const posted = [];
    const page = {
        console, URL, URLSearchParams, TextEncoder, TextDecoder, Blob, File, FormData, structuredClone, AbortController, atob, btoa, performance,
        posted,
        TravelingTavern: { postMessage: (message) => posted.push(JSON.parse(message)) },
        location: new URL('http://192.0.2.1:8000/'),
        navigator: { userAgent: '' },
        document: {
            ...emptyElement(), readyState: 'complete', body: emptyElement(), head: emptyElement(), documentElement: emptyElement(),
            createElement: () => emptyElement(), getElementById: () => null,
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

/** Runs the script [name] of assets/web in [page]. Its `import(…)` becomes [page]'s own `importModule(…)`: there is no server to load a module from. */
function run(page, name) {
    const source = fs.readFileSync(path.join(MAIN, 'assets/web', name), 'utf8').replace(/\bimport\(/g, 'importModule(');
    vm.runInContext(source, page, { filename: name });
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

module.exports = { KOTLIN, MAIN, emptyElement, emptyPage, makeClock, pageWith, plain, run, scriptsInOrder };
