// TravelingTavern bridge part for the emotion of the newest reply, which visual novel mode shows as the character's picture.
// Injected by the app after voice-services.js and voice-words.js, whose helpers it uses, and before bridge.js, which calls the
// factory below once with its kit. SillyTavern's names come only from window.__ttSelectors.
//
// SillyTavern works the emotion out with its own small model on the user's computer: no AI service, no cost. That endpoint is the
// only thing asked here, whatever is picked for Character Expressions, and never one of SillyTavern's functions for it, which
// may ask the chat's AI. No chat is read from the server or changed, and nothing in the chat waits for an answer.
//
// Each text is asked for once, also when nothing came back and also after a page reload: what was asked is remembered in
// sessionStorage, by a number made from the text. One request at a time in a page: before the model is there, a second one would start its
// download a second time. The text and the emotion of a message are never logged or posted as an error.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** Once the model is known to be there, and before that: the first answer comes only after its download. */
    const READY_LIMIT_MS = 20000;
    const DOWNLOAD_LIMIT_MS = 600000;
    /** SillyTavern sends a text of this length and more as its first and last part. */
    const LONG_TEXT = 500;
    const PART_LENGTH = 250;
    const SERVER_ERROR = 500;
    const STORE_KEY = 'tt-emotions';
    const MAX_REMEMBERED = 200;
    /** Made up: asked only to have the model there. */
    const SAMPLE = 'What a lovely morning. I am so glad you came.';
    /** A thought of Mind read's: its line and the lines of the same quote after it. */
    const THOUGHT = /^[ \t]*>[ \t]*💭.*(?:\n[ \t]*>.*)*$/gmu;

    /** What went wrong; [why] is what the app is told: `failed` when SillyTavern says so, else `noAnswer`. */
    function problem(why, message) {
        return Object.assign(new Error(message), { why: why });
    }

    /** A number that stands for [text] (cyrb53). */
    function numberOf(text) {
        let a = 0xdeadbeef;
        let b = 0x41c6ce57;
        for (let i = 0; i < text.length; i++) {
            const code = text.charCodeAt(i);
            a = Math.imul(a ^ code, 2654435761);
            b = Math.imul(b ^ code, 1597334677);
        }
        a = Math.imul(a ^ (a >>> 16), 2246822507) ^ Math.imul(b ^ (b >>> 13), 3266489909);
        b = Math.imul(b ^ (b >>> 16), 2246822507) ^ Math.imul(a ^ (a >>> 13), 3266489909);
        return 4294967296 * (2097151 & b) + (a >>> 0);
    }

    (window.__ttBridgeParts = window.__ttBridgeParts || []).push(function (kit) {
        const S = window.__ttSelectors;
        const E = S.expressions;
        const M = S.message;

        /** The character whose emotions the app wants now, by avatar file; null: none. */
        let watched = null;
        let isReady = false;
        let isAsking = false;
        /** The `prepareEmotions` that waits for its turn, or null. */
        let toPrepare = null;
        /** What the app was told last since it began to watch: `{ chatFile, best }`. */
        let told = null;
        /** What was asked: `[number, label, score]`, without the last two when no answer came. Oldest first. */
        let asked = load();

        function load() {
            try {
                const kept = JSON.parse(sessionStorage.getItem(STORE_KEY));
                return Array.isArray(kept) ? kept.filter(Array.isArray) : [];
            } catch (e) {
                return [];
            }
        }

        function remember(number, best) {
            asked = asked.filter(function (one) { return one[0] !== number; }).concat([[number].concat(best || [])]).slice(-MAX_REMEMBERED);
            try {
                sessionStorage.setItem(STORE_KEY, JSON.stringify(asked));
            } catch (e) {
                kit.postError('Emotions not remembered: ' + (e && e.name));
            }
        }

        /** [message] is one of the character's that the AI reads: no picture, and no other side of a scene, also when that was made readable. */
        function counts(message) {
            if (!message || message[M.isUser] || message[M.isSystem] || kit.isPicture(message)) return false;
            const extra = message[M.extra] || {};
            const own = extra[S.scene.ownExtra] || {};
            return extra[E.extraType] !== E.narrator && own.side !== true && wordsOf(message) !== '';
        }

        /** What [message] says, without a secret thought and a voice note's marks. */
        function wordsOf(message) {
            const own = (message[M.extra] || {})[S.scene.ownExtra] || {};
            const text = String(message[M.text] || '').replace(THOUGHT, '');
            return (own.voice ? window.__ttVoiceWords.withoutMarks(text) : text).trim();
        }

        /** The open chat's newest message that counts: `{ chatFile, words, number }`, without words when it has none; null while that can't be said. */
        function newest() {
            const ctx = kit.context();
            const chat = kit.openChat();
            if (!ctx || !chat || chat.characterId !== watched) return null;
            if (kit.replyRunning(ctx) || kit.chatLoading() || kit.chatBeingRead()) return null;
            const messages = ctx[S.context.chat] || [];
            let at = messages.length - 1;
            while (at >= 0 && !counts(messages[at])) at--;
            if (at < 0) return { chatFile: chat.chatFile };
            const words = wordsOf(messages[at]);
            return { chatFile: chat.chatFile, words: words, number: numberOf(words) };
        }

        /** Tells the app the emotion of the newest message in [chatFile]; without [best] only that another chat is open. */
        function tell(chatFile, best) {
            const isSameChat = told !== null && told.chatFile === chatFile;
            if (isSameChat && (!best || (told.best && told.best[0] === best[0] && told.best[1] === best[1]))) return;
            told = { chatFile: chatFile, best: best };
            kit.post('emotion', { characterId: watched, chatFile: chatFile, label: best ? best[0] : null, score: best ? best[1] : 0 });
        }

        /** Does what is next: a preparation that waits, else the newest message. */
        function next() {
            if (isAsking) return;
            if (toPrepare !== null) prepare();
            else if (watched !== null) look();
        }

        function look() {
            const now = newest();
            if (!now) return;
            const known = now.words ? asked.find(function (one) { return one[0] === now.number; }) : [];
            tell(now.chatFile, known && known.length > 1 ? known.slice(1) : null);
            if (!known) ask(now);
        }

        async function ask(message) {
            isAsking = true;
            try {
                const utils = await kit.utilsModule();
                const now = watched !== null ? newest() : null;
                if (!now || now.number !== message.number) return;
                // Before it is sent: a page that is reloaded meanwhile doesn't ask again.
                remember(now.number, null);
                remember(now.number, await classify(prepared(utils, now.words)));
            } catch (e) {
                remember(message.number, null);
                kit.postError('Emotion: ' + (e && e.why ? e.message : e && e.name));
            } finally {
                isAsking = false;
                next();
            }
        }

        /** [words] as SillyTavern's extension sends them, but its macros aren't run: a saved message has none left. */
        function prepared(utils, words) {
            const plain = words.replace(/[*"]/g, '');
            if (words.length < LONG_TEXT) return utils[E.trimToEndSentence](plain).trim();
            const start = utils[E.trimToEndSentence](plain.slice(0, PART_LENGTH));
            return (start + ' ' + utils[E.trimToStartSentence](plain.slice(-PART_LENGTH))).trim();
        }

        /** Asks SillyTavern's own small model once for the emotion of [text]: `[label, score]` of the best one. */
        function classify(text) {
            return kit.whileAsking(function () {
                return window.__ttLimited(isReady ? READY_LIMIT_MS : DOWNLOAD_LIMIT_MS, new AbortController(), async function (signal) {
                    const unanswered = function () { throw problem('noAnswer', 'No answer'); };
                    const response = await kit.postJson(kit.context(), E.classifyPath, { [E.classifyText]: text }, signal).catch(unanswered);
                    // Another error comes from something in between, or a refused login.
                    if (!response.ok) throw problem(response.status === SERVER_ERROR ? 'failed' : 'noAnswer', 'HTTP ' + response.status);
                    const answer = await response.json().catch(unanswered);
                    const best = answer && Array.isArray(answer[E.classification]) ? answer[E.classification][0] : null;
                    if (!best || typeof best[E.label] !== 'string') throw problem('noAnswer', 'Not an emotion');
                    if (!isReady) {
                        isReady = true;
                        kit.post('emotionsReady', {});
                    }
                    return [best[E.label], Number(best[E.score]) || 0];
                });
            });
        }

        async function prepare() {
            const requestId = toPrepare;
            toPrepare = null;
            isAsking = true;
            let error = null;
            try {
                if (!isReady) await classify(SAMPLE);
            } catch (e) {
                kit.postError('Emotions not ready: ' + (e && e.why ? e.message : e && e.name));
                error = (e && e.why) || 'noAnswer';
            } finally {
                isAsking = false;
                kit.post('emotionsPrepared', { requestId: requestId, ok: error === null, error: error });
                next();
            }
        }

        return {
            actions: {
                /**
                 * From now on posts `emotion` for the open chat of [wanted] (`{ characterId, isReady }`): at once, and whenever its
                 * newest message says something else. Null: no more. `isReady`: the model has answered before on this server.
                 */
                watchEmotion: function (wanted) {
                    watched = wanted ? wanted.characterId : null;
                    isReady = isReady || !!(wanted && wanted.isReady);
                    told = null;
                    next();
                },
                /** Has SillyTavern get its model, with one made-up sentence. Answers `emotionsPrepared`: `failed` when it couldn't. */
                prepareEmotions: function (requestId) {
                    toPrepare = requestId;
                    next();
                },
            },
            onDecorate: function () {
                try {
                    next();
                } catch (e) {
                    kit.postError('Emotion not looked at: ' + (e && e.name));
                }
            },
        };
    });
})();
