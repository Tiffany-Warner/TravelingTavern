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

    /**
     * [text] with what [replace] returns for each mark in it: it gets the mark as written, and its sound or null for a
     * direction. In a tracker "[calm]" is no mark: it stays.
     */
    function replaceMarks(text, replace) {
        const asides = text.indexOf('[') < 0 ? [] : asidesIn(text);
        return text.replace(BRACKETS, function (part, fence, tag, brackets, at) {
            if (!brackets || asides.some(function (range) { return at >= range[0] && at < range[1]; })) return part;
            const words = brackets.slice(1, -1);
            const sound = soundOf(words);
            return sound || isDirection(words) ? replace(part, sound) : part;
        });
    }

    /**
     * [text] without its marks and the spaces and empty lines they leave behind. Everything else stays as it is, actions
     * between stars too. [isKept], asked with the sound of each mark or null: that one stays.
     */
    function withoutMarks(text, isKept) {
        const mark = String.fromCharCode(FIRST_STAND_IN);
        // It can't be told from a mark then.
        if (text.indexOf(mark) >= 0) return text;
        const marked = replaceMarks(text, function (part, sound) { return isKept && isKept(sound) ? part : mark; });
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
     * [text] with a stand-in character for each mark, to show the marks where they are: `{ text, labels }`, with what each says
     * by its stand-in. [acting], as in [readAloud]: a mark that voice isn't given is left out. Null: all are there.
     */
    function withLabels(text, acting) {
        const labels = {};
        const given = !acting || acting.directions ? text : withoutMarks(text, function (sound) { return !!sound && !!acting.sounds[sound]; });
        const marked = replaceMarks(given, function (mark) {
            const count = Object.keys(labels).length;
            if (count >= MAX_STAND_INS) return '';
            const standIn = String.fromCharCode(FIRST_STAND_IN + count);
            labels[standIn] = mark.slice(1, -1).trim();
            return standIn;
        });
        return { text: marked, labels: labels };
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

    // ---- What isn't speech: trackers and status blocks that a preset or an extension has the model write along

    /** HTML that only shapes text: the words in it are the message's own. Any other pair holds something beside it. */
    const TEXT_TAGS = /^(?:a|b|big|br|center|del|em|font|hr|i|img|ins|mark|p|q|s|small|span|strike|strong|sub|sup|u)$/i;
    /** Never speech, also when nothing else is there. Another unknown pair around everything may be the reply itself. */
    const ASIDE_TAGS = /track|stat(?:s|e|us)?$|status|details|summary|inventory|hud|think|reason|^(?:style|script|pre|code)$/i;
    const TAG = /<(\/?)([a-z][\w:-]*)\b[^<>]*>/gi;
    /** Kept away from the search for lines with fields. */
    const HIDDEN = /(```|~~~)[\s\S]*?(?:\1|$)|<!--[\s\S]*?(?:-->|$)/g;

    const EMOJI_START = /^(?:\p{Extended_Pictographic}[\ufe0f\u200d\u{1f3fb}-\u{1f3ff}]*\s*)+/u;
    /** "Mood: calm", with the name of the field as the group. What is in quotes after it is said by someone. */
    const FIELD = /^([\p{L}\p{N}][\p{L}\p{M}\p{N} '’()/&.-]{0,39}?)[\s*_]*[:：][\s*_]*(?!["“„«»「『]|\/\/)/u;
    const MAX_FIELD_WORDS = 5;
    /** One of these is enough where the reply doesn't begin with it. */
    const KNOWN_FIELD = /^(?:current )?(?:time|date|day|location|place|weather|mood|emotions?|outfit|clothes|clothing|position|status|tracker|affection|relationship|inner thoughts|inventory)$/i;
    const SEPARATOR = /^[\s*_=~—–-]*$/;
    const MAX_TITLE_WORDS = 6;
    /** Pairs of tags in one another that are looked into; a reply has a few. */
    const MAX_DEPTH = 10;

    function blanked(text, ranges) {
        return ranges.reduce(function (left, range) {
            return left.slice(0, range[0]) + left.slice(range[0], range[1]).replace(/[^\n]/g, ' ') + left.slice(range[1]);
        }, text);
    }

    /** Where in [text], from [from] to [to], pairs of tags hold something beside the words, as `[start, end, innerStart, innerEnd, name]`. */
    function pairsIn(text, from, to) {
        const tags = Array.from(text.slice(from, to).matchAll(TAG)).filter(function (tag) { return !TEXT_TAGS.test(tag[2]); });
        const pairs = [];
        const lastEnds = new Map(tags.map(function (tag, i) { return [tag[1] + tag[2].toLowerCase(), i]; }));
        for (let i = 0; i < tags.length; i++) {
            if (tags[i][1]) continue;
            const name = tags[i][2].toLowerCase();
            const start = from + tags[i].index;
            const innerStart = start + tags[i][0].length;
            let depth = 1;
            let end = lastEnds.get('/' + name) > i ? i : tags.length;
            while (depth > 0 && ++end < tags.length) {
                if (tags[end][2].toLowerCase() === name) depth += tags[end][1] ? -1 : 1;
            }
            if (end < tags.length) {
                const innerEnd = from + tags[end].index;
                pairs.push([start, innerEnd + tags[end][0].length, innerStart, innerEnd, name]);
                i = end;
            } else if (ASIDE_TAGS.test(name)) {
                // Stop, or the end of the reply's length, cut it off.
                pairs.push([start, to, innerStart, to, name]);
                break;
            }
        }
        return pairs;
    }

    /** [pairsIn] without the pairs that hold the reply itself, because there are no words outside. */
    function pairsBeside(text, from, to, depth = 0) {
        const pairs = pairsIn(text, from, to);
        const outside = blanked(text, pairs).slice(from, to).replace(HIDDEN, ' ').replace(TAG, ' ');
        if (hasWords(outside) || depth >= MAX_DEPTH) return pairs;
        return pairs.reduce(function (all, pair) {
            return all.concat(ASIDE_TAGS.test(pair[4]) ? [pair] : pairsBeside(text, pair[2], pair[3], depth + 1));
        }, []);
    }

    /**
     * Where in [text] square brackets begin a line and end one, over any number of lines, as `[start, end]`. Marks for the voice
     * aren't among them. One that is never closed goes up to the next empty line.
     */
    function bracketBlocks(text) {
        const blocks = [];
        const starts = /^[ \t*_]*\[/gm;
        for (let start = starts.exec(text); start !== null; start = starts.exec(text)) {
            const signs = /[\[\]]|\n[ \t]*\n/g;
            signs.lastIndex = starts.lastIndex;
            let depth = 1;
            let gap = text.length;
            let sign = signs.exec(text);
            for (; sign !== null; sign = signs.exec(text)) {
                if (sign[0] === '[') depth += 1;
                else if (sign[0] === ']') depth -= 1;
                else gap = Math.min(gap, sign.index);
                if (depth === 0) break;
            }
            const end = sign === null ? gap : signs.lastIndex;
            const inner = text.slice(starts.lastIndex, sign === null ? end : end - 1);
            const isWhole = sign === null || /^[ \t*_]*(?:\n|$)/.test(text.slice(end, end + 20));
            // One that Stop cut off may be a mark.
            if (!isWhole || soundOf(inner) || isDirection(inner) || !hasWords(inner)) continue;
            blocks.push([start.index, end]);
            starts.lastIndex = end;
        }
        return blocks;
    }

    /** The field [part] of a line is, in small letters; '' for an emoji in front of a few words, null for neither. */
    function fieldOf(part) {
        const plain = part.replace(/^[\s>*_#•+-]+/, '');
        const words = plain.replace(EMOJI_START, '').replace(/^[\s*_]+/, '');
        const field = FIELD.exec(words);
        const isClock = field && /\d$/.test(field[1]) && /^[\s*_]*[:：]\d/.test(words.slice(field[1].length));
        if (field && !isClock && /\p{L}/u.test(field[1]) && field[1].trim().split(/\s+/).length <= MAX_FIELD_WORDS) return field[1].trim().toLowerCase();
        return words !== plain && hasWords(words) && words.length <= 120 ? '' : null;
    }

    /**
     * What [line] is: `{ kind, field }`. `blank` (also a line of dashes), `row` (surely part of a tracker), `field`, `icon`,
     * `item` (of a list) or `text`.
     */
    function kindOf(line) {
        const trimmed = line.trim();
        if (SEPARATOR.test(trimmed)) return { kind: 'blank' };
        if (/^\|.*\|$/.test(trimmed)) return { kind: 'row' };
        const parts = trimmed.split(/[|•]/).filter(hasWords);
        if (parts.length > 1 && parts.some(function (part) { return fieldOf(part) !== null; })) return { kind: 'row' };
        if (/^\(.*\)$/.test(trimmed) && fieldOf(trimmed.slice(1, -1))) return { kind: 'row' };
        const field = fieldOf(trimmed);
        if (field !== null) return field ? { kind: 'field', field: field } : { kind: 'icon' };
        return { kind: /^[-*+•]\s/.test(trimmed) ? 'item' : 'text' };
    }

    /** Whether [lines], next to each other and all of a kind that a tracker has, are one. [isFirst]: the reply begins with them. */
    function isTracker(lines, isFirst) {
        const fields = new Set(lines.map(function (line) { return line.field; }).filter(Boolean));
        const icons = lines.filter(function (line) { return line.kind === 'icon'; }).length;
        return lines.some(function (line) { return line.kind === 'row' || (!isFirst && KNOWN_FIELD.test(line.field || '')); }) ||
            fields.size > 1 || (fields.size > 0 && icons > 0) || icons > 2;
    }

    /** A short line that looks like the title of what comes after it. */
    function isTitle(line) {
        const trimmed = line.trim();
        const isMarked = /^#{1,6}\s/.test(trimmed) || /^(\*\*|__).+\1[:：]?$/.test(trimmed) || /[:：=][*_]*$/.test(trimmed) || EMOJI_START.test(trimmed);
        return isMarked && trimmed.split(/\s+/).length <= MAX_TITLE_WORDS;
    }

    /** Where in [text] lines stand that are a tracker, such as "Mood: calm" under "Place: the kitchen" or a block in square brackets, as `[start, end]`. */
    function trackerLines(text) {
        const blocks = bracketBlocks(text);
        let at = 0;
        const lines = text.split('\n').map(function (line) {
            const start = at;
            at += line.length + 1;
            const isInBlock = blocks.some(function (block) { return start < block[1] && start + line.length > block[0]; });
            return Object.assign({ text: line, start: start, end: start + line.length }, isInBlock && line.trim() ? { kind: 'row' } : kindOf(line));
        });
        const ranges = [];
        for (let i = 0; i < lines.length; i++) {
            if (['row', 'field', 'icon'].indexOf(lines[i].kind) < 0) continue;
            let last = i;
            for (let next = i + 1; next < lines.length && lines[next].kind !== 'text'; next++) {
                if (lines[next].kind !== 'blank') last = next;
            }
            let first = i;
            while (first > 0 && lines[first - 1].kind === 'blank') first--;
            const isFirst = first === 0;
            if (isTracker(lines.slice(i, last + 1), isFirst)) {
                if (!isFirst && isTitle(lines[first - 1].text)) first--;
                ranges.push([lines[first].start, lines[last].end]);
            }
            i = last;
        }
        return ranges;
    }

    /** The parts of a message's [text] that are no speech, in order: `[start, end]` each. */
    function asidesIn(text) {
        const pairs = pairsBeside(text, 0, text.length);
        const rest = blanked(text, pairs).replace(HIDDEN, function (part) { return part.replace(/[^\n]/g, ' '); });
        return pairs.concat(trackerLines(rest)).sort(function (a, b) { return a[0] - b[0]; });
    }

    function withoutAsides(text) {
        let end = 0;
        return asidesIn(text).map(function (range) {
            const before = text.slice(end, range[0]);
            end = Math.max(end, range[1]);
            return before + '\n';
        }).join('') + text.slice(end);
    }

    // ---- What is read aloud

    /** A pair of quotation marks and what is between them; an unclosed one runs to the end, as after Stop. */
    const QUOTED = /"([^"]*)(?:"|$)|“([^“”]*)(?:”|$)|„([^“”"]*)(?:[“”"]|$)|«([^«»]*)(?:»|$)|»([^«»]*)(?:[«»]|$)|「([^」]*)(?:」|$)|『([^』]*)(?:』|$)/g;
    const QUOTE_AT_EDGE = /^["“„«»「『]|["“”«»」』]$/;

    /**
     * What a voice says for a message's [text]: without trackers and status blocks, its actions, thoughts, notes in brackets, code, HTML and
     * links, and without formatting signs. When it starts or ends with a quotation mark, only the quoted parts.
     * At most MAX_READ_CHARS, up to the end of a sentence. '' when no words are left, whatever the voice can do.
     *
     * [acting], for a voice that can act: `{ sounds, directions, name }`. Marks stay where they stand then, and a short action
     * that is a sound becomes one. `sounds`: how the voice wants each of SOUNDS; `directions`: it takes any mark as
     * written; else directions are left out. `name`: the character's.
     */
    function readAloud(text, acting) {
        const said = withoutAsides(String(text == null ? '' : text).replace(/\r\n?/g, '\n'));
        const plain = spokenWords(said, null);
        if (!acting || !plain) return plain;
        // A star before a mark can make an action of what are words without it.
        return withStandIns(said, acting) || plain;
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

    window.__ttVoiceWords = { readAloud: readAloud, withoutMarks: withoutMarks, withLabels: withLabels, secondsFor: secondsFor };
})();
