// The app calls the page scripts by name, and they answer with messages by name. Neither side sees a typing mistake in the
// other, and nothing says so when it happens: the button just does nothing. So both are compared here.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { KOTLIN, MAIN, pageWith, scriptsInOrder } = require('./page.cjs');

const BRIDGE = path.join(KOTLIN, 'data/bridge');
const kotlin = fs.readdirSync(BRIDGE).filter((name) => name.endsWith('.kt')).map((name) => fs.readFileSync(path.join(BRIDGE, name), 'utf8')).join('\n');
const scripts = scriptsInOrder().map((name) => fs.readFileSync(path.join(MAIN, 'assets/web', name), 'utf8')).join('\n');

/** How many arguments the call has whose "(" is at [open] in [code]. */
function argumentCount(code, open) {
    let depth = 0;
    let count = 0;
    let isInText = false;
    let hasContent = false;
    for (let i = open; i < code.length; i++) {
        const sign = code[i];
        if (isInText) {
            if (sign === '\\') i++;
            else if (sign === '"') isInText = false;
        } else if (sign === '"') {
            isInText = hasContent = true;
        } else if ('([{'.includes(sign)) {
            depth++;
        } else if (')]}'.includes(sign)) {
            depth--;
            if (depth === 0) return count + (hasContent ? 1 : 0);
        } else if (sign === ',' && depth === 1) {
            count++;
            hasContent = false;
        } else if (!/\s/.test(sign)) {
            hasContent = true;
        }
    }
    throw new Error('No end of the call at ' + open);
}

/** `{ name, count }` for each call of a page function in the Kotlin code, the name itself not counted. */
const calls = Array.from(kotlin.matchAll(/\bcall\(\s*"(\w+)"/g), (match) => ({
    name: match[1], count: argumentCount(kotlin, match.index + 'call'.length) - 1,
}));

test('every page function the app calls is there and takes as many arguments as it gets', () => {
    const bridge = pageWith(...scriptsInOrder()).__ttBridge;
    assert.ok(calls.length > 150, 'the calls were found in the Kotlin code');
    const wrong = calls.filter(({ name, count }) => typeof bridge[name] !== 'function' || bridge[name].length !== count)
        .map(({ name, count }) => `${name}: the app sends ${count}, the page takes ${typeof bridge[name] === 'function' ? bridge[name].length : 'no such call'}`);
    assert.deepEqual(wrong, []);
});

test('the app calls every function the page offers', () => {
    const bridge = pageWith(...scriptsInOrder()).__ttBridge;
    const called = new Set(calls.map(({ name }) => name));
    assert.deepEqual(Object.keys(bridge).filter((name) => typeof bridge[name] === 'function' && !called.has(name)), []);
});

test('the app knows every message the page sends', () => {
    const parser = fs.readFileSync(path.join(BRIDGE, 'BridgeMessageParser.kt'), 'utf8');
    const known = new Set(Array.from(parser.matchAll(/^ *"(\w+)" ->/gm), (match) => match[1]));
    const sent = new Set(Array.from(scripts.matchAll(/\bpost\(\s*'(\w+)'/g), (match) => match[1]));
    assert.ok(sent.size > 60, 'the messages were found in the scripts');
    assert.deepEqual(Array.from(sent).filter((type) => !known.has(type)), []);
});
