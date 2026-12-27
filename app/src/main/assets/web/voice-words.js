// TravelingTavern bridge part for the words of a voice note: what a voice says for a message's text, and the marks that
// tell it how. Injected by the app before voice.js, which uses it. Pure functions: nothing here reads the page or the chat.
//
// A mark stands in square brackets where the voice changes: a sound such as [laughs], or a direction such as [softly].
// Which voice can do them, and how each is written for it, is in voice-services.js.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const MAX_READ_CHARS = 3000;

    /** The five sounds, each with everything that counts as it. */
    const SOUNDS = {
        laughs: ['laughs', 'laugh', 'laughing', 'laughter', 'chuckles', 'giggles'],
        sighs: ['sighs', 'sigh', 'sighing'],
        exhales: ['exhales', 'exhale', 'breathes out'],
        whispers: ['whispers', 'whisper', 'whispering'],
        crying: ['crying', 'cries', 'cry', 'sobs', 'sobbing'],
    };
    const MAX_MARK_WORDS = 4;
    const MAX_MARK_CHARS = 40;
    const DIRECTION = /^[\p{L}\p{M} ,'’-]+$/u;
    /**
     * A pair of square brackets that isn't in another, in code, in HTML or part of a link: the last group. What comes before
     * it here is passed over.
     */
    const BRACKETS = /(```|~~~)[\s\S]*?(?:\1|$)|``[^\n]*?``|`[^`\n]*`|<!--[\s\S]*?(?:-->|$)|<(style|script|pre|code)\b[\s\S]*?(?:<\/\2\s*>|$)|<\/?[a-z][^<>]*>|!?\[[^\[\]]*\]\([^()\s]*(?:\s+"[^"]*")?\)|(\[(?:[^\[\]]|\[[^\[\]]*\])*\])/gi;

    /** Characters without a meaning: one stands in for each mark, out of the way of everything that is taken out of a text. */
    const FIRST_STAND_IN = 0xe000;
    const MAX_STAND_INS = 6400;
    const STAND_INS = /[\ue000-\uf8ff]/g;

    const CHARS_PER_SECOND = 15;
    /** Chinese, Japanese and Korean, where one character is about a syllable. */
    const SYLLABLES = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}\p{Script=Hangul}]/gu;
    const SYLLABLES_PER_SECOND = 5;

    // ---- Marks

    /** The one of SOUNDS that [words] mean, or null. */
    function soundOf(words) {
        const plain = words.trim().toLowerCase().replace(/\s+/g, ' ');
        return Object.keys(SOUNDS).find(function (sound) { return SOUNDS[sound].indexOf(plain) >= 0; }) || null;
    }

    function isDirection(words) {
        const count = words.split(/[ ,]+/).filter(function (word) { return /\p{L}/u.test(word); }).length;
        return DIRECTION.test(words) && words.length <= MAX_MARK_CHARS && count >= 1 && count <= MAX_MARK_WORDS;
    }

    /** [text] with what [replace] returns for each mark in it: it gets the mark as written, and its sound or null for a direction. */
    function replaceMarks(text, replace) {
        return text.replace(BRACKETS, function (part, fence, tag, brackets) {
            if (!brackets) return part;
            const words = brackets.slice(1, -1);
            const sound = soundOf(words);
            return sound || isDirection(words) ? replace(part, sound) : part;
        });
    }

    /**
     * [text] without its marks and the spaces and empty lines they leave behind. Everything else stays as it is, actions
     * between stars too.
     */
    function withoutMarks(text) {
        const mark = String.fromCharCode(FIRST_STAND_IN);
        // It can't be told from a mark then.
        if (text.indexOf(mark) >= 0) return text;
        const marked = replaceMarks(text, function () { return mark; });
        if (marked === text) return text;
        const lines = [];
        let isAfterGap = false;
        // Stars around nothing but a mark belong to it.
        marked.replace(/(?<![^\s"“„«(])(\*{1,3}|_{1,3})\ue000(?:[ \t]*\ue000)*\1(?![\p{L}\p{N}*_])/gu, mark).split('\n').forEach(function (line) {
            const left = line.replace(/[ \t]*\ue000(?:[ \t]*\ue000)*[ \t]*/g, spaceLeft);
            const isBlank = left.trim() === '';
            if (left !== line && isBlank) {
                isAfterGap = lines.length === 0 || lines[lines.length - 1].trim() === '';
            } else if (!isBlank || !isAfterGap) {
                lines.push(left);
                isAfterGap = false;
            }
        });
        // The empty lines before a mark that was all there was after them.
        const end = /\s*$/.exec(marked)[0];
        return marked.trimEnd().slice(-1) === mark ? lines.join('\n').trimEnd() + end : lines.join('\n');
    }

    /**
     * What stays of a mark in [line] and the spaces around it, [run] at [at]: one space, unless nothing belongs there. A space
     * the text has before a sign, as in "Hi [laughs] ;)" or in French, stays.
     */
    function spaceLeft(run, at, line) {
        const before = line.slice(0, at);
        const after = line.slice(at + run.length);
        const isInQuotes = (before.match(/"/g) || []).length % 2 === 1;
        const isInStars = (before.match(/\*/g) || []).length % 2 === 1;
        const isAtStart = !before || /[(“„«「『]$/.test(before) || (isInQuotes && /"$/.test(before)) || /(?:^|[\s"“„«(])[*_]+$/.test(before);
        const isAtEnd = !after || (!/\s$/.test(run) && /^(?:[,!?;:)”»」』]|\.(?!\.))/.test(after)) || (isInQuotes && /^"/.test(after)) || (isInStars && /^\*/.test(after));
        return isAtStart || isAtEnd || run.trim() === run ? '' : ' ';
    }

    /** The words of [text] in small letters, without the signs around them. */
    function plainWords(text) {
        return text.toLowerCase().split(/\s+/).map(function (word) {
            return word.replace(/^[^\p{L}]+|[^\p{L}]+$/gu, '');
        }).filter(Boolean);
    }

    /** The sound an action of a few words is, such as "laughs softly" or "She sighs."; [name]: whose it is. Null for any other. */
    function soundInAction(action, name) {
        const words = plainWords(action.replace(STAND_INS, ' '));
        if (words.length > MAX_MARK_WORDS) return null;
        const names = plainWords(String(name || ''));
        const starts = ['he', 'she', 'they', names.join(' '), names[0]].filter(Boolean)
            .filter(function (who) { return (words.join(' ') + ' ').indexOf(who + ' ') === 0; })
            .map(function (who) { return who.split(' ').length; });
        return [0].concat(starts).reduce(function (found, from) {
            return found || soundOf(words[from] || '') || soundOf(words.slice(from, from + 2).join(' '));
        }, null);
    }

    // ---- What is read aloud

    /** A pair of quotation marks and what is between them; an unclosed one runs to the end, as after Stop. */
    const QUOTED = /"([^"]*)(?:"|$)|“([^“”]*)(?:”|$)|„([^“”"]*)(?:[“”"]|$)|«([^«»]*)(?:»|$)|»([^«»]*)(?:[«»]|$)|「([^」]*)(?:」|$)|『([^』]*)(?:』|$)/g;
    const QUOTE_AT_EDGE = /^["“„«»「『]|["“”«»」』]$/;

    /**
     * What a voice says for a message's [text]: without its actions, thoughts, notes in brackets, code, HTML and
     * links, and without formatting signs. When it starts or ends with a quotation mark, only the quoted parts.
     * At most MAX_READ_CHARS, up to the end of a sentence. '' when no words are left, whatever the voice can do.
     *
     * [acting], for a voice that can act: `{ sounds, directions, name }`. Marks stay where they stand then, and a short action
     * that is a sound becomes one. `sounds`: how the voice wants each of SOUNDS; `directions`: it takes any mark as
     * written; else directions are left out. `name`: the character's.
     */
    function readAloud(text, acting) {
        const plain = spokenWords(String(text == null ? '' : text), null);
        if (!acting || !plain) return plain;
        // A star before a mark can make an action of what are words without it.
        return withStandIns(String(text), acting) || plain;
    }

    function hasWords(text) {
        return /[\p{L}\p{N}]/u.test(text);
    }

    function withStandIns(text, acting) {
        const said = [];
        const standInFor = function (mark) {
            if (!mark || said.length >= MAX_STAND_INS) return ' ';
            said.push(mark);
            return String.fromCharCode(FIRST_STAND_IN + said.length - 1);
        };
        // The end of one that Stop cut off isn't a word either.
        const marked = replaceMarks(text.replace(STAND_INS, ''), function (mark, sound) {
            return standInFor(acting.directions ? mark : sound && acting.sounds[sound]);
        }).replace(/\[[\p{L}\p{M} ,'’-]{0,40}$/u, '');
        const spoken = spokenWords(marked, function (action) {
            const inner = action.slice(1, -1);
            if (!inner.replace(STAND_INS, '').trim()) return ' ' + inner + ' ';
            const sound = soundInAction(inner, acting.name);
            return sound ? ' ' + standInFor(acting.sounds[sound]) + ' ' : ' ';
        });
        return spoken.replace(STAND_INS, function (standIn) { return said[standIn.charCodeAt(0) - FIRST_STAND_IN] || ''; });
    }

    /** [soundFor], for a text with stand-ins: what an action becomes. */
    function spokenWords(text, soundFor) {
        const words = withoutSigns(withoutEmphasis(withoutBlocks(text), soundFor || function () { return ' '; }));
        const edges = soundFor ? words.replace(STAND_INS, '').trim() : words;
        const spoken = QUOTE_AT_EDGE.test(edges) ? quotedParts(words, soundFor !== null) || words : words;
        return hasWords(spoken) ? shortened(spoken) : '';
    }

    function withoutBlocks(text) {
        let left = text.replace(/\r\n?/g, '\n')
            .replace(/(```|~~~)[\s\S]*?(?:\1|$)/g, '\n')
            .replace(/``[^\n]*?``|`[^`\n]*`/g, ' ')
            .replace(/<!--[\s\S]*?(?:-->|$)/g, '')
            .replace(/<(style|script|pre|code)\b[\s\S]*?(?:<\/\1\s*>|$)/gi, ' ')
            .replace(/<\/?(?:br|p|div|li|ul|ol|h[1-6]|tr|table|hr)\b[^<>]*>/gi, '\n')
            .replace(/<\/?[a-z][^<>]*>/gi, '')
            .replace(/^[ \t]*>.*$/gm, '')
            .replace(/!?\[[^\[\]]*\]\([^()\s]*(?:\s+"[^"]*")?\)/g, '')
            .replace(/(?:https?:\/\/|www\.)\S+/gi, '');
        // From the inside out, for one pair of brackets in another.
        for (let before = null; before !== left;) {
            before = left;
            left = left.replace(/\[[^\[\]]*\]/g, ' ');
        }
        return left;
    }

    /** Without what stands between single stars or underscores: actions, for which [soundFor] says what is left, also one that Stop cut off. Bold text keeps its words. */
    function withoutEmphasis(text, soundFor) {
        return text
            .replace(/^[ \t]*(?:[-*_=][ \t]*){3,}$/gm, '')
            .replace(/^[ \t]*[-*+][ \t]+/gm, '')
            .replace(/\*{2,}|_{2,}/g, '')
            .replace(/\*(?=[^\s*])[^*\n]*(?:\n(?!\s*\n)[^*\n]*)*\*/g, function (part) { return /\s\*$/.test(part) ? part : soundFor(part); })
            .replace(/(?<![\p{L}\p{N}_])_(?=[^\s_])[^_\n]*(?:\n(?!\s*\n)[^_\n]*)*(?<=\S)_(?![\p{L}\p{N}_])/gu, function (part) { return soundFor(part); })
            .replace(/(^|\s)\*(?=[^\s*])[^*\n]*(?:\n(?!\s*\n)[^*\n]*)*$/, '$1')
            .replace(/(^|\s)_(?=[^\s_])[^_\n]*(?:\n(?!\s*\n)[^_\n]*)*$/, '$1');
    }

    function withoutSigns(text) {
        return text
            .replace(/^[ \t]*#{1,6}[ \t]+/gm, '')
            .replace(/[*~`|\\]/g, '')
            .replace(/_/g, ' ')
            .replace(/[ \t\u00a0]+/g, ' ')
            .replace(/ +([,.!?;:…])/g, '$1')
            .replace(/ *\n\s*/g, '\n')
            .trim();
    }

    /** The quoted parts of [text]; [hasStandIns]: each with the marks right before it. */
    function quotedParts(text, hasStandIns) {
        let end = 0;
        return Array.from(text.matchAll(QUOTED), function (match) {
            const marks = hasStandIns ? /[\ue000-\uf8ff\s]*$/.exec(text.slice(end, match.index))[0].trim() : '';
            end = match.index + match[0].length;
            const part = match.slice(1).find(function (group) { return group !== undefined; }).trim();
            return part && marks ? marks + ' ' + part : part;
        }).filter(Boolean).join(' ');
    }

    function shortened(text) {
        if (text.length <= MAX_READ_CHARS) return text;
        const head = text.slice(0, MAX_READ_CHARS);
        const ends = Array.from(head.matchAll(/[.!?…]+["”»')]*(?=\s)|[。！？]+[」』]*/g));
        const last = ends[ends.length - 1];
        if (last) return head.slice(0, last.index + last[0].length);
        const space = head.search(/\s\S*$/);
        // Never half of a character that takes two.
        return space > 0 ? head.slice(0, space) : head.replace(/[\ud800-\udbff]$/, '');
    }

    /** About how many seconds a voice needs for a message's [text]. */
    function secondsFor(text) {
        const words = readAloud(text);
        const syllables = (words.match(SYLLABLES) || []).length;
        return Math.max(1, syllables / SYLLABLES_PER_SECOND + (Array.from(words).length - syllables) / CHARS_PER_SECOND);
    }

    window.__ttVoiceWords = { readAloud: readAloud, withoutMarks: withoutMarks, secondsFor: secondsFor };
})();
