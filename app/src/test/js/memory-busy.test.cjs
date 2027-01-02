// What waits while Memory Books works, and what doesn't have to while a memory only waits for the user's review.
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { openSillyTavern } = require('./sillytavern.cjs');

const KAI = 'Kai.png';

/** Kai's chat, with Memory Books on. `showJob(tone)` draws its list of jobs with one job in it, or none. `kit` is what a page script gets. */
async function openWithMemoryBooks(version = '9.6.1') {
    let kit = null;
    const presets = { Calm: { temperature: 1 }, Wild: { temperature: 2 } };
    let inUse = 'Calm';
    const app = await openSillyTavern({
        scripts: ['memory-books.js', 'presets.js'],
        parts: [(own) => { kit = own; return {}; }],
        setUp(server, st) {
            Object.assign(st.modules['/scripts/extensions.js'], { findExtension: () => ({ enabled: true }), getExtensionManifest: () => ({ version }) });
            st.modules['/scripts/openai.js'] = { settingsToUpdate: { temperature: ['#temp', 'temp_openai', false, false] }, getChatCompletionPreset: () => presets[inUse] };
            st.modules['/scripts/PromptManager.js'] = { chatCompletionDefaultPrompts: { prompts: [] } };
        },
    });
    const list = app.dom.add('div#stmb-jobs-rows');
    await app.open(KAI, 'Kai - 1');
    async function showJob(tone, status) {
        list.children.slice().forEach((row) => row.remove());
        if (tone) {
            const row = app.dom.add('div.stmb-jobs-row.stmb-jobs-tone-' + tone, list);
            row.setAttribute('data-job-id', 'job');
            app.dom.add('strong', row).textContent = 'Memory';
            app.dom.add('div.stmb-jobs-row-status', row).textContent = status;
        }
        await app.wait(100);
    }
    return Object.assign(app, { showJob, kit });
}

test("a memory that waits for its review doesn't block presets, Draft with AI or pictures", async () => {
    const app = await openWithMemoryBooks();
    await app.showJob('awaiting', 'Needs review');
    assert.notEqual((await app.ask('selectPreset', ['Wild', null])).error, 'busy');
    assert.equal(await app.kit.partWorking(), false);
    assert.equal(await app.kit.partBusy(), true, 'its lorebook and the page still have to stay');
});

test('a memory that is being made or is next blocks presets, Draft with AI and pictures', async () => {
    const app = await openWithMemoryBooks();
    for (const status of ['Generating', 'Queued']) {
        await app.showJob('running', status);
        assert.equal((await app.ask('selectPreset', ['Wild', null])).error, 'busy', status);
        assert.equal(await app.kit.partWorking(), true, status);
    }
    await app.showJob(null);
    assert.notEqual((await app.ask('selectPreset', ['Wild', null])).error, 'busy');
    assert.equal(await app.kit.partWorking(), false);
});

test('the list of jobs is read in Memory Books 9.7, and left alone in a version the app does not know', async () => {
    for (const [version, isRead] of [['9.7.0', true], ['9.8.0', false]]) {
        const app = await openWithMemoryBooks(version);
        await app.showJob('running', 'Generating');
        const posted = app.posted('memoryJobs').filter((message) => message.jobs.length > 0);
        assert.equal(posted.length > 0, isRead, version);
    }
});
