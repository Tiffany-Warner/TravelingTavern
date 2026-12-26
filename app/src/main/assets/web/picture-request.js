// TravelingTavern bridge part for pictures: what is asked of the chat AI and of a picture service, and how their answers
// are read. Injected by the app before pictures.js, which does the asking. Nothing here sends anything, or knows the chat.
//
// A request to a picture service has only what is put together here: nothing of the chat's preset or connection.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** The app's own prompts. SillyTavern's names for the character and the user, and three of ours, are filled in here. */
    const SELFIE = `The attached picture shows {{char}}. Make a new picture of the same character. Art style: {{style}}. Keep the face, hair, eye color and body type exactly. Do not copy the clothes, pose or background.

Always the same: {{looks}}

Right now: {{moment}}

Position: Close-up from arm's length, slightly from above. {{char}} looks straight at the viewer, with one arm reaching toward the viewer and out of the picture.

If the description above asks for another angle or pose, follow that instead. The scene fills the whole picture, with no frame or border.`;
    const SCENE = `The attached picture shows {{char}}. Make a new picture with the same character. Art style: {{style}}. Keep the face, hair, eye color and body type exactly. Do not copy the clothes, pose or background.

Always the same: {{looks}}

The picture shows: {{moment}}

Show the place and what is happening, seen through the eyes of someone who is there, unless the description above says otherwise. The scene fills the whole picture, with no frame or border.`;
    const MOMENT = `Pause the story. Don't continue it. Describe what a camera would see of {{char}} at this moment: what {{char}} is wearing now, where {{char}} is, what {{char}} is doing, the expression, the light, and anyone else in view except {{user}}. Go by the newest messages. If the clothes were never mentioned, pick some that fit {{char}}, the place and the moment. Leave out {{char}}'s face, hair and body, unless something changed them, like wet hair. Answer with exactly two lines, in plain words and in English, at most 60 words together:
Outfit: what {{char}} is wearing
Scene: everything else`;
    /** For a model that only reads words, which gets a short description instead of a prompt. */
    const SELFIE_IN_WORDS = "Close-up selfie from arm's length, one person looking at the viewer, no phone visible.";
    const STYLE_OF_PORTRAIT = 'the same as in the attached picture';

    /** The most a description may have. */
    const MAX_MOMENT = 1500;
    /** The most that is shown of what a service said. */
    const MAX_WORDS = 300;
    /** The most of an answer's text that is kept while it is read. */
    const MAX_TEXT = 4000;

    const RATIOS = { tall: '2:3', square: '1:1', wide: '3:2' };
    const IMAGE_URL = /^data:image\/[a-z0-9.+-]+;base64,/i;

    // ---- Texts

    /** [prompt] with its placeholders filled in by [values]. A line with an empty `{{looks}}` goes; without `{{moment}}` it comes last. */
    function filledIn(prompt, values) {
        const text = values.moment && prompt.indexOf('{{moment}}') < 0 ? prompt + '\n\n{{moment}}' : prompt;
        const lines = text.split('\n').filter(function (line) { return values.looks || line.indexOf('{{looks}}') < 0; });
        // All at once, so what a value says is never filled in itself.
        return lines.join('\n').replace(/\{\{(char|user|looks|moment|style)\}\}/g, function (all, name) {
            return values[name] === undefined ? all : values[name];
        }).replace(/\n{3,}/g, '\n\n').trim();
    }

    /** What the chat AI is asked. [names]: `{ char, user }`. */
    function momentPrompt(names) {
        return filledIn(MOMENT, { char: names.char, user: names.user });
    }

    /**
     * What the picture service is asked. [about]: `{ kind, shows, hasPortrait, looks, style, char, user }`, `kind` being
     * `selfie`, `scene` or `other`.
     */
    function picturePrompt(about) {
        if (about.hasPortrait) {
            return filledIn(about.kind === 'selfie' ? SELFIE : SCENE, {
                char: about.char, user: about.user, looks: about.looks, moment: about.shows, style: about.style || STYLE_OF_PORTRAIT,
            });
        }
        return [about.kind === 'selfie' ? SELFIE_IN_WORDS : '', about.looks, about.shows, about.style ? 'Art style: ' + about.style : '']
            .map(asSentence).filter(Boolean).join(' ');
    }

    function asSentence(text) {
        const words = String(text || '').trim();
        return !words || /[.!?…]["”»')]*$/.test(words) ? words : words + '.';
    }

    /** What the chat AI's [answer] says the picture shows; '' when it says nothing. */
    function momentIn(answer) {
        const text = unquoted(withoutThinking(String(answer == null ? '' : answer)));
        const found = { outfit: '', scene: '' };
        const labels = Array.from(text.matchAll(/(^|\n|[.!?]["”]?[ \t]+)[ \t]*[-*_#>]*[ \t]*(outfit|scene)[*_]*[ \t]*:[*_]*/gi));
        labels.forEach(function (label, i) {
            const next = labels[i + 1];
            // The sentence end in front of a label in the same line belongs to the part before it.
            const end = next ? next.index + next[1].trimEnd().length : text.length;
            const name = label[2].toLowerCase();
            const part = unquoted(text.slice(label.index + label[0].length, end));
            if (part) found[name] = found[name] ? found[name] + ' ' + part : part;
        });
        const outfit = found.outfit ? asSentence('Wearing: ' + found.outfit) : '';
        const moment = labels.length > 0 ? [outfit, found.scene].filter(Boolean).join(' ') : text;
        return cutAtSentence(moment, MAX_MOMENT);
    }

    function withoutThinking(text) {
        return text
            .replace(/<(think|thinking|thought|reasoning)>[\s\S]*?(<\/\1>|$)/gi, '')
            // Some models leave out the first tag.
            .replace(/^[\s\S]*<\/(think|thinking|thought|reasoning)>/i, '')
            .trim();
    }

    function unquoted(text) {
        const words = text.trim();
        const inner = /^(?:"([^"]*)"|“([^“”]*)”|'([^']*)')$/.exec(words);
        return inner ? inner.slice(1).find(function (part) { return part !== undefined; }).trim() : words;
    }

    /** [text], or as many of its sentences as fit in [max] characters. */
    function cutAtSentence(text, max) {
        if (text.length <= max) return text;
        const head = text.slice(0, max);
        const end = Array.from(head.matchAll(/[.!?…]+["”»')]*(?=\s|$)|[。！？]+/g)).pop();
        if (end) return head.slice(0, end.index + end[0].length);
        const space = head.search(/\s\S*$/);
        return space > 0 ? head.slice(0, space) : head.replace(/[\ud800-\udbff]$/, '');
    }

    /** The line the chat has for the picture. The AI reads a selfie's. */
    function messageText(kind, shows, names) {
        const words = shows.replace(/\s+/g, ' ');
        return kind === 'selfie' ? '[' + names.char + ' sends ' + names.user + ' a selfie. It shows: ' + words + ']' : '[A picture: ' + words + ']';
    }

    // ---- The request

    /**
     * The one request for a picture: `{ path, body }`. [profile]: a picture profile; [prompt]: the text; [portrait]: a `data:` URL
     * or null. [byChatRoute]: SillyTavern can ask OpenRouter for a picture where it asks for replies; before that it
     * has another address for it, which takes the same parts but passes no reason on.
     */
    function requestFor(profile, prompt, portrait, byChatRoute) {
        const R = window.__ttSelectors.pictures;
        const parts = [{ type: 'text', text: prompt }];
        if (portrait) parts.push({ type: 'image_url', image_url: { url: portrait } });
        const ratio = RATIOS[profile.shape] || RATIOS.tall;
        if (profile.service === 'openrouter' && !byChatRoute) {
            return { path: R.oldRoute, body: { [R.model]: profile.model, [R.oldPrompt]: parts, [R.oldRatio]: ratio } };
        }
        const body = {
            [R.source]: window.__ttSelectors.pictureServices.sources[profile.service],
            [R.stream]: true, [R.model]: profile.model, [R.messages]: [{ role: 'user', content: parts }],
        };
        if (profile.service === 'openrouter') {
            // JSON is YAML too, which SillyTavern expects here.
            body[R.extraParameters] = {
                [R.extraBody]: JSON.stringify({
                    modalities: profile.answersText ? ['image', 'text'] : ['image'], image_config: { aspect_ratio: ratio },
                }),
            };
        } else {
            // Left out, SillyTavern would send the size as the word "undefined".
            Object.assign(body, {
                [R.asksForPicture]: true, [R.ratio]: ratio, [R.resolution]: '',
                [R.thinking]: 'auto', [R.showsThinking]: false,
            });
        }
        return { path: R.chatRoute, body: body };
    }

    // ---- The answer

    /**
     * Reads a picture service's [response]: `{ picture }`, a `data:` URL; or `{ words }`, what the service said instead, null for
     * nothing; or `{ isLost: true }`, the answer broke off, so nobody knows. Rejects when the connection breaks.
     */
    async function readAnswer(response, path) {
        if (path === window.__ttSelectors.pictures.oldRoute) return readOldAnswer(response);
        if (!response.ok) return { words: wordsIn(await response.text()) };
        const answer = { picture: null, text: '', reason: null, error: null, isOver: false };
        const other = [];
        let hasData = false;
        await eachLine(response.body.getReader(), function (line) {
            if (line.startsWith('data:')) {
                hasData = true;
                const data = line.slice(5).trim();
                if (data === '[DONE]') answer.isOver = true;
                else take(answer, parsed(data));
            } else if (!hasData && line && !/^(?::|event:|id:|retry:)/.test(line)) {
                other.push(line);
            }
        }, function () { return answer.picture !== null; });
        // Not streamed after all.
        if (!hasData && other.length > 0) {
            const whole = parsed(other.join('\n'));
            if (whole) {
                answer.isOver = true;
                take(answer, whole);
            }
        }
        if (answer.picture) return { picture: answer.picture };
        const words = answer.error || shortWords(answer.text) || shortWords(answer.reason);
        // Without an end the picture may still have been made, whatever was written before it.
        return answer.isOver ? { words: words } : { isLost: true };
    }

    /** SillyTavern's own picture address: every failure is the same bare error. */
    async function readOldAnswer(response) {
        const answer = response.ok ? parsed(await response.text()) : null;
        const url = answer && typeof answer.image === 'string' ? 'data:image/' + (answer.format || 'png') + ';base64,' + answer.image : '';
        return IMAGE_URL.test(url) ? { picture: url } : { words: null, isMute: true };
    }

    /**
     * Calls [onLine] for every line of what [reader] reads. A picture is one line of several MB in many pieces, so they
     * are only put together at its end. Once [isEnough] the rest isn't waited for.
     */
    async function eachLine(reader, onLine, isEnough) {
        const decoder = new TextDecoder();
        let pieces = [];
        const take = function (text) {
            const lines = text.split('\n');
            lines.forEach(function (part, i) {
                pieces.push(part);
                if (i === lines.length - 1) return;
                onLine(pieces.join('').trim());
                pieces = [];
            });
        };
        for (;;) {
            const read = await reader.read();
            if (read.done) break;
            take(decoder.decode(read.value, { stream: true }));
            if (isEnough()) {
                reader.cancel().catch(function () { /* Nobody needs it. */ });
                return;
            }
        }
        take(decoder.decode() + '\n');
    }

    function parsed(text) {
        try {
            const value = JSON.parse(text);
            const first = Array.isArray(value) ? value[0] : value;
            return first && typeof first === 'object' ? first : null;
        } catch (e) {
            return null;
        }
    }

    function listOf(value) {
        return Array.isArray(value) ? value.filter(Boolean) : [];
    }

    /** Adds one piece of the answer, OpenRouter's or Google's, or all of it. The first picture counts. */
    function take(answer, data) {
        if (!data) return;
        if (data.error) answer.error = answer.error || wordsIn(data.error) || '';
        listOf(data.choices).forEach(function (choice) {
            if (choice.error) answer.error = answer.error || wordsIn(choice.error) || '';
            const message = choice.delta || choice.message || {};
            listOf(message.images).forEach(function (image) { takePicture(answer, image.image_url && image.image_url.url); });
            addText(answer, message.content);
            addText(answer, message.refusal);
            takeReason(answer, choice.finish_reason, choice.native_finish_reason);
        });
        listOf(data.candidates).forEach(function (candidate) {
            listOf(candidate.content && candidate.content.parts).forEach(function (part) {
                // What it draws and writes while it thinks isn't the answer.
                if (part.thought) return;
                if (part.inlineData) takePicture(answer, 'data:' + part.inlineData.mimeType + ';base64,' + part.inlineData.data);
                addText(answer, part.text);
            });
            takeReason(answer, candidate.finishReason, candidate.finishMessage);
        });
        const feedback = data.promptFeedback;
        if (feedback && feedback.blockReason) takeReason(answer, feedback.blockReason, feedback.blockReasonMessage);
        if (answer.error !== null) answer.isOver = true;
    }

    function takePicture(answer, url) {
        if (answer.picture === null && typeof url === 'string' && IMAGE_URL.test(url)) answer.picture = url;
    }

    function addText(answer, content) {
        const text = Array.isArray(content) ? content.map(function (part) { return part && part.text || ''; }).join('') : content;
        if (typeof text === 'string' && answer.text.length < MAX_TEXT) answer.text += text;
    }

    /** How it ended, for an answer that says nothing else: "stop" says nothing either. */
    function takeReason(answer, reason, words) {
        if (!reason) return;
        answer.isOver = true;
        if (!/^stop$/i.test(reason)) answer.reason = String(words || reason);
    }

    /** The service's own words in [value], an error or the text of one; null when there are none. */
    function wordsIn(value) {
        return shortWords(sayingIn(value, 0));
    }

    function sayingIn(value, depth) {
        if (depth > 5 || value === null || value === undefined) return '';
        if (typeof value === 'string') {
            const text = value.trim();
            if (!/^[{[]/.test(text)) return text;
            return sayingIn(parsed(text), depth + 1);
        }
        if (typeof value !== 'object') return '';
        // OpenRouter's own message only says that the service behind it had an error.
        const raw = value.metadata && sayingIn(value.metadata.raw, depth + 1);
        if (raw) return raw;
        return ['error', 'message', 'detail'].reduce(function (found, name) { return found || sayingIn(value[name], depth + 1); }, '');
    }

    /** [text] short enough to show; null for nothing, a web page, or only the name of a status. */
    function shortWords(text) {
        const words = String(text || '').replace(/\s+/g, ' ').trim();
        if (!words || /^<(!doctype|html)/i.test(words) || /^(internal server error|bad gateway|bad request|service unavailable|gateway time-?out)\.?$/i.test(words)) return null;
        return words.length <= MAX_WORDS ? words : words.slice(0, MAX_WORDS - 1).replace(/[\ud800-\udbff]$/, '').trimEnd() + '…';
    }

    window.__ttPictureRequest = Object.freeze({
        momentPrompt: momentPrompt, momentIn: momentIn, picturePrompt: picturePrompt, messageText: messageText,
        requestFor: requestFor, readAnswer: readAnswer, filledIn: filledIn,
    });
})();
