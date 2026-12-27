// TravelingTavern bridge part for pictures: the button Make selfie, or Make picture, under a reply when the user asked
// the character for one. Injected by the app after picture-ask.js, which reads the user's message, and before pictures.js,
// which calls the factory below once with its kit. SillyTavern's names come only from window.__ttSelectors.
//
// Whether it shows is worked out from the last two messages each time the chat is drawn. It is never saved, and it
// asks nobody for anything until it is tapped.
(function () {
    'use strict';
    if (window.__ttBridge) return;

    const OFFER_ID = 'tt-picture-offer';
    const ICON = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M21,19V5c0,-1.1 -0.9,-2 -2,-2H5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2zM8.5,13.5l2.5,3.01L14.5,12l4.5,6H5l3.5,-4.5z"/></svg>';
    const LABELS = { selfie: 'Make selfie', picture: 'Make picture' };
    /** Who may charge, by who sets up a selfie. [who]: who describes the moment. */
    function costOf(setup, who) {
        if (setup === 'me') return 'You set it up first.';
        if (setup === 'check') return who + ' may charge for it. You check it before the picture is made.';
        return who + ' and your picture service may charge for it.';
    }

    /** [shared], from pictures.js: `{ messages, isPicture, isBlocked, begin, el, button }`. */
    window.__ttPictureOffer = function (kit, shared) {
        const S = window.__ttSelectors;
        const M = S.message;

        /** What the user asked for and hasn't got yet: `{ wish, words, chat, setup }`, `wish` being `selfie` or `picture`; or null. */
        function offer() {
            const chat = kit.openChat();
            const profiles = kit.pictureProfiles();
            if (!chat || !profiles.sendsWhenAsked(chat.characterId) || !profiles.isSetUp() || shared.isBlocked()) return null;
            if (kit.replyRunning(kit.context()) || kit.chatLoading() || kit.chatIncomplete()) return null;
            const last = shared.messages().slice(-2);
            if (last.length < 2 || !last[0][M.isUser] || last[0][M.isSystem] || last[1][M.isUser] || last[1][M.isSystem]) return null;
            if (shared.isPicture(last[1]) || !String(last[1][M.text] || '').trim()) return null;
            const words = String(last[0][M.text] || '');
            const wish = window.__ttPictureAsked(words);
            return wish ? { wish: wish, words: words, chat: { characterId: chat.characterId, chatFile: chat.chatFile }, setup: profiles.selfieSetup() } : null;
        }

        function onTap() {
            const now = offer();
            if (!now) {
                draw();
                return;
            }
            const isSelfie = now.wish === 'selfie';
            if (now.setup === 'me') {
                kit.post('pictureSetUp', { characterId: now.chat.characterId, chatFile: now.chat.chatFile, isSelfie: isSelfie });
                return;
            }
            const profile = kit.pictureProfiles().byDefault();
            shared.begin(now.chat, isSelfie
                ? { kind: 'selfie', profileId: profile.id }
                : { kind: 'other', profileId: profile.id, isSent: true, asked: now.words }).then(function (error) {
                if (error) kit.post('pictureRefused', { error: error });
            });
        }

        /** The button at the end of the open chat, right after its last message. */
        function draw() {
            const chat = document.querySelector(S.dom.chat);
            const now = chat ? offer() : null;
            let box = document.getElementById(OFFER_ID);
            if (!now) {
                if (box) box.remove();
                return;
            }
            const isNew = !box;
            if (isNew) {
                box = shared.el('div', '', null);
                box.id = OFFER_ID;
                const button = shared.button('tt-picture-offer-button', box, onTap);
                shared.el('span', 'tt-picture-offer-icon', button).innerHTML = ICON;
                shared.el('span', 'tt-picture-offer-label', button);
                shared.el('div', 'tt-picture-offer-cost', box);
            }
            const label = box.children[0].children[1];
            if (label.textContent !== LABELS[now.wish]) label.textContent = LABELS[now.wish];
            const cost = costOf(now.setup, kit.pictureProfiles().byDefault().describer ? 'Your connection profile' : 'Your chat AI');
            if (box.children[1].textContent !== cost) box.children[1].textContent = cost;
            const isAtEnd = chat.scrollHeight - chat.scrollTop - chat.clientHeight < 80;
            const messages = document.querySelectorAll(S.dom.chat + ' ' + S.chatScreen.message);
            const last = messages[messages.length - 1];
            if (last && last.nextElementSibling !== box) chat.insertBefore(box, last.nextElementSibling);
            if (isNew && isAtEnd) chat.scrollTop = chat.scrollHeight;
        }

        return { draw: draw };
    };
})();
