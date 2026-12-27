// TravelingTavern bridge part for pictures: whether a message of the user's asks the character for a picture. Injected by
// the app before pictures.js, which shows a button then. Nothing is sent, stored or asked of an AI here.
//
// English only. It looks for ways of asking, not for fixed sentences, and says no when in doubt: the user can always ask
// for a picture in the Scene sheet.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    /** Words that change nothing about what is asked for. They are taken out first. */
    const FILLERS = /,? ?\b(?:really|please|pls|plz|just|quick|quickly|cute|nice|little|maybe|perhaps|possibly|kindly|actually|also|totally|like,)(?![\w'])(?: ?,)?/g;
    const SHORT_FORMS = {
        u: 'you', ya: 'you', ur: 'your', gimme: 'give me', lemme: 'let me', wanna: 'want to', another: 'a', an: 'a', one: 'a',
        pics: 'pic', picture: 'pic', pictures: 'pic', photo: 'pic', photos: 'pic', photograph: 'pic', photographs: 'pic', selfies: 'selfie',
        yourself: 'you', us: 'me',
    };

    /** In front of a request these make it something else: refused, told about somebody, or in the past. */
    const SPOILED_BEFORE = /\b(?:not?|never|stop|quit|without|nobody|hate|enough|sick|tired|(?:do|does|did|ca|wo|would|should|could|must|is|are|was|were|have|has|had|ai)nt|cannot|he|hes|hed|she|shes|shed|they|theyre|theyd|said|says|asked|told|remember|used|when|if|whether|sent)\b/;
    const TAKEN_BACK = /\b(?:never ?mind|jk|just kidding|kidding|forget it|or not)\b|\bbut (?:dont|not)[\s.!?]*$/;
    const ALREADY_THERE = /^(?:that )?(?:you|i|we|he|she|they) (?:\w+ )?(?:sent|took|made|posted|showed|gave|had|have)\b/;

    /** What may stand in front of a command to the character. */
    const CALLS = '(?:(?:ok|okay|k|hey|hi|hello|well|so|and|but|yes|yeah|yep|yup|sure|fine|alright|right|now|then|oh|ooh|aww|aw|lol|haha|come on|cmon|go on|babe|baby|honey|love|dear|sweetie|first) )*';
    const YOU_DO = '(?:' + CALLS + '|(?:.* )?(?:(?:can|could|will|would) you|you (?:can|could|should|must|have to|need to)|(?:i (?:want|need|would like|would love)|id (?:like|love))(?: for)? you to) )';
    const SOME = '(?:a |some |more |a more )?';
    /** A selfie can be a "mirror selfie"; with a picture, a word in between can be what it shows. */
    const THING = SOME + '(?:(?:(?!(?:to|of|for|with|and|or|your|my|the|than|about|from|that|if|in|on|pic|you|her|him|them|everyone|someone)\\b)\\w+ ){0,2}(selfie)|(pic))\\b(.*)$';
    const WAYS = [
        YOU_DO + '(?:send|show|give|text|take|snap) (?:over )?me (?:over )?',
        YOU_DO + '(?:send|take|snap) ',
        '(?:.* )?(?:can|could|may) i (?:see|get|have) ',
        CALLS + 'let me see ',
        '(?:.* )?(?:i (?:want|need|would like|would love)|id (?:like|love))(?: to (?:see|have|get))? ',
    ].map(function (way) { return new RegExp('^' + way + THING); });
    const ONLY_SELFIE = new RegExp('^' + CALLS + SOME + 'selfie$');

    /** Words behind a request that say nothing about the picture. */
    const TAIL = /(?: |^)(?:(?:right )?now|today|tonight|too|again|then|sometime|for me|to me|if you (?:can|want|dont mind)|ok|okay|babe|baby|honey|love|dear|sweetie|lol|haha)$/;
    const THEMSELVES = /^of (?:you|your (?:face|smile|hair|eyes|outfit))\b(?! and\b)/;
    /** What they are wearing now is a picture of them too; what they were wearing isn't. */
    const WORN = /^of (?:what|whatever|the (?:outfit|clothes)) (?:you(?:re| are) wearing|you wear|you(?:ve| have)(?: got)? on)$/;
    const NO_PICTURE = /^ ?(?:sticks?|mode|camera|app|filter|ring)\b/;
    const SOMETHING = /^of (?!(?:me|myself|you|this|that$|what|how|why|who|where)\b)\w/;

    function withoutTail(text) {
        let rest = text.trim();
        while (TAIL.test(rest)) rest = rest.replace(TAIL, '').trim();
        return rest;
    }

    /** What [clause] asks for: `selfie`, `picture` or null. [isAsked]: it ends in a question mark, or says please. */
    function wishIn(clause, isAsked) {
        if (isAsked && ONLY_SELFIE.test(withoutTail(clause))) return 'selfie';
        for (let i = 0; i < WAYS.length; i++) {
            const found = WAYS[i].exec(clause);
            const wish = found ? thingIn(found, i === 1) : null;
            if (wish) return wish;
        }
        return null;
    }

    /** [isForAnyone]: nothing said who it is for ("take a picture"). */
    function thingIn(found, isForAnyone) {
        const rest = withoutTail(found[3].replace(/ (?:and|or|because)\b.*$/, function (more) { return /^of you/.test(found[3].trim()) ? more : ''; }));
        if (ALREADY_THERE.test(rest) || NO_PICTURE.test(rest)) return null;
        if (found[1]) return /^(?:with (?:me|you)|to (?!me\b))/.test(rest) ? null : 'selfie';
        if (rest === '') return isForAnyone && !/^(?:.* )?send /.test(found[0]) ? null : 'selfie';
        if (THEMSELVES.test(rest) || WORN.test(rest)) return 'selfie';
        return SOMETHING.test(rest) ? 'picture' : null;
    }

    /** [text] in small letters, without actions, quotes, apostrophes and emoji, and with the words this file knows. */
    function plain(text) {
        return String(text).toLowerCase()
            .replace(/\*[^*]*\*|"[^"]*"|“[^”]*”|«[^»]*»/g, ' . ')
            .replace(/['’‘`]/g, '')
            .replace(/[^\p{L}\p{N}\s.,!?;:]/gu, ' ')
            .replace(/[ \t]+/g, ' ');
    }

    /**
     * What the user asks the character for in [text], a whole message: `selfie`, a picture of the character; `picture`, one of
     * something else; or null for neither.
     */
    window.__ttPictureAsked = function (text) {
        const all = plain(text);
        if (TAKEN_BACK.test(all)) return null;
        let before = '';
        let isGoingOn = false;
        for (const sentence of all.match(/[^.!?;:\n]+[.!?;:\n]*/g) || []) {
            const isAsked = /\?/.test(sentence) || /\b(?:please|pls|plz)\b/.test(sentence);
            const words = sentence.replace(FILLERS, ' ').replace(/[^\p{L}\p{N}\s,]/gu, ' ')
                .replace(/[a-z]+/g, function (word) { return Object.prototype.hasOwnProperty.call(SHORT_FORMS, word) ? SHORT_FORMS[word] : word; });
            // "My boss said: …" goes on behind the colon.
            if (!isGoingOn) before = '';
            isGoingOn = /:\s*$/.test(sentence);
            for (const part of words.split(/,|\b(?:so|but)\b/)) {
                const clause = part.replace(/\s+/g, ' ').trim();
                const wish = wishIn(clause, isAsked);
                const lead = before + ' ' + clause.replace(/\b(?:selfie|pic)\b.*$/, '');
                if (wish) return SPOILED_BEFORE.test(lead) ? null : wish;
                before = before + ' ' + clause;
            }
        }
        return null;
    };
})();
