// Every SillyTavern / EchoText DOM selector and global name that JS reads lives here, so a
// SillyTavern update is a one-file fix for JS. clean-theme.css lists its own selectors in its header.
// Verified against SillyTavern 1.19.0.
(function () {
    'use strict';
    if (window.__ttSelectors) return;

    window.__ttSelectors = Object.freeze({
        /** SillyTavern's public context, or undefined while the app is still loading. */
        getContext: function () {
            const st = window.SillyTavern;
            return st && typeof st.getContext === 'function' ? st.getContext() : undefined;
        },

        /** Keys into context.event_types (values are looked up at runtime). */
        events: Object.freeze({
            ready: 'APP_READY',
            chatChanged: 'CHAT_CHANGED',
            messageReceived: 'MESSAGE_RECEIVED',
            /** (messageId, type) after a character message is drawn. */
            characterMessageRendered: 'CHARACTER_MESSAGE_RENDERED',
            /** (messageId) after a message of the user's is drawn. */
            userMessageRendered: 'USER_MESSAGE_RENDERED',
            /** (messageId), waited for once a message of the user's is in the chat and saved, before it is drawn and the prompt is built. */
            messageSent: 'MESSAGE_SENT',
            /** (type, options, dryRun); also fires for quiet generations and dry runs. */
            generationStarted: 'GENERATION_STARTED',
            /** (text) once impersonate has written its result into #send_textarea. */
            impersonateReady: 'IMPERSONATE_READY',
            /** (fileName without `.jsonl`) after the server deleted a character's chat file. */
            chatDeleted: 'CHAT_DELETED',
            /** Events after which the latest message or its swipes may have changed. */
            messagesChanged: Object.freeze([
                'MESSAGE_SWIPED',
                'MESSAGE_DELETED',
                'MESSAGE_RECEIVED',
                'CHARACTER_MESSAGE_RENDERED',
                'USER_MESSAGE_RENDERED',
            ]),
            /** Events after which the character list (or a last-chat time) may have changed. */
            charactersChanged: Object.freeze([
                'CHARACTER_EDITED',
                'CHARACTER_DELETED',
                'CHARACTER_RENAMED',
                'CHARACTER_DUPLICATED',
                'CHARACTER_PAGE_LOADED',
                'CHAT_CREATED',
                'CHAT_CHANGED',
                'MESSAGE_RECEIVED',
            ]),
        }),

        /** context.* members and character fields. */
        context: Object.freeze({
            eventSource: 'eventSource',
            eventTypes: 'event_types',
            characters: 'characters',
            characterId: 'characterId',
            chat: 'chat',
            selectCharacterById: 'selectCharacterById',
            getThumbnailUrl: 'getThumbnailUrl',
            /** Re-reads the character list from the server (/api/characters/all). */
            getCharacters: 'getCharacters',
            getRequestHeaders: 'getRequestHeaders',
            /**
             * (avatar) re-reads one card from the server and replaces its entry in `characters`.
             * Returns nothing and fails silently (verified live on 1.19.1): the entry not
             * being replaced is the only sign of a failed read.
             */
            getOneCharacter: 'getOneCharacter',
            getTokenCountAsync: 'getTokenCountAsync',
            saveSettingsDebounced: 'saveSettingsDebounced',
            /** The open chat's file name, without `.jsonl` (`characters[this_chid].chat`). */
            getCurrentChatId: 'getCurrentChatId',
            /**
             * eventSource's (event, listener): in front of, or behind, every listener there is now, also
             * for one that listens already. Verified in 1.19.1's lib/eventemitter.js.
             */
            listenFirst: 'makeFirst',
            listenLast: 'makeLast',
            /** Opens a chat file (name without `.jsonl`) of the selected character. */
            openCharacterChat: 'openCharacterChat',
            /** Clears and re-reads the open chat from the server; emits CHAT_CHANGED. */
            reloadCurrentChat: 'reloadCurrentChat',
            /** (id) deletes the whole message, swipes included; no popup without askConfirmation. */
            deleteMessage: 'deleteMessage',
            /**
             * (name) shows a lorebook as saved in SillyTavern's own editor, which keeps a copy of the selected one and
             * saves that whole. Does nothing for a lorebook that isn't selected there. Verified in 1.19.1 and 1.20.1.
             */
            reloadLorebookEditor: 'reloadWorldInfoEditor',
            /** (id, message) draws a message's text again. */
            updateMessageBlock: 'updateMessageBlock',
            stopGeneration: 'stopGeneration',
            /** { to(event, direction, { forceMesId, forceSwipeId }) }: past the last swipe it generates. */
            swipe: 'swipe',
            chatMetadata: 'chatMetadata',
            /**
             * () saves the open chat with its metadata (script.js saveChatConditional): a character's
             * chat POSTs to `api.chatSaves[0]`. Swallows a failed save (console.error only), so the
             * caller watches the request. Verified in 1.19.1.
             */
            saveMetadata: 'saveMetadata',
            extensionSettings: 'extensionSettings',
            /** The open character's name, as SillyTavern puts it on its messages. */
            name2: 'name2',
            /** The open group's id; falsy outside a group chat. */
            groupId: 'groupId',
            /** () empties the chat's DOM (not the `chat` array). */
            clearChat: 'clearChat',
            /** () draws the `chat` array. */
            printMessages: 'printMessages',
            /** () saves the open chat (`saveChatConditional`); the session lease wraps its request. */
            saveChat: 'saveChat',
            /**
             * SillyTavern's `menu_type` when getContext() was called (read a fresh context each time).
             * While it is `menuTypeCreate` (the Create character form is open), world-info.js's
             * charSetAuxWorlds only changes the form's draft, not the saved links. Verified in 1.19.1.
             */
            menuType: 'menuType',
            menuTypeCreate: 'create',
            /**
             * getContext().constants.unset: SillyTavern's UNSET_VALUE ('__@@UNSET@@__'). In a
             * merge-attributes body, a key set to it is deleted from the card (the server's
             * processUnsetSentinels). Verified in 1.19.1 (st-context.js, src/endpoints/characters.js).
             */
            constants: 'constants',
            constantsUnset: 'unset',
            /**
             * SillyTavern's slash command registry. `commands[name].callback(args, value)` runs a
             * command without the parser, so `{{user}}`, quotes and pipes in its text stay as typed.
             */
            slashCommandParser: 'SlashCommandParser',
            /**
             * (text, macros) replaces SillyTavern's macros in text, plus the extra `macros` given
             * (`{ name: value }`). Memory Books runs a side prompt's text through it with no extra
             * macros to find custom ones: any `{{…}}` left over (checked in 1.19.1, Memory Books 9.6.1).
             */
            substituteParamsExtended: 'substituteParamsExtended',
        }),
        character: Object.freeze({
            id: 'avatar',
            name: 'name',
            /** The file name of the character's open chat, without .jsonl; getCurrentChatId() reads it from here. */
            chatFile: 'chat',
            /** The card file's ctimeMs: changes whenever the card or its picture is written. */
            changedAt: 'date_added',
            description: 'description',
            firstMessage: 'first_mes',
            /** The example chats, one text; `<START>` stands before each (see `ExampleChats` in the app). */
            exampleChats: 'mes_example',
            /** The card's V2 data; holds `alternate_greetings`. */
            data: 'data',
            alternateGreetings: 'alternate_greetings',
            personality: 'personality',
            scenario: 'scenario',
            tags: 'tags',
            /** Paths into the card for the fields that exist only in its V2 data. */
            notes: Object.freeze(['data', 'creator_notes']),
            startInstructions: Object.freeze(['data', 'system_prompt']),
            endInstructions: Object.freeze(['data', 'post_history_instructions']),
            madeBy: Object.freeze(['data', 'creator']),
            version: Object.freeze(['data', 'character_version']),
            /** The Character's Note; SillyTavern uses depth 4 and role `system` when they're missing. */
            reminder: Object.freeze(['data', 'extensions', 'depth_prompt', 'prompt']),
            reminderDepth: Object.freeze(['data', 'extensions', 'depth_prompt', 'depth']),
            reminderFrom: Object.freeze(['data', 'extensions', 'depth_prompt', 'role']),
            /**
             * The V1 notes. The desktop shows them when `data.creator_notes` is empty, and
             * /char-update never writes them. Verified in 1.19.1's script.js.
             */
            oldNotes: 'creatorcomment',
            /** The card file's own text; missing on a lazy-loaded character. */
            rawCard: 'json_data',
            /**
             * Missing in the raw text of a V1 card. SillyTavern then builds `data` from the V1 fields
             * on every read, but a merge writes only what it was sent, so the rest of `data` would be
             * gone from then on (1.19.1, tried on a live page). The values are what a desktop save writes.
             */
            spec: 'spec',
            specVersion: 'spec_version',
            v2Spec: 'chara_card_v2',
            v2SpecVersion: '2.0',
            /**
             * True on a lazy-loaded character (config `performance.lazyLoadCharacters`): it has
             * only name, avatar, chat, dates and a few `data` fields, no greetings.
             */
            shallow: 'shallow',
        }),
        message: Object.freeze({
            isUser: 'is_user',
            isSystem: 'is_system',
            name: 'name',
            text: 'mes',
            /** The shown swipe's date; the bridge's stale check compares it. */
            sendDate: 'send_date',
            swipes: 'swipes',
            swipeId: 'swipe_id',
            swipeInfo: 'swipe_info',
            extra: 'extra',
            genStarted: 'gen_started',
            genFinished: 'gen_finished',
        }),
        /** chat_metadata.tainted: false until the chat gets past its greeting. */
        chatMetadataTainted: 'tainted',
        /**
         * chat_metadata.integrity: script.js sets `chat_metadata = {}` right before each `getChat()`
         * (selectCharacterById, openCharacterChat, doNewChat), and a getChat that loaded sets
         * `integrity` (a new uuid if the file had none). Missing while a character is selected =
         * its chat is still loading (1.19.1).
         */
        chatMetadataIntegrity: 'integrity',
        /**
         * Continue in a new chat (continue-chat.js). script.js's saveChat({ chatName, withMetadata, chatData })
         * writes another chat file of the open character: `chat_metadata` with `withMetadata` over it (a key set
         * to undefined is left out) and the messages of `chatData`. The open chat stays as it is. It swallows
         * its errors, and asks to type OVERWRITE when the file exists. Tried on 1.19.1.
         */
        newChat: Object.freeze({
            save: 'saveChat',
            options: Object.freeze({ file: 'chatName', metadata: 'withMetadata', messages: 'chatData' }),
            /** RossAscends-mods.js export: () → the time as SillyTavern puts it in a new chat's file name. */
            fileTime: 'humanizedDateTime',
            /** utils.js export: () → a new `integrity`. Works on plain http, where crypto.randomUUID doesn't exist. */
            newId: 'uuidv4',
            /**
             * What a new chat takes along from `chat_metadata`: what the user set for the chat, never what
             * the story produced. Each is a path: a whole key, or one entry of an object. Anything not listed
             * stays behind. The lorebook and Manual mode's pick may then be pointed to a copy.
             */
            carried: Object.freeze([
                ['persona'],
                ['world_info'],
                ['note_prompt'], ['note_interval'], ['note_depth'], ['note_position'], ['note_role'],
                ['custom_background'], ['chat_backgrounds'],
                ['scenario'], ['mes_example'], ['system_prompt'],
                ['cfg_guidance_scale'], ['cfg_negative_prompt'], ['cfg_positive_prompt'], ['cfg_prompt_combine'],
                ['cfg_groupchat_individual_chars'], ['cfg_prompt_insertion_depth'], ['cfg_prompt_separator'],
                // cfg-scale.js still reads these three older names and moves them to the ones above.
                ['cfg_negative_combine'], ['cfg_negative_insertion_depth'], ['cfg_negative_separator'],
                ['STMemoryBooks', 'memoryProfileKey'], ['STMemoryBooks', 'manualLorebook'],
                ['script_injects', 'tt-mind-read'],
            ]),
            /** A copied lorebook's name ends in this and a number. */
            bookPart: ' Part ',
        }),
        /** The app's prompts the user can change (app-prompts.js). */
        appPrompts: Object.freeze({
            /** script.js export: () saves the settings; swallows its errors, and SETTINGS_UPDATED follows only a save that worked. */
            saveSettings: 'saveSettings',
            settingsSaved: 'SETTINGS_UPDATED',
            /** extensionSettings: the app's own settings; `scene` and `realTime` in it hold the changed prompts. */
            ownSettings: 'travelingtavern',
        }),
        /**
         * Voice notes (voice.js). A character's audio is a file of the user's in SillyTavern, never part of
         * `extra.media`, `extra.file` or `extra.files`, which SillyTavern sends to the model. Tried on 1.19.1.
         */
        voice: Object.freeze({
            /** POST `{ name, data }` (Base64) answers `{ path }`; POST `{ path }`. */
            uploadPath: '/api/files/upload',
            deletePath: '/api/files/delete',
            fileName: 'name',
            fileData: 'data',
            filePath: 'path',
            folder: '/user/files/',
            fileStart: 'tt-voice-',
            /** A file's ending by what the sound is; SillyTavern goes by it when it sends the file. */
            fileEnds: Object.freeze({
                'audio/mp4': '.m4a', 'audio/mpeg': '.mp3', 'audio/wav': '.wav', 'audio/ogg': '.ogg', 'audio/flac': '.flac', 'audio/aac': '.aac',
            }),
            audioType: 'audio/mp4',
            /** The only paths ever fetched or deleted. */
            ownFile: /^\/?user\/files\/tt-voice-[A-Za-z0-9_-]+\.[a-z0-9]+$/,
            /** (messageId) once the user's change to a message is in the page, before SillyTavern saves it. */
            edited: 'MESSAGE_EDITED',
            /** A message's text in its card. */
            messageText: '.mes_text',
            /** message.extra: a text to draw in place of the message's own (translations). */
            displayText: 'display_text',
            /** script.js: what the Send button does, with the text in its box. Resolves when the reply is over. */
            send: 'sendTextareaMessage',
            /** chat_metadata: the chat this one is a branch or checkpoint of. message.extra: the ones made from that message. */
            mainChat: 'main_chat',
            branches: 'branches',
            checkpoint: 'bookmark_link',
        }),
        /**
         * Voice services (voice-services.js). SillyTavern's server asks them and adds the key itself. Read in 1.19.1's
         * src/endpoints/speech.js, openai.js and secrets.js, and scripts/secrets.js.
         */
        voiceServices: Object.freeze({
            /** POST `{}` answers ElevenLabs' own answer, `{ voices: [{ voice_id, name, labels, preview_url }] }`. */
            elevenLabsVoices: '/api/speech/elevenlabs/voices',
            /** POST `{ voiceId, request: { model_id, text } }` answers the audio. */
            elevenLabsSpeech: '/api/speech/elevenlabs/synthesize',
            elevenLabsVoice: 'voiceId',
            elevenLabsRequest: 'request',
            elevenLabsModel: 'model_id',
            elevenLabsText: 'text',
            /**
             * POST `{ provider_endpoint, model, input, voice, response_format, speed }` answers what that address
             * sends, always called `audio/mpeg`. It gets the active key of `customSecret`, whatever the address.
             */
            customSpeech: '/api/openai/custom/generate-voice',
            speechAddress: 'provider_endpoint',
            speechModel: 'model',
            speechText: 'input',
            speechVoice: 'voice',
            speechFormat: 'response_format',
            speechSpeed: 'speed',
            /**
             * What it answers with status 500 when it couldn't reach the address, the service's own words otherwise.
             * Also when SillyTavern blocks the address (src/private-request-filter.js, on by itself since 1.20 when
             * the server listens on the network); the reason is only in SillyTavern's console.
             */
            speechUnreached: 'Internal server error',
            /** script.js live export: "SillyTavern 1.20.1 …", without a number until the server has said it. */
            version: 'displayVersion',
            /**
             * Speech to text: POST a form with one file, `avatar`, and `model`; answers the service's own JSON, `{ text }`,
             * 400 without a key and 500 when the service failed.
             */
            hear: Object.freeze({
                elevenlabs: '/api/speech/elevenlabs/recognize',
                groq: '/api/openai/groq/transcribe-audio',
                mistral: '/api/openai/mistral/transcribe-audio',
                openai: '/api/openai/transcribe-audio',
            }),
            hearFile: 'avatar',
            hearModel: 'model',
            hearText: 'text',
            /** Option of getRequestHeaders: the browser sets the form's own content type. */
            withoutContentType: 'omitContentType',
            /** SECRET_KEYS members. The last three are also the chats' keys for these services. */
            elevenLabsSecret: 'ELEVENLABS',
            hearSecrets: Object.freeze({ groq: 'GROQ', mistral: 'MISTRALAI', openai: 'OPENAI' }),
            customSecret: 'CUSTOM_OPENAI_TTS',
            /** One secret_state entry's own id, which writeSecret answers. */
            secretId: 'id',
            /**
             * POST `{}` answers secret_state as it is on the server: an entry list per SECRET_KEYS value, null for none,
             * and `{}` when it couldn't be read.
             */
            readPath: '/api/secrets/read',
            /** POST `{ key, id }` makes that entry the active one. */
            rotatePath: '/api/secrets/rotate',
            rotateKey: 'key',
            rotateId: 'id',
            /** secrets.js export: reads secret_state again. */
            readSecrets: 'readSecretState',
            secretEvents: Object.freeze(['SECRET_WRITTEN', 'SECRET_DELETED', 'SECRET_ROTATED']),
            /** ({ id, character }), and (old avatar file, new avatar file). */
            characterDeleted: 'CHARACTER_DELETED',
            deletedCharacter: 'character',
            characterRenamed: 'CHARACTER_RENAMED',
        }),
        /** Picture profiles (picture-services.js). Read in 1.19.1's and 1.20.1's source, and tried in a live page of both. */
        pictureServices: Object.freeze({
            /** script.js live export: "SillyTavern 1.20.1 …", without a number until the server has said it. */
            version: 'displayVersion',
            /** Our names for the services → the Chat Completion source (apiConnection.chatSources) whose key they use. */
            sources: Object.freeze({ openrouter: 'openrouter', google: 'makersuite' }),
            /** Our name for what is set up in full SillyTavern (fullPictures). */
            fullSetup: 'sillytavern',
            secretEvents: Object.freeze(['SECRET_WRITTEN', 'SECRET_DELETED', 'SECRET_ROTATED']),
        }),
        /** A picture in the chat (pictures.js, picture-request.js). Tried in a live page of 1.19.1 and 1.20.1. */
        pictures: Object.freeze({
            /**
             * getContext(): ({ quietPrompt, responseLength }) asks the model in the background, with the whole chat, and resolves to
             * its text. The chat, the drawn messages and the typed text stay as they are. Rejects on Stop and on errors.
             */
            askQuietly: 'generateQuietPrompt',
            quietPrompt: 'quietPrompt',
            replyLength: 'responseLength',
            userName: 'name1',
            /** The server's address for replies, which also makes pictures; and the one for OpenRouter's before 1.20.1. */
            chatRoute: '/api/backends/chat-completions/generate',
            oldRoute: '/api/openrouter/image/generate',
            /** ({ avatarId, oldFileName, newFileName }); both names with `.jsonl`. */
            chatRenamed: 'CHAT_RENAMED',
            renamedCharacter: 'avatarId',
            oldChatFile: 'oldFileName',
            newChatFile: 'newFileName',
            /** What oldRoute takes. */
            oldPrompt: 'prompt',
            oldRatio: 'aspect_ratio',
            /** What chatRoute takes; `model` both. extraBody is YAML that OpenRouter gets as it is, the ones after it are Google's. */
            model: 'model',
            source: 'chat_completion_source',
            stream: 'stream',
            messages: 'messages',
            extraParameters: 'additional_parameters',
            extraBody: 'include_body',
            asksForPicture: 'request_images',
            ratio: 'request_image_aspect_ratio',
            resolution: 'request_image_resolution',
            thinking: 'reasoning_effort',
            showsThinking: 'include_reasoning',
            /** POST { image: base64, format, ch_name: folder, filename } → { path }. */
            uploadPath: '/api/images/upload',
            uploadData: 'image',
            uploadFormat: 'format',
            uploadFolder: 'ch_name',
            uploadName: 'filename',
            uploadedPath: 'path',
            /** POST { path }: 200, or 404 when the file is gone already. */
            deletePath: '/api/images/delete',
            deletedPath: 'path',
            /** Where SillyTavern has its pictures, a folder for each character, as deletePath takes it: not encoded. */
            folder: 'user/images/',
            plainPath: /^user\/images\/(?!\.\.?\/)[^/]+\/(?!\.\.?$)[^/]+$/,
            /** GET, without anything done: tells that SillyTavern can be reached. */
            versionPath: '/version',
            /** What the session lease says when it kept a request from being sent. */
            notSent: /reply not started/,
            fileStart: 'tt-picture-',
            ownFile: /^\/?user\/images\/[^?#]*tt-picture-[^/?#]+$/,
            /** One that SillyTavern's own picture extension made and named: "<character>_2026-01-31@16h42m04s355ms.png", or without the character. */
            setupFile: /^\/?user\/images\/(?:[^?#]*[_/])?\d{4}-\d\d-\d\d@\d\dh\d\dm\d\ds\d+ms\.[a-z0-9]+$/i,
            /** (message) draws a message at the end of the chat; the caller has added it to `chat`. */
            drawMessage: 'addOneMessage',
            /** (messageId, message) draws a message again, its pictures too. Tells no extension. */
            redrawMessage: 'updateMessageBlock',
            /** () scrolls down once the pictures in the chat have loaded. */
            scrollToMedia: 'scrollOnMediaLoad',
            /** What SillyTavern's own picture extension gives the message events as their type. */
            announcedAs: 'extension',
            /** message.extra: its files, how they show, and whether the text shows beside them. */
            media: 'media',
            mediaDisplay: 'media_display',
            gallery: 'gallery',
            mediaIndex: 'media_index',
            showsText: 'inline_image',
            /** One file. SillyTavern sends those of its type `image` to the model; one it doesn't know it only draws. */
            mediaUrl: 'url',
            mediaType: 'type',
            ownType: 'tt-picture',
            mediaTitle: 'title',
            mediaSource: 'source',
            generated: 'generated',
            image: '.mes_img',
            /** On that img once it failed to load; a later load takes it away. */
            failedClass: 'error',
        }),
        /** A character's gallery (gallery.js). Tried on 1.19.1 and 1.20.1. */
        gallery: Object.freeze({
            /** POST { folder, type, sortField, sortOrder } → the names of its files; it makes a folder that isn't there. */
            listPath: '/api/images/list',
            folder: 'folder',
            /** Type 1 is images, without videos. */
            newestPictures: Object.freeze({ type: 1, sortField: 'date', sortOrder: 'desc' }),
            /** POST { fileName } → { fileName }, without the signs that no file can have: what the server makes of a folder's name. */
            namePath: '/api/files/sanitize-filename',
            nameToClean: 'fileName',
            /** extensionSettings: SillyTavern's own gallery; `folders` in it has the folder the user set for a character, by avatar file. */
            settings: 'gallery',
            folders: 'folders',
        }),
        /**
         * A character's expression pictures (expressions.js): the extension Character Expressions and `src/endpoints/sprites.js`.
         * Tried on 1.19.1 and 1.20.1.
         */
        expressions: Object.freeze({
            /**
             * GET ?name=<folder> → [{ label, path }]: every image in `characters/<folder>`, `label` being the file name up to its first
             * `-` or `.` in lower case, `path` ending in `?t=<file date>`. [] also for a folder that can't be read.
             */
            listPath: '/api/sprites/get',
            /** POST, a form: deletes the files called `spriteName` (any type), then writes the new one with the type of the sent file's name. */
            uploadPath: '/api/sprites/upload',
            /** POST { name, label, spriteName } → 200, also when there was no such file; 404 without a folder. */
            deletePath: '/api/sprites/delete',
            folder: 'name',
            label: 'label',
            path: 'path',
            /** The file's name without its type. */
            fileName: 'spriteName',
            file: 'avatar',
            /** Option of getRequestHeaders: the browser sets the form's own content type. */
            withoutContentType: 'omitContentType',
            /** What the app sends, by the ending of the file. */
            types: Object.freeze({ webp: 'image/webp', gif: 'image/gif' }),
            /** extensionSettings: [{ name, path }], the folder set for a character; `name` is the avatar file without its ending. */
            overrides: 'expressionOverrides',
            overrideName: 'name',
            overrideFolder: 'path',
            /**
             * POST { text } → { classification: [{ label, score }] }, the best first (`src/endpoints/classify.js`): the emotion, worked
             * out on the server itself. The first call downloads the model and answers only then; 500 when that fails.
             */
            classifyPath: '/api/extra/classify',
            classifyText: 'text',
            classification: 'classification',
            score: 'score',
            /** The extension's name among those turned off, and in extensionSettings its settings; `api` says who works the emotion out. */
            extension: 'expressions',
            disabledExtensions: 'disabledExtensions',
            settings: 'expressions',
            api: 'api',
            /** `EXPRESSION_API.llm`: the AI of the chat. */
            mainApi: 2,
            /** utils.js. */
            trimToEndSentence: 'trimToEndSentence',
            trimToStartSentence: 'trimToStartSentence',
            /** message.extra.type of a line by the narrator. */
            extraType: 'type',
            narrator: 'narrator',
        }),
        /**
         * Pictures through SillyTavern's own code (picture-routes.js). Read in the source of 1.19.1 and 1.20.1, and tried in a
         * live page of both.
         */
        fullPictures: Object.freeze({
            /**
             * The Image Generation extension's command (`/sd`): callback(args, text) → the picture's path; '' or undefined when there is
             * none, which only its toasts explain. Without all three of `args` it posts the picture itself, asks the chat AI or opens a pop-up.
             */
            command: 'sd',
            args: Object.freeze({ quiet: 'true', extend: 'false', edit: 'false' }),
            /** In the same object: whatever has an `abort` event. */
            abortSource: '_abortController',
            /** extensionSettings key, and the settings that `extend` and `edit` change while the command runs. */
            settings: 'sd',
            changedMeanwhile: Object.freeze(['free_extend', 'refine_mode']),
            /** The title of every toast it ends with, in any language, but for the one that says it isn't set up. */
            toastTitle: 'Image Generation',
            /** It can answer with a video too. */
            picturePath: /^\/?user\/images\/.+\.(?:png|jpe?g|webp|gif|avif|bmp)$/i,
            /**
             * getContext(): requests to a connection profile without selecting it. (id, messages, replyLength, options) → `{ content }`;
             * throws an Error with the service's in `cause`, "Response not OK" when that said nothing.
             */
            profileRequests: 'ConnectionManagerRequestService',
            sendRequest: 'sendRequest',
            requestOptions: Object.freeze({ stream: false, extractData: true, includePreset: true, includeInstruct: true }),
            signal: 'signal',
            content: 'content',
            nothingSaid: 'Response not OK',
            /** () → the profiles it can ask; throws while Connection Manager is off. */
            supportedProfiles: 'getSupportedProfiles',
            /** Event keys after which that list may be another. */
            profileEvents: Object.freeze(['CONNECTION_PROFILE_CREATED', 'CONNECTION_PROFILE_UPDATED', 'CONNECTION_PROFILE_DELETED']),
        }),
        /**
         * Chat Completion presets (presets.js): one JSON file each on the server, all of them loaded in the
         * page. Read in 1.19.1's preset-manager.js, openai.js and PromptManager.js, and tried in a live page.
         */
        presets: Object.freeze({
            /** getContext(): (api) → that API's preset manager, null when it has none. */
            getManager: 'getPresetManager',
            /** The presets' `apiId`, and Chat Completion's `mainApi`. */
            api: 'openai',
            manager: Object.freeze({
                selectedName: 'getSelectedPresetName',
                /** (name) → its option's value, undefined when there is none. */
                find: 'findPreset',
                /** (value) selects it; resolves once it is applied, and later when a listener takes long. */
                select: 'selectPreset',
                /** () → `presets` (array) and `preset_names` (name → index in it), both the page's own live ones. */
                list: 'getPresetList',
                listPresets: 'presets',
                listNames: 'preset_names',
            }),
            /** The `<select>` the names are in; an option's value is its index in `presets`. */
            dropdown: '#settings_preset_openai',
            /** chatCompletionSettings: the name of the preset in use. */
            inUse: 'preset_settings_openai',
            /** chatCompletionSettings: while false, applying a preset skips what `isConnection` marks. */
            bindConnection: 'bind_preset_to_connection',
            modulePath: '/scripts/openai.js',
            /** openai.js export: a preset's key → `[selector, setting, isCheckbox, isConnection]`. */
            keys: 'settingsToUpdate',
            keySelector: 0,
            keyIsConnection: 3,
            /** openai.js export: () → a preset of the settings as they are now, with every key. */
            currentAsPreset: 'getChatCompletionPreset',
            /** Older names of connection keys, which SillyTavern still reads from a preset (migrateChatCompletionSettings). */
            oldConnectionKeys: Object.freeze([
                'openrouter_sort_models', 'openrouter_group_models', 'chutes_sort_models', 'electronhub_sort_models', 'electronhub_group_models',
            ]),
            /** Other names SillyTavern still reads from an old preset, and what each of them replaces (also PromptManager.js). */
            oldKeys: Object.freeze({
                names_in_completion: 'names_behavior', image_inlining: 'media_inlining', video_inlining: 'media_inlining',
                audio_inlining: 'media_inlining', claude_use_sysprompt: 'use_sysprompt', use_makersuite_sysprompt: 'use_sysprompt',
                main_prompt: 'prompts', nsfw_prompt: 'prompts', jailbreak_prompt: 'prompts',
            }),
            /** A preset's keys that aren't one plain value. */
            extensions: 'extensions',
            scripts: 'regex_scripts',
            scriptIsOff: 'disabled',
            prompts: 'prompts',
            promptOrder: 'prompt_order',
            /** `prompt_order` has a list per character; Chat Completion only uses the one with this id. */
            orderCharacter: 'character_id',
            orderCharacterId: 100001,
            order: 'order',
            promptId: 'identifier',
            promptIsOn: 'enabled',
            promptText: 'content',
            promptMarker: 'marker',
            /** What the user can change in a prompt, with what SillyTavern takes for a missing one. */
            promptFields: Object.freeze({
                content: '', role: 'system', name: '', injection_position: 0, injection_depth: 4, injection_order: 100,
                injection_trigger: Object.freeze([]), forbid_overrides: false,
            }),
            /** PromptManager.js export, `{ prompts }`: what SillyTavern adds when a preset lacks one of them. */
            promptsPath: '/scripts/PromptManager.js',
            defaultPrompts: 'chatCompletionDefaultPrompts',
            /** Keys into context.event_types. The first gets `{ preset, presetName }`, a copy it is about to apply. */
            applying: 'OAI_PRESET_CHANGED_BEFORE',
            applied: 'OAI_PRESET_CHANGED_AFTER',
            /** `{ apiId, oldName, newName }`: on the first, the regex extension moves the rules' permission. */
            renaming: 'PRESET_RENAMED_BEFORE',
            renamed: 'PRESET_RENAMED',
            /** Event keys after which the list or the one in use may have changed (OAI_PRESET_SAVED isn't in 1.19.1). */
            events: Object.freeze([
                'OAI_PRESET_CHANGED_AFTER', 'PRESET_CHANGED', 'PRESET_DELETED', 'PRESET_RENAMED', 'OAI_PRESET_SAVED',
                'MAIN_API_CHANGED', 'CONNECTION_PROFILE_LOADED', 'SETTINGS_UPDATED',
            ]),
            /** accountStorage key, before the name: set once SillyTavern has asked about a preset's scripts. */
            askedKey: 'AlertRegex_openai_',
            /** The regex extension's functions, (api, name) each. */
            rulesPath: '/scripts/extensions/regex/engine.js',
            rulesAllowed: 'isPresetScriptsAllowed',
            allowRules: 'allowPresetScripts',
            disallowRules: 'disallowPresetScripts',
            /** extensionSettings: api → the names of the presets whose scripts may run. */
            allowedList: 'preset_allowed_regex',
            /**
             * script.js export: ({ startIndex, fade }) draws the messages from that one on anew, without asking the
             * server. clearChat() with printMessages() would also empty the page's prompts, such as Mind read's note.
             */
            redraw: 'redisplayChat',
            /**
             * POST with getRequestHeaders(). Save `{ apiId, name, preset }`: replaces a file of that name
             * without asking, answers `{ name }`. Delete `{ apiId, name }`: 404 when there is none.
             */
            savePath: '/api/presets/save',
            deletePath: '/api/presets/delete',
            /** `{ fileName }` → `{ fileName }`, without what a file name can't have. */
            cleanNamePath: '/api/files/sanitize-filename',
            /** /api/settings/get: the names, and the files' texts in the same order. */
            serverNames: 'openai_setting_names',
            serverTexts: 'openai_settings',
            /** A connection profile for Chat Completion has this `mode`, and its preset's name in `preset`. */
            profileMode: 'mode',
            profileModeChat: 'cc',
            profilePreset: 'preset',
        }),
        /**
         * The Scene sheet (scene.js). `chat_metadata.script_injects` holds a chat's saved prompt
         * injections by id, as `/inject` writes them; slash-commands.js puts them in the page's prompts under
         * `script_inject_<id>` at every chat change. Only its own two entries are touched. Tried on 1.19.1.
         */
        scene: Object.freeze({
            injections: 'script_injects',
            /** The two entries: the note while Mind read is on, and the one after it was turned off. */
            on: 'tt-mind-read',
            off: 'tt-mind-read-off',
            promptPrefix: 'script_inject_',
            /** A saved injection's fields. The app adds its own `start` to the one that is on. */
            entry: Object.freeze({
                text: 'value',
                position: 'position',
                depth: 'depth',
                scan: 'scan',
                role: 'role',
                filter: 'filter',
            }),
            /** context: (key, text, position, depth, scan, role) sets one of the page's prompts. */
            setPrompt: 'setExtensionPrompt',
            /** context: the page's prompts by key. clearChat() replaces the object: read a fresh context. */
            prompts: 'extensionPrompts',
            /** extension_prompt_types.IN_CHAT and extension_prompt_roles.SYSTEM. */
            inChat: 1,
            system: 0,
            slashCommandsPath: '/scripts/slash-commands.js',
            /** () puts the chat's saved injections in the page's prompts. */
            applySaved: 'processChatSlashCommands',
            /** The page's prompt for Stir things up and Their side. SillyTavern saves none of its prompts by itself. */
            once: 'tt_scene',
            /**
             * context: (type, options) writes a reply. With type `normal` and `automatic_trigger` it adds no user
             * message. It reads and empties the message box all the same, and runs a `/command` in it. Resolves
             * after the reply is saved, or after Stop; rejects when the request fails. Tried on 1.19.1.
             */
            generate: 'generate',
            withoutMessage: 'automatic_trigger',
            /** context: the Chat Completion settings, and in them the text sent as the user's when the box is empty. */
            chatSettings: 'chatCompletionSettings',
            sendIfEmpty: 'send_if_empty',
            /** message.extra: the app's own part, `{ side: true }` on a retelling. */
            ownExtra: 'travelingtavern',
            /** context.swipe: () shows or hides the swipe arrows for what the messages are now. */
            refreshSwipes: 'refresh',
            /** Request types, the first argument of GENERATION_STARTED; a plain send is `normal`. */
            types: Object.freeze({
                normal: 'normal',
                regenerate: 'regenerate',
                swipe: 'swipe',
                continue: 'continue',
                impersonate: 'impersonate',
                /** A background request, for example another extension's. */
                quiet: 'quiet',
            }),
            /**
             * ({ chat, dryRun }) once a Chat Completion request's messages are all in order, SillyTavern's own
             * Impersonation prompt last; what is added to `chat` is sent. Before [requestBuilt]. Read in the 1.19.1
             * and 1.20.1 source.
             */
            messagesReady: 'CHAT_COMPLETION_PROMPT_READY',
            /** context: (text) fills in the macros. */
            fillIn: 'substituteParams',
            /** (data, dryRun) once a request's prompt is complete, before it is sent. */
            requestBuilt: 'GENERATE_AFTER_DATA',
            stopped: 'GENERATION_STOPPED',
            /** extensionSettings: the regex extension's scripts for every chat. */
            regexScripts: 'regex',
            /** The field that tells regex scripts apart. */
            scriptId: 'id',
            /**
             * A regex script as that extension saves it: `placement` 2 is the character's messages, and
             * `markdownOnly` means the text on the screen only, never the chat file or the prompt.
             */
            displayScript: Object.freeze({
                id: 'tt-mind-read-lines',
                scriptName: 'Mind read lines (TravelingTavern)',
                findRegex: '/^([ \\t]*>[ \\t]*💭[^\\n]*)\\n(?!\\s*\\n|[ \\t]*>)/gmu',
                replaceString: '$1\n\n',
                trimStrings: Object.freeze([]),
                placement: Object.freeze([2]),
                disabled: false,
                markdownOnly: true,
                promptOnly: false,
                runOnEdit: false,
                substituteRegex: 0,
                minDepth: null,
                maxDepth: null,
            }),
        }),
        /**
         * Real time (real-time.js): a note in each reply's request while it is on for the character. Tried on
         * 1.19.1: it stands right above the newest message, or above the message Continue adds to.
         */
        realTime: Object.freeze({
            /** Path into the card to the app's own setting, `{ v, on, zone, city }`. */
            setting: Object.freeze(['data', 'extensions', 'travelingtavern', 'realTime']),
            /** The note among the page's prompts. SillyTavern drops them all when a chat closes. */
            key: 'tt_real_time',
            /** context: (key, text, position, depth, scan, role) sets one of the page's prompts. */
            setPrompt: 'setExtensionPrompt',
            /** context: the page's prompts by key. clearChat() replaces the object: read a fresh context. */
            prompts: 'extensionPrompts',
            /** extension_prompt_types.IN_CHAT and extension_prompt_roles.SYSTEM; one message from the end. */
            inChat: 1,
            system: 0,
            depth: 1,
            /** context: (send_date) gives a moment for every form of it; an invalid one (NaN) when unreadable. */
            readTime: 'timestampToMoment',
            /** (type, options, dryRun), waited for before the prompt is built and before a sent message is in the chat. */
            requestStarted: 'GENERATION_AFTER_COMMANDS',
            /** (data, dryRun) once a request's prompt is complete, before it is sent. */
            requestBuilt: 'GENERATE_AFTER_DATA',
            stopped: 'GENERATION_STOPPED',
            /** Request types: a background one, for example another extension's, and one that writes as the user. */
            types: Object.freeze({ quiet: 'quiet', impersonate: 'impersonate' }),
        }),
        /**
         * What the bridge needs to build a greeting the way script.js `getFirstMessage()` does
         * (not exported) and redraw it the way the desktop character editor does after a save
         * (`createOrEditCharacter`). Verified in the 1.19.1 source.
         */
        greeting: Object.freeze({
            /** Type argument of MESSAGE_RECEIVED / CHARACTER_MESSAGE_RENDERED for a greeting. */
            eventType: 'first_message',
            regexModulePath: '/scripts/extensions/regex/engine.js',
            /** (text, placement) runs the regex scripts for [placement] over [text]. */
            getRegexedString: 'getRegexedString',
            regexPlacement: 'regex_placement',
            aiOutput: 'AI_OUTPUT',
            timeModulePath: '/scripts/RossAscends-mods.js',
            /** () → the current time as SillyTavern stores it in `send_date`. */
            getMessageTimeStamp: 'getMessageTimeStamp',
        }),
        /**
         * Importing a character card, as script.js's importCharacter sends it (not exported). The route
         * takes a form and answers `{ file_name }` (the avatar without `.png`), 400, or 200 with
         * `{ error: true }` for a file it can't use. It also takes `preserved_name`, which replaces an
         * existing character: never send it. Tried on 1.19.1.
         */
        characterImport: Object.freeze({
            path: '/api/characters/import',
            file: 'avatar',
            type: 'file_type',
            /** The persona's name, for chats inside the file (BYAF only). */
            userName: 'user_name',
            userNameFrom: 'name1',
            /** The name the file is sent under, before its extension: never the user's own file name. */
            fileName: 'card.',
            /** Option of getRequestHeaders: the browser sets the form's own content type. */
            withoutContentType: 'omitContentType',
            answerName: 'file_name',
            answerError: 'error',
            avatarEnd: '.png',
            /** POST, body `{}`: every character on the server. */
            listPath: '/api/characters/all',
            accountStorage: 'accountStorage',
            /**
             * accountStorage keys, before the avatar: set once SillyTavern has asked about a card's own
             * lorebook (world-info.js checkEmbeddedWorld) and its scripts (the regex extension). Without
             * them it asks when the character or its chat first opens.
             */
            askedKeys: Object.freeze(['AlertWI_', 'AlertRegex_']),
            scriptsAskedKey: 'AlertRegex_',
            /** extensionSettings: avatars whose own scripts may run. */
            allowedScripts: 'character_allowed_regex',
        }),
        /** Swipe direction value for context.swipe.to. */
        swipeRight: 'right',
        /**
         * context.swipe.state() → SillyTavern's swipe state. Unless it's [swipeStateNone] (a swipe or
         * a swipe-edit runs), sendTextareaMessage() returns without a word, before any await
         * (script.js, verified in 1.19.1); so do swipes.
         */
        swipeState: 'state',
        swipeStateNone: 'none',

        /** script.js export for Start new chat / Restart chat (not on getContext()). */
        scriptModulePath: '/script.js',
        /** Starts a new chat; with `deleteCurrentChat` it deletes the old one afterwards. A delete the server refuses is dropped without a word (success = CHAT_DELETED). Verified in 1.19.1's, 1.20.1's and 1.20.2's script.js. */
        doNewChat: 'doNewChat',
        /**
         * welcome-screen.js export: ({ force: true }) draws the start page with the latest chats again, and does nothing
         * while a chat is open. Verified in 1.19.1, 1.20.1 and 1.20.2.
         */
        welcomeModulePath: '/scripts/welcome-screen.js',
        openWelcomeScreen: 'openWelcomeScreen',
        /**
         * script.js live exports: selectCharacterById() returns without switching (a toast at most)
         * while either is true: a chat save is running, or a send / reply is still in progress.
         * Verified in 1.19.1's script.js (selectCharacterById).
         */
        isChatSaving: 'isChatSaving',
        isSendPress: 'is_send_press',
        /**
         * script.js live export, new in 1.20 (undefined before): a chat couldn't be loaded. SillyTavern then saves
         * nothing until the page is loaded again, which the OK on its pop-up does.
         */
        chatLoadFailed: 'chatLoadFailed',
        /**
         * script.js export and its flag: true from the start of any re-read of the open chat
         * (reloadCurrentChat(), SillyTavern's and its extensions' own included) until CHAT_CHANGED's
         * listeners are done. The re-read empties the chat, a moment after its start, and leaves
         * `chat_metadata` as it was until the server answers. Verified in 1.19.1's script.js and util/SimpleMutex.js.
         */
        reloadChatMutex: 'reloadChatMutex',
        /** script.js export: (count) draws that many older messages above the ones that are drawn. Same in 1.19.1 and 1.20.1. */
        showMoreMessages: 'showMoreMessages',
        /**
         * What SillyTavern puts in `chat_metadata` when it opens a chat, without saving it: the author's note's
         * defaults (authors-note.js), and the World Info timers (world-info.js). Verified live on 1.20.1.
         */
        unsavedMetadata: Object.freeze(['note_prompt', 'note_interval', 'note_position', 'note_depth', 'note_role', 'timedWorldInfo']),
        /**
         * Body of `api.exportChat`, the answer's text, and the key of the chat's data in the file's first line. With format
         * `jsonl` the text is the file as it is; it changes nothing on the server. Verified in 1.19.1's and 1.20.1's chats.js.
         */
        exportChat: Object.freeze({
            avatar: 'avatar_url', file: 'file', isGroup: 'is_group', format: 'format', exportName: 'exportfilename',
            text: 'result', metadata: 'chat_metadata',
        }),
        mutexBusy: 'isBusy',
        /**
         * script.js live export: the streamed reply's processor. A streamed reply (or its partial
         * text after Stop) clears is_send_press and hides the stop button first, then awaits
         * MESSAGE_RECEIVED and CHARACTER_MESSAGE_RENDERED, then saves; this is set to null only after
         * that save. Verified in 1.19.1's script.js (Generate, StreamingProcessor.onFinishStreaming).
         */
        streamingProcessor: 'streamingProcessor',
        /** The processor's flag for a stream that failed: nothing is saved and the processor stays set. */
        streamingFailed: 'isStopped',
        /**
         * (characterId = index in characters, as a string; fileName without `.jsonl`). Deletes
         * the file and repoints the character's current chat, but leaves the open page alone;
         * returns nothing either way (success = CHAT_DELETED). Verified in 1.19.0's script.js.
         */
        deleteCharacterChatByName: 'deleteCharacterChatByName',
        /**
         * () → true once the page has no chat open: waits for a running save, clears the chat
         * and its metadata, unselects the character and emits CHAT_CHANGED with no chat. Returns
         * false (and toasts) while a reply generates. Writes nothing. Verified in 1.19.1's script.js.
         */
        closeCurrentChat: 'closeCurrentChat',
        /**
         * (index in characters, { switchMenu: false }) fills the character editor's fields from the
         * page's copy of that card without changing menus. SillyTavern runs it after changing the
         * open character's card on the server, so its hidden form can't write old values back on
         * its next save. Verified in 1.19.1's script.js (and its use in world-info.js's rename).
         */
        selectSelectedCharacter: 'select_selected_character',
        /**
         * (name) sets the page's `name2`, the open character's name in prompts and new messages, and
         * nothing else: no save, no reload. Verified on 1.19.1 (source and a live page).
         */
        setCharacterName: 'setCharacterName',
        /**
         * (avatar, { deleteChats }) → true once the server deleted the card (and with deleteChats its
         * whole chat folder): closes the page's chat, emits CHAT_DELETED per chat and
         * CHARACTER_DELETED, then re-reads the character list. In the "temporary chat" state it
         * shows a confirm popup first, so close the chat before calling it. Verified in 1.19.1.
         */
        deleteCharacter: 'deleteCharacter',
        /** deleteCharacter's options object. */
        deleteCharacterOptions: Object.freeze({ deleteChats: 'deleteChats' }),

        /** POST { avatar_url, simple: true } → [{ file_name, file_id }] for one character. */
        characterChatsApi: '/api/characters/chats',
        /** Field names of characterChatsApi's request and of each row it answers. */
        characterChats: Object.freeze({
            /** Request: the character's avatar file name. */
            avatar: 'avatar_url',
            /** Request: true for the short list (names only, no message counts or previews). */
            simple: 'simple',
            /** Row: the chat file name without `.jsonl`. */
            chatFile: 'file_id',
        }),

        /** jQuery global: SillyTavern's handlers are jQuery ones, reached with trigger('click'). */
        jQuery: 'jQuery',

        /** The story chat. Verified against 1.19.0. */
        chatScreen: Object.freeze({
            message: '.mes',
            messageIdAttr: 'mesid',
            isUserAttr: 'is_user',
            isSystemAttr: 'is_system',
            /** The message's card: its text and what belongs to it. */
            messageCard: '.mes_block',
            /** The sender's name on a message element (what clean mode shows under the card). */
            nameAttr: 'ch_name',
            /** Present on a message while SillyTavern's inline editor is open in it. */
            editTextarea: '#curEditTextarea',
            /** Shown (inline display: flex) exactly while SillyTavern is generating. */
            stopButton: '#mes_stop',
            /**
             * Body attributes that hide Send (style.css `body:is([data-generating], [data-swiping]) #send_but`,
             * verified in 1.19.1). `data-generating` comes and goes with Stop. `data-swiping` is set while a
             * swipe waits for its generation, including the reply's chat save after Stop
             * (onFinishStreaming → saveChatConditional, a fetch with no timeout), and removed with
             * swipe state `none`. Either set while Stop is hidden: SillyTavern refuses Send, Regenerate
             * and Continue silently, and only a reload ends it if the save never answers.
             */
            generatingAttr: 'data-generating',
            swipingAttr: 'data-swiping',
            /** Buttons inside a message, clicked to run SillyTavern's own handlers. */
            buttons: Object.freeze({
                edit: '.mes_edit',
                /** The check mark of the open editor: the text is in the page at once, then SillyTavern draws and saves it. */
                editDone: '.mes_edit_done',
                /** The cross of the open editor: what was typed in it is dropped. */
                editCancel: '.mes_edit_cancel',
                branch: '.mes_create_branch',
                hide: '.mes_hide',
                unhide: '.mes_unhide',
            }),
            /** Options-menu items, clicked to run SillyTavern's own handlers. */
            options: Object.freeze({
                regenerate: '#option_regenerate',
                continue: '#option_continue',
                impersonate: '#option_impersonate',
            }),
            /** Taps on these keep their own behavior and don't open the message actions. */
            tapIgnore: 'a, img, video, audio, button, input, textarea, select, summary, details, ' +
                '.swipe_left, .swipe_right, .swipes-counter, .mes_buttons, .mes_edit_buttons, ' +
                '.mes_reasoning_header, .mes_img_controls',
        }),
        thumbnailType: 'avatar',

        /** Full-size avatar: this path + the URL-encoded avatar file name. */
        fullAvatarPath: '/characters/',

        /**
         * POST endpoint behind SillyTavern's welcome-screen "Recent Chats": one row per chat
         * file, newest file first. Body `{ max }`: the server keeps the `max` newest files by
         * modified time, then reads only those. Needs getRequestHeaders() (CSRF token).
         */
        api: Object.freeze({
            recentChats: '/api/chats/recent',
            /** A chat's file as text (`exportChat`). */
            exportChat: '/api/chats/export',
            /**
             * Chats the Chats tab shows at most (GetRecentChatsUseCase keeps the same number).
             * The bridge asks for this plus one per character, since the app drops untouched
             * chats (usually at most one per character) only after the server's cut.
             */
            recentChatsMax: 100,
            /** Takes `{ name }`, answers the lorebook's file; an empty one when there is no such lorebook. */
            lorebook: '/api/worldinfo/get',
            /**
             * POST, body `{}`: the saved settings. `settings` is settings.json as a string;
             * its `power_user` holds the personas. Needs getRequestHeaders().
             */
            settings: '/api/settings/get',
            settingsJson: 'settings',
            /** The lorebook names saved on the server (the World Info folder's file names). */
            settingsWorldNames: 'world_names',
            settingsPowerUser: 'power_user',
            /** SillyTavern saves settings 1 s after a change (saveSettingsDebounced, debounce_timeout.relaxed). */
            settingsSaveDelayMs: 1000,
            /**
             * Paths of SillyTavern's chat saves (lower case, no trailing slash): a character's chat
             * (`script.js` `saveChat`) and a group chat (`group-chats.js`). Verified in 1.19.1.
             */
            chatSaves: Object.freeze(['/api/chats/save', '/api/chats/group/save']),
            /** SillyTavern's check of its server before a reply (script.js `pingServer`): any answer but a 2xx, or none, and it gives up. Same in 1.19.1 and 1.20.1. */
            ping: '/api/ping',
            /** Path of SillyTavern's settings save (script.js `saveSettings`). Verified in 1.19.1. */
            settingsSave: '/api/settings/save',
            /** Path of SillyTavern's lorebook save (world-info.js `_save`), which doesn't look at the answer. Same in 1.19.1 and 1.20.2. */
            lorebookSave: '/api/worldinfo/edit',
            /**
             * Extension install and update (`src/endpoints/extensions.js`, verified in 1.19.1).
             * POST with getRequestHeaders(). Install body `{ url }` (no `branch`: the default
             * branch; no `global`: needs admin), `409` when the folder exists. Update body
             * `{ extensionName }`, answer field `isUpToDate` (the state before its pull), `404`
             * when not in the user's folder. Delete body `{ extensionName }` (no `global`: needs
             * admin, else `403`), `404` when not in the user's folder, `200` with a text body.
             */
            extensionInstall: '/api/extensions/install',
            extensionUpdate: '/api/extensions/update',
            extensionDelete: '/api/extensions/delete',
            extensionUpToDate: 'isUpToDate',
            /**
             * POST with getRequestHeaders(), body `{ avatar, data: { … } }`: deep-merges the body
             * into the card file and saves it; `200` on success, `400` when the result fails card
             * validation. A key set to the context's unset constant is deleted instead (only this
             * call drops `data.character_book`; /char-update keeps it). Verified in 1.19.1's
             * src/endpoints/characters.js (merge-attributes, mergeCharacterUpdate, processUnsetSentinels).
             */
            characterMerge: '/api/characters/merge-attributes',
            /**
             * User images (`src/endpoints/images.js`, verified in 1.19.1). POST with getRequestHeaders().
             * Upload body `{ image (base64, no data: prefix), format, filename, ch_name }`: saved as
             * `user/images/<ch_name>/<filename without extension>.<format>` (both names sanitized),
             * answering `{ path }` with a leading `/`. Delete body `{ path }`: refuses anything outside
             * `user/images` (`400`), `404` when missing. Images are served at `/user/images/*`.
             */
            imageUpload: '/api/images/upload',
            imageDelete: '/api/images/delete',
            imageUploadPath: 'path',
            imageFormat: 'jpg',
        }),
        /** Fields of one /api/chats/recent row. */
        recentChat: Object.freeze({
            characterId: 'avatar',
            /** The chat file name without `.jsonl` (`file_name` has it). */
            chatFile: 'file_id',
            lastMessage: 'mes',
            lastMessageAt: 'last_mes',
            /** Messages in the file, header line excluded: 1 for a greeting-only chat, 0 for an empty one. */
            messageCount: 'chat_items',
            /** Request option: each row then has the chat's `chat_metadata` too. */
            withMetadata: 'metadata',
            metadata: 'chat_metadata',
        }),

        /**
         * World Info (lorebooks). Most of it isn't on getContext(), so the bridge imports
         * SillyTavern's own module — the same instance its UI uses. Verified against 1.19.0.
         */
        worldInfo: Object.freeze({
            modulePath: '/scripts/world-info.js',
            /** utils.js export that turns a name into the file name SillyTavern saves it under. */
            utilsPath: '/scripts/utils.js',
            sanitizeName: 'getSanitizedFilename',
            /** utils.js export SillyTavern's "already exists" check compares names with (ignoring case and accents). */
            sameName: 'equalsIgnoreCaseAndAccents',
            /** Module exports. `names` and `globalSelected` are reassigned: read them each time. */
            module: Object.freeze({
                names: 'world_names',
                globalSelected: 'selected_world_info',
                settings: 'world_info',
                cache: 'worldInfoCache',
                load: 'loadWorldInfo',
                save: 'saveWorldInfo',
                create: 'createNewWorldInfo',
                remove: 'deleteWorldInfo',
                createEntry: 'createWorldInfoEntry',
                removeEntry: 'deleteWorldInfoEntry',
                updateList: 'updateWorldInfoList',
                /**
                 * (avatar without extension, names) replaces a character's Additional Lorebooks
                 * (world_info.charLore; trims, drops empty and repeated names, removes the row when
                 * empty) and saves settings debounced. Answers nothing. Verified in 1.19.1.
                 */
                setAuxBooks: 'charSetAuxWorlds',
                /**
                 * (File) adds a lorebook named like the file, through /api/worldinfo/import. Converts NovelAI, Agnai
                 * and RisuAI files. Asks in a pop-up before it replaces one that is in `names`; answers nothing and
                 * keeps its errors to itself; opens the new one in the editor. Tried on 1.20.1; the same in 1.19.1's source.
                 */
                importFile: 'importWorldInfo',
            }),
            /** How long SillyTavern waits before it saves a change in its lorebook editor: one timer for all lorebooks (world-info.js `saveWorldDebounced`). */
            editorSaveDelayMs: 1000,
            fileEnd: '.json',
            /** world_info.charLore: [{ name: avatar without extension, extraBooks: [names] }]. */
            charLore: 'charLore',
            charLoreName: 'name',
            charLoreBooks: 'extraBooks',
            /** A character's primary lorebook: character.data.extensions.world. */
            characterPrimary: Object.freeze(['data', 'extensions', 'world']),
            /**
             * The card's embedded copy of its Primary (data.character_book), made by a full card save.
             * With no Primary set, the desktop offers once to import it over the lorebook of the same
             * name (world-info.js checkEmbeddedWorld), so it must go when the Primary does.
             */
            characterBook: Object.freeze(['data', 'character_book']),
            /**
             * (character_book) → the same as a lorebook, on getContext(). Keyed by each entry's `id`, so
             * entries that share one are lost; it also writes missing ids into what it was given. Tried on 1.19.1.
             */
            convertCharacterBook: 'convertCharacterBook',
            bookName: 'name',
            bookEntryId: 'id',
            /** A lorebook file in the card format of V3 cards: `{ spec: 'lorebook_v3', data: character_book }`. */
            bookSpec: 'spec',
            bookSpecV3: 'lorebook_v3',
            bookSpecData: 'data',
            /**
             * The chat's own lorebook: chat_metadata.world_info (world-info.js METADATA_KEY), one name
             * or no key. SillyTavern treats a name that isn't in `names` as none. Its chat lorebook
             * popup (assignLorebookToChat) sets or deletes the key, toggles [chatLorebookSetClass] on
             * [chatLorebookButton] and calls saveMetadata(). Verified in 1.19.1.
             */
            chatMetadataKey: 'world_info',
            chatLorebookButton: '.chat_lorebook_button',
            chatLorebookSetClass: 'world_set',
            /** Global on/off: SillyTavern's own multi-select (option value = index into names). */
            globalSelect: '#world_info',
            entries: 'entries',
            /**
             * A lorebook file's top-level slot for add-ons (`/api/worldinfo/list` returns it per file;
             * nothing in SillyTavern's UI reads it). SillyTavern's load, save, rename, export and import
             * keep the whole object, so a key in it survives desktop edits. Verified in 1.19.1's source.
             */
            extensions: 'extensions',
            /** The app's own key in `extensions` (the only one it reads or writes) and its picture field. */
            appExtension: 'travelingtavern',
            picture: 'picture',
            /** The `user/images` subfolder the app uploads lorebook photos into (not a character's name, so no Gallery shows them). */
            photoFolder: 'tt-lorebooks',
            entry: Object.freeze({
                uid: 'uid',
                title: 'comment',
                keys: 'key',
                content: 'content',
                disabled: 'disable',
                displayIndex: 'displayIndex',
            }),
            /** Event keys after which the lorebook list may have changed. */
            events: Object.freeze(['WORLDINFO_UPDATED', 'WORLDINFO_SETTINGS_UPDATED']),
        }),

        /**
         * SillyTavern's pop-ups (scripts/popup.js, 1.19.1). `popup`'s `util.popups` lists the open
         * ones, each with its `<dialog>` in `dialog`. A pop-up being closed has the `closing`
         * attribute until its animation ends. `fixToasts` moves the toast container into the newest
         * open pop-up that isn't closing, or back to the page when there is none.
         */
        popups: Object.freeze({
            modulePath: '/scripts/popup.js',
            popup: 'Popup',
            util: 'util',
            list: 'popups',
            dialog: 'dlg',
            fixToasts: 'fixToastrForDialogs',
            closing: 'closing',
            open: 'dialog[open]',
            /** SillyTavern's own loading overlay is a pop-up too (action-loader.js): nothing to answer in it. */
            loader: '#loader',
            /** The module's kinds of pop-up (`POPUP_TYPE.TEXT`: something to read, `INPUT`: asks for a text) and a pop-up's own. */
            types: 'POPUP_TYPE',
            textType: 'TEXT',
            inputType: 'INPUT',
            type: 'type',
            /** The buttons in a pop-up's dialog: those it doesn't have are there with `display: none`. */
            buttons: '.popup-controls .menu_button',
            okButton: '.popup-button-ok',
            cancelButton: '.popup-button-cancel',
            /** () does what a tap on OK does. */
            pressOk: 'completeAffirmative',
        }),
        /** SillyTavern's toasts (toastr): an error toast, its title and its text element, anywhere in the page. */
        toasts: Object.freeze({ error: '.toast-error', warning: '.toast-warning', info: '.toast-info', title: '.toast-title', message: '.toast-message' }),
        /**
         * One raw request to the connected model, for Draft with AI. Verified in 1.19.1's script.js,
         * live for Chat Completion (custom source).
         */
        draft: Object.freeze({
            /**
             * getContext(): ({ systemPrompt, prompt, responseLength }) resolves to the service's answer as
             * SillyTavern's server passes it on, or throws. Doesn't touch the chat; puts the user's own
             * reply length back itself. Ends when `stoppedEvent` is emitted. Macros in both texts are filled
             * in with the open chat's names, `<USER>` and `<BOT>` too.
             */
            generate: 'generateRawData',
            /** Its arguments. */
            systemPrompt: 'systemPrompt',
            prompt: 'prompt',
            replyLength: 'responseLength',
            /** getContext(): (data) → the text in that answer. */
            extractText: 'extractMessageFromData',
            /** event_types key: SillyTavern's Stop, which every running generation listens to. */
            stoppedEvent: 'GENERATION_STOPPED',
            /** The user's own reply length: in chatCompletionSettings, or script.js's live export for the other APIs. */
            chatLength: 'openai_max_tokens',
            otherLength: 'amount_gen',
            /** getContext(): the tokens request and reply share, outside Chat Completion. */
            contextSize: 'maxContext',
            reasoningModulePath: '/scripts/reasoning.js',
            /** reasoning.js: (data, { ignoreShowThoughts }) → the thinking in the answer, '' for none. */
            extractThinking: 'extractReasoningFromData',
            evenHidden: 'ignoreShowThoughts',
            /** How an answer says that it ended: in its first choice (OpenAI style), Ollama's, llama.cpp's two. */
            choices: 'choices',
            finishReason: 'finish_reason',
            doneReason: 'done_reason',
            stopType: 'stop_type',
            stoppedAtLimit: 'stopped_limit',
            /** `finish_reason`, Ollama's `done_reason` and llama.cpp's `stop_type` for "cut off at the limit". */
            cutOffReasons: Object.freeze(['length', 'limit']),
            /** The exception when SillyTavern's server answered with an error status, which is all it says. */
            statusMessage: /^Got response status (\d+)$/,
            /** The text of the exception SillyTavern throws when the account's quota is used up (openai.js checkQuotaError). */
            quotaMessage: '[object Object]',
            /** Where a service's error object keeps its words, the likeliest first. */
            errorFields: Object.freeze(['error', 'message', 'response', 'detail']),
        }),
        /**
         * The Memory Books extension (SillyTavern-MemoryBooks, checked with 9.4.0 and 9.6.1 on
         * SillyTavern 1.19.1). Installed and on: extensions.js `findExtension(folder)` (it adds the
         * `third-party/` prefix) gives `{ enabled: true }`; a disabled extension stays in the list
         * with `enabled: false`. In Automatic mode it saves memories into the chat's lorebook; in
         * Manual mode (`extensionSettings[settingsKey].moduleSettings.manualModeEnabled`) into a
         * book picked in its own settings. `getExtensionManifest(folder)` gives its manifest, with
         * its `version`.
         *
         * `preview`: its memory preview, a SillyTavern Popup (`<dialog>`, appended to the body)
         * that it marks with the class `stmb-popup`. Memory Books reads the three fields' `.value`
         * once the pop-up closes, trims them, refuses an empty title or content, and splits the
         * keywords on commas. A side prompt (tracker) preview is the same pop-up with the title
         * `readonly disabled`, and keeps only the content. Buttons by their result, never by label
         * (labels are translated), inside the Popup's `.popup-controls` row: Edit & Save `1`, Cancel
         * `0`. Its Retry Generation (`1004`) is never pressed: Memory Books runs memories as jobs, and
         * there it fails the job instead of making a new version. Outside that row the Popup has two
         * more result controls: its hidden `.popup-input` (`1`, answers on submit only) and the close
         * ✕ (`0`).
         *
         * `sceneLines`: "Messages: 120-160 (41 total)" (a 0 reads "?") and "Profile: Name", with
         * translated labels. `previewVersions`: the manifest versions (a version, or a major.minor
         * for its patches) whose preview is the one described here; the app leaves any other
         * version's pop-up alone. The preview is unchanged in the source from 9.4.0 through 9.7.0.
         *
         * `summaries`: its consolidation preview, the same kind of pop-up with one `card` per summary
         * (Arc, Chapter …) in `list`. A card's `heading` is "Arc 2" (tier as in `jobs.summaryTitles`, place in the
         * round), `indexData` its `data-summary-index`. The two `choice` radios are drawn only when
         * Memory Books can tell which memories belong to which summary; otherwise the `unclear` warning
         * stands above the list and every card lists all the sources. A `count` block just before the
         * list ends in the number of summaries earlier rounds saved, one just after it in the number of
         * memories no summary took; each is drawn only above 0. Buttons: Finish Review and Save (or
         * Save Entire Batch) `1`, Regenerate Batch `1004`, Cancel `0`. Memory Books cancels the whole
         * review when any card's title or content is empty. Unchanged in the source from 9.4.0
         * through 9.7.0, which adds eleven kinds of summary above Epic; the app makes none of those.
         * Checked with Memory Books 9.4.0 and 9.6.1 on SillyTavern 1.19.1, and 9.7.0 on 1.20.2.
         */
        memoryBooks: Object.freeze({
            extensionsModulePath: '/scripts/extensions.js',
            findExtension: 'findExtension',
            getManifest: 'getExtensionManifest',
            previewVersions: Object.freeze(['9.4', '9.5', '9.6', '9.7']),
            folder: 'SillyTavern-MemoryBooks',
            settingsKey: 'STMemoryBooks',
            moduleSettings: 'moduleSettings',
            manualMode: 'manualModeEnabled',
            /** moduleSettings: previews on; a scene may overlap an earlier memory (else `/scenememory` refuses). */
            previews: 'showMemoryPreviews',
            allowOverlap: 'allowSceneOverlap',
            /**
             * moduleSettings: where memories end in the chat, `boundaryMode` one of `boundaryModes`
             * (anything else, or none, reads as `both`); the Clip button on text selection
             * (`clipButton`, on unless false). Its panel saves both with saveSettingsDebounced.
             */
            boundaryMode: 'memoryBoundaryMode',
            boundaryModes: Object.freeze({ off: '', divider: 'divider', button: 'button', both: 'both' }),
            clipButton: 'showFloatingClipButton',
            /**
             * Its settings' profiles (each with a `name` and a `profileKey`) and the default
             * profile's index. A chat may pick its own profile (from 9.6): its key in
             * `chatMetadata[chatMetadataKey][chatProfileKey]`. A memory uses that profile, or the
             * default when the chat has none or its profile is gone (Memory Books 9.6.1's
             * `resolveProfileIndex`; an invalid default reads as the first profile).
             */
            profiles: 'profiles',
            defaultProfile: 'defaultProfile',
            profileKey: 'profileKey',
            chatProfileKey: 'memoryProfileKey',
            /**
             * The settings the app's Memory Books screen shows, in moduleSettings, by the app's own
             * name. Memory Books reads them live; its panel saves each with saveSettingsDebounced.
             * Limits are its panel's: messages 5–200, tokens 1–1,000,000, kept visible 0–50, earlier
             * memories 0–7, max length 0 or more (0: SillyTavern's own). `autoCount` is `messages`
             * or `tokens` (anything else reads as messages). `hide` is one of `hideModes`; without it
             * the old switches `hideLegacyAll` / `hideLegacyLast` decide, and a write removes them,
             * as its panel does. `suggestSummaries`: it asks once there are enough memories for an Arc (or for
             * the kinds picked in its panel). `rollBack`: after messages were deleted it also deletes their
             * memories; for the newest messages without a question. `versions`: as `previewVersions`.
             */
            settings: Object.freeze({
                versions: Object.freeze(['9.4', '9.5', '9.6', '9.7']),
                keys: Object.freeze({
                    reviewMemories: 'showMemoryPreviews',
                    autoMemories: 'autoSummaryEnabled',
                    autoCount: 'autoSummaryTriggerMode',
                    autoMessages: 'autoSummaryInterval',
                    autoTokens: 'autoSummaryTokenThreshold',
                    reviewSummaries: 'showConsolidationPreviews',
                    hide: 'autoHideMode',
                    keepVisible: 'unhiddenEntriesCount',
                    earlierMemories: 'defaultMemoryCount',
                    maxLength: 'maxTokens',
                    suggestSummaries: 'autoConsolidationPromptEnabled',
                    rollBack: 'autoRollbackEnabled',
                }),
                switches: Object.freeze(['reviewMemories', 'autoMemories', 'reviewSummaries', 'suggestSummaries', 'rollBack']),
                numbers: Object.freeze({
                    autoMessages: Object.freeze([5, 200]),
                    autoTokens: Object.freeze([1, 1000000]),
                    keepVisible: Object.freeze([0, 50]),
                    earlierMemories: Object.freeze([0, 7]),
                    maxLength: Object.freeze([0, Number.MAX_SAFE_INTEGER]),
                }),
                autoCounts: Object.freeze({ messages: 'messages', tokens: 'tokens' }),
                hideModes: Object.freeze({ none: 'none', all: 'all', last: 'last' }),
                hideLegacyAll: 'autoHideAllMessages',
                hideLegacyLast: 'autoHideLastMemory',
            }),
            /**
             * A profile's fields. `connection`: `api` (one of `providers`, `sameAsSillyTavern`,
             * `custom` or `ownKey`), `model`, `temperature` (`temperatureRange`), `boundProfile` (a
             * Custom connection bound to a SillyTavern connection profile), and for `ownKey` (Full Manual
             * Configuration) its own endpoint and API key, which the app never reads. `prompt`: the
             * summary prompt's key; `legacyPrompt`: old custom prompt text, which wins over it.
             * `builtin`: the one "Current SillyTavern Settings" profile, whose name and connection
             * Memory Books puts back on every save (`builtinName`: its translated name). A new key
             * is `keyPrefix` + Date.now() in base 36 + '-' + 8 random base-36 characters; a new name
             * drops `nameForbidden` and gets " (1)", " (2)" … when taken (its generateSafeProfileName).
             */
            profile: Object.freeze({
                name: 'name',
                connection: 'connection',
                api: 'api',
                model: 'model',
                temperature: 'temperature',
                boundProfile: 'connectionProfileId',
                prompt: 'preset',
                legacyPrompt: 'prompt',
                builtin: 'isBuiltinCurrentST',
                builtinName: Object.freeze(['Current SillyTavern Settings', 'STMemoryBooks_Profile_CurrentST']),
                sameAsSillyTavern: 'current_st',
                custom: 'custom',
                ownKey: 'full-manual',
                keyPrefix: 'profile-',
                nameForbidden: /[<>:"/\\|?*]/g,
                modelForbidden: /[<>]/g,
                temperatureRange: Object.freeze([0, 2]),
            }),
            /** Its profile editor's provider list ([api, name]), between Same as SillyTavern and Custom. */
            providers: Object.freeze([
                ['ai21', 'AI21'], ['aimlapi', 'AI/ML API'], ['claude', 'Anthropic/Claude'], ['azure_openai', 'Azure OpenAI'],
                ['chutes', 'Chutes'], ['cohere', 'Cohere'], ['cometapi', 'Comet API'], ['deepseek', 'DeepSeek'],
                ['electronhub', 'Electron Hub'], ['fireworks', 'Fireworks'], ['makersuite', 'Google AI Studio'], ['groq', 'Groq'],
                ['mistralai', 'MistralAI'], ['moonshot', 'Moonshot'], ['nanogpt', 'NanoGPT'], ['openai', 'OpenAI'],
                ['openrouter', 'OpenRouter'], ['perplexity', 'Perplexity'], ['pollinations', 'Pollinations'],
                ['siliconflow', 'SiliconFlow'], ['vertexai', 'Vertex AI'], ['xai', 'xAI'], ['zai', 'Z.AI'],
            ].map(Object.freeze)),
            /**
             * Its summary prompts: a SillyTavern user file, `{ version: 1, overrides: { key: {
             * displayName, prompt, createdAt } } }`, with every built-in after its first run. Memory
             * Books caches it per page load, so the app reads it from the server itself (no-store).
             */
            promptsFile: '/user/files/stmb-summary-prompts.json',
            /**
             * Writing the prompt file (checked in 9.6.1, unchanged since 9.4). Memory Books saves it
             * whole through SillyTavern's file upload (`uploadPath`, body `{ name: fileName, data }`,
             * the UTF-8 JSON in base64, indented by 2). It replaces the whole file with its built-ins
             * when its read fails or the file isn't `version` with an `overrides` object whose every
             * entry has a non-empty string `text` and, if any, a string `name`. It reads the file
             * lazily (its settings, its prompt manager or a memory) and keeps it until the page
             * reloads. A built-in without an entry uses its own bundled text, which the page can't
             * read, under its translated name (`builtins`: key → [English name, translation key]).
             * Its Duplicate names the copy `name + copySuffix`; a new key is the name's slug (lower
             * case, runs of anything but a–z and 0–9 as one '-', at most `slugMax` characters) with
             * -2, -3 … while an entry or a built-in has it. Deleting a built-in's entry brings back
             * its original text.
             */
            prompts: Object.freeze({
                versions: Object.freeze(['9.4', '9.5', '9.6', '9.7']),
                fileName: 'stmb-summary-prompts.json',
                uploadPath: '/api/files/upload',
                version: 1,
                overrides: 'overrides',
                name: 'displayName',
                text: 'prompt',
                created: 'createdAt',
                updated: 'updatedAt',
                copySuffix: ' (Copy)',
                slugMax: 50,
                builtins: Object.freeze({
                    summary: Object.freeze(['Summary - Detailed beat-by-beat summaries in narrative prose', 'STMemoryBooks_DisplayName_summary']),
                    group: Object.freeze(['Group - Shared group memory with clear attribution', 'STMemoryBooks_DisplayName_group']),
                    char: Object.freeze(['Character - Targeted character memory', 'STMemoryBooks_DisplayName_char']),
                    summarize: Object.freeze(['Summarize - Bullet-point format', 'STMemoryBooks_DisplayName_summarize']),
                    synopsis: Object.freeze(['Synopsis - Long and comprehensive (beats, interactions, details) with headings', 'STMemoryBooks_DisplayName_synopsis']),
                    sumup: Object.freeze(['Sum Up - Concise story beats in narrative prose', 'STMemoryBooks_DisplayName_sumup']),
                    minimal: Object.freeze(['Minimal - Brief 1-2 sentence summary', 'STMemoryBooks_DisplayName_minimal']),
                    northgate: Object.freeze(['Northgate - Intended for creative writing. By Northgate on ST Discord', 'STMemoryBooks_DisplayName_northgate']),
                    aelemar: Object.freeze(['Aelemar - Focuses on plot points and character memories. By Aelemar on ST Discord', 'STMemoryBooks_DisplayName_aelemar']),
                    comprehensive: Object.freeze(['Comprehensive - Synopsis plus improved keywords extraction', 'STMemoryBooks_DisplayName_comprehensive']),
                }),
            }),
            /**
             * Its side prompts (checked in 9.6.1): a SillyTavern user file read and written like the
             * summary prompts (`file` / `fileName`, the same upload). `{ version: 2, prompts: { key:
             * { key, name, enabled, prompt, responseFormat, settings, triggers, specialKind?,
             * createdAt, updatedAt } }, sets: { key: { key, name, items: [{ id, promptKey, label?,
             * runtimeMacros? }] } } }`. Every built-in is in the file. Memory Books replaces the whole
             * file with its built-ins and no sets when its read fails or the file fails its check:
             * each prompt's `key` equals its map key, a non-empty string `name`, a boolean `enabled`,
             * a string `prompt`, `settings` and `triggers` objects (`interval` with `visibleMessages`
             * ≥ 1, `afterMemory` with a boolean `enabled`, `commands` an array of non-empty strings,
             * each optional), and sets of that shape. It caches the file per page load, like the
             * summary prompts.
             *
             * A side prompt runs by itself when it is `enabled` and has `afterMemory.enabled` (after
             * each memory) or `interval.visibleMessages` (every N visible messages), and its Prompt,
             * Response format and lorebook title override (`settings.lorebook.titleOverride`) leave no
             * custom macro (`macro`: a `{{…}}` SillyTavern doesn't replace). A chat's or the default
             * side prompt set limits those runs to the set's prompts. `manual` in `commands`: it can
             * be run by hand, on or off. `specialKey` (`special` set): Memory Assistance, which Memory
             * Books keeps off and sets up itself. Its editor refuses lorebook entry keywords
             * (`settings.lorebook.keywords`) with a custom macro the Prompt and Response format don't
             * have. `on` / `off`: its slash commands that turn one prompt (or `all`) on or off by name
             * (exact name, key or name slug first, then looser matches; the slug as `safeSlug`:
             * lower case, runs of anything but a–z and 0–9 as one '-', at most `slugMax`, else
             * `slugFallback`) and save only `enabled` and `updated`, from its cached copy.
             * `builtins`: the keys of its own side prompts.
             */
            sidePrompts: Object.freeze({
                versions: Object.freeze(['9.6', '9.7']),
                file: '/user/files/stmb-side-prompts.json',
                fileName: 'stmb-side-prompts.json',
                uploadPath: '/api/files/upload',
                version: 2,
                prompts: 'prompts',
                sets: 'sets',
                key: 'key',
                name: 'name',
                enabled: 'enabled',
                text: 'prompt',
                format: 'responseFormat',
                settings: 'settings',
                triggers: 'triggers',
                special: 'specialKind',
                specialKey: 'clip-review',
                created: 'createdAt',
                updated: 'updatedAt',
                afterMemory: 'onAfterMemory',
                interval: 'onInterval',
                visibleMessages: 'visibleMessages',
                commands: 'commands',
                manual: 'sideprompt',
                lorebook: 'lorebook',
                titleOverride: 'entryTitleOverride',
                keywords: 'entryKeywords',
                setItems: 'items',
                itemId: 'id',
                itemPrompt: 'promptKey',
                itemLabel: 'label',
                itemMacros: 'runtimeMacros',
                macro: '\\{\\{[^{}]+\\}\\}',
                slugMax: 50,
                slugFallback: 'sideprompt',
                on: 'sideprompt-on',
                off: 'sideprompt-off',
                all: 'all',
                builtins: Object.freeze(['plotpoints', 'status', 'cast', 'assess', 'clip-review']),
            }),
            /**
             * Manual mode's book: a character lock (`characterMemoryBookLocks[avatar].lorebookName`)
             * wins over the chat's own pick (`chatMetadata[chatMetadataKey].manualLorebook`). In
             * Automatic mode the book is the chat's lorebook. `boundary`: the last message id in a
             * memory (missing when none).
             */
            locks: 'characterMemoryBookLocks',
            lockLorebook: 'lorebookName',
            chatMetadataKey: 'STMemoryBooks',
            manualLorebook: 'manualLorebook',
            boundary: 'highestMemoryProcessed',
            /**
             * Its slash commands: `next` makes a memory from the message after the boundary to the
             * newest (no arguments); `scene` takes "start-end" (message ids) and refuses a scene
             * that overlaps an earlier memory unless `allowOverlap` is on. With jobs on, both queue
             * a job and return.
             */
            commands: Object.freeze({ next: 'nextmemory', scene: 'scenememory' }),
            /**
             * The scene range `/scenememory` marks, in `chatMetadata[chatMetadataKey]` (message ids).
             * Memory Books keeps it after the memory (unless "Clear scene after memory"), and its
             * automatic memories refuse to run while it overlaps an earlier memory. It reads the range
             * from its own in-memory copy too, so only its own buttons clear it: each message's
             * `startButton` / `endButton` toggles that marker off when it has `markerOn` (checked in
             * 9.6.1).
             */
            scene: Object.freeze({
                start: 'sceneStart',
                end: 'sceneEnd',
                startButton: '.mes_stmb_start',
                endButton: '.mes_stmb_end',
                markerOn: 'on',
            }),
            /**
             * The app's message picker for a memory from chosen messages: a tap on a message
             * (`chatScreen.message`, its id in `chatScreen.messageIdAttr`) in the chat list (`chat`)
             * is the app's while `mode` is on the body, and the `tt-` classes (the app's own names)
             * mark the picked range (styles in clean-theme.css). `label`, on the message's card
             * (`card`), holds the First / Last tag's text.
             */
            picking: Object.freeze({
                chat: '#chat',
                card: '.mes_block',
                mode: 'tt-picking',
                first: 'tt-pick-first',
                last: 'tt-pick-last',
                between: 'tt-pick-between',
                faded: 'tt-pick-faded',
                label: 'data-tt-pick-label',
            }),
            /** SillyTavern's event after a lorebook save (name, data); Memory Books saves memories with it. */
            bookChanged: 'WORLDINFO_UPDATED',
            /**
             * Its loaded bundle (a module script under this folder; importing that exact URL gives the
             * running module) exports `isMemoryProcessing()`: making a memory directly, or an active
             * job of the open chat.
             */
            bundleScript: 'script[src*="/third-party/SillyTavern-MemoryBooks/"]',
            processing: 'isMemoryProcessing',
            /**
             * Fields on the entries it saves. Memories: `memory`, `start` / `end` (message ids) and
             * `chatId` (the chat file name). Summaries: `memory`, `summary`, `tier` (no chat or range).
             * Trackers and clips: only their title suffix.
             */
            entry: Object.freeze({
                memory: 'stmemorybooks',
                summary: 'stmbSummary',
                tier: 'stmbSummaryTier',
                start: 'STMB_start',
                end: 'STMB_end',
                chatId: 'STMB_chatId',
                /** A summary's sources (entry uids). An old Arc has `oldArc`, or `oldType` "arc", instead of `summary`. */
                sources: 'stmbSourceEntryUids',
                oldArc: 'stmbArc',
                oldType: 'type',
                oldTypeArc: 'arc',
                trackerSuffix: ' (STMB SidePrompt)',
                clipSuffix: ' [STMB Clip]',
                /**
                 * The last message a tracker or side prompt covered, and when it ran. Memory Books waits for that
                 * message number again, so they mean nothing in another chat. A side prompt has its own pair,
                 * with its key in between (`STMB_sp_<key>_lastMsgId`).
                 */
                progress: Object.freeze(['STMB_tracker_lastMsgId', 'STMB_tracker_lastRunAt', 'STMB_score_lastMsgId']),
                sidePromptProgress: /^STMB_sp_.*_(lastMsgId|lastRunAt)$/,
            }),
            preview: Object.freeze({
                popup: 'dialog.stmb-popup',
                title: '#stmb-preview-title',
                content: '#stmb-preview-content',
                keywords: '#stmb-preview-keywords',
                sceneLines: '.stmb-box .fontsize90p',
                save: '.popup-controls [data-result="1"]',
                cancel: '.popup-controls [data-result="0"]',
                summaries: Object.freeze({
                    list: '.stmb-consolidation-preview-list',
                    card: '.stmb-consolidation-preview-card',
                    indexData: 'data-summary-index',
                    heading: 'h4',
                    title: '.stmb-consolidation-preview-title',
                    content: '.stmb-consolidation-preview-content',
                    keywords: '.stmb-consolidation-preview-keywords',
                    accept: 'input[type="radio"][value="accept"]',
                    reject: 'input[type="radio"][value="reject"]',
                    source: 'details .marginBot10',
                    sourceTitle: 'strong',
                    unclear: '.info-block.warning',
                    count: '.info-block',
                    retry: '.popup-controls [data-result="1004"]',
                }),
            }),
            /**
             * Making a summary by hand, through its own pop-ups (checked in 9.6.1; the same in the
             * source from 9.4.0). `menuItem` (SillyTavern's extensions menu) opens its main pop-up,
             * known by `mainMark`. That has three `customButtons`; the middle one opens the
             * consolidation dialog: the only one without a result (`consolidateResult`), its label
             * starting with `consolidateIcon` before the translated words. The dialog is known by `list`
             * and isn't marked `stmb-popup`: the book (`book`, a select by name), the kind to make
             * (`tier`, 1 Arc … `tiers` Epic; a change draws the list again), one ticked `item` per
             * available entry (its value the uid, its row the title or `untitled`), and `originals`
             * (turn the sources off). Run (`run`) is disabled below the minimum. An entry is available for a
             * kind when it has `entry.memory`, is on, and is one kind lower (0: a memory). They are
             * listed by the number in the title: `[12]` anywhere (`numbered`), else leading digits
             * (`leading`), else 0.
             * `minimums`: moduleSettings' minimum of available entries by kind; missing: `defaultMinimum`,
             * never below 1. `driven`: the app's own class (clean-theme.css) that keeps these pop-ups
             * unseen while the app fills them. `toastTitle`: the title of every error toast it shows.
             */
            summary: Object.freeze({
                versions: Object.freeze(['9.4', '9.5', '9.6', '9.7']),
                menuItem: '#stmb-menu-item',
                mainMark: '#stmb-profile-select',
                customButtons: '.popup-controls > .popup-button-custom',
                resultAttr: 'data-result',
                consolidateResult: 'undefined',
                consolidateIcon: '\u{1F308}',
                cancel: '.popup-controls .popup-button-cancel',
                run: '.popup-controls .popup-button-ok',
                list: '#stmb-arc-list',
                book: '#stmb-consolidation-lorebook',
                tier: '#stmb-summary-tier',
                item: '.stmb-arc-item',
                untitled: '(untitled)',
                originals: '#stmb-arc-disable-originals',
                tiers: 6,
                numbered: /\[(\d+)\]/,
                leading: /^(\d+)[\s-]/,
                minimums: 'summaryTierMinimums',
                defaultMinimum: 5,
                driven: 'tt-driven',
                toastTitle: 'STMemoryBooks',
            }),
            /**
             * The questions it asks in pop-ups of its own (memory-questions.js), checked in the source of 9.7.0. `asked`: the
             * app's own class (clean-theme.css) on one the app asks itself. Each is known by its `title`, one of `titles`
             * ([fallback, key] pairs), or by what is in it:
             * - Lorebook missing: Cancel (no OK) ends what needed the lorebook, and an automatic memory asks again after the next
             *   reply. In manual mode an automatic memory without a lorebook has a pop-up of its own, with `postpone` (a select of
             *   10 to 50 messages) that its Cancel obeys. `retry`: a line only an automatic memory's has (manual mode's look the same).
             *   Automatic memories, in either mode, wait until the chat has `nextPrompt` messages (chatMetadata); they leave out the
             *   newest `buffer` messages (moduleSettings, 0–50).
             * - Create Memory: `scene` holds "Start: Message #12 (…)" … and ends in the estimated tokens; `scenePrompt` tells it from
             *   other pop-ups. `warning` is there when it is over the token limit; `profile` the profile's name. OK makes it.
             * - Consolidation Available: `suggested` (chatMetadata) is "tier:count", set right before it opens. Cancel means later.
             * - Pending progress: no title, one row per chat (`rowKey` its key) with Apply and Discard, in that order, when that chat
             *   is open; the row goes once it is done. Its records are in the extension's settings (`key`, `records`): `end`, the last
             *   message, and in `origin` where the memories ended before (`before`, null for none). Discard asks once more (`discard`).
             * - Rollback scope: `rollBackBody` with the numbers in it; `all` and `affected` are its two buttons, Cancel keeps everything.
             *   Asked only when messages in the middle were deleted. With `deletesMemories` (moduleSettings) off nothing is deleted.
             * - Dependent consolidations: a list item per summary, "title — lorebook (tier 1)". OK deletes them and the memories, Cancel nothing.
             * - Consolidation recovery (from 9.7): opens by itself as the page loads, when a summary was being saved as the page before ended.
             *   One row per summary in `list` (`rowKey` its record's id) with `resume`, or `dismiss` once it isn't sure of it (`unsure`).
             *   Its records are in the extension's settings (`key`). Resume asks the model for nothing: it adds the summary when the lorebook
             *   hasn't got it and its sources are the same, and the row goes; the button works again when that failed. One that is `saved`
             *   only needs that to be forgotten. Whether the `sources` are the same it tells by a hash of each entry (`hash`, and `contentHash`
             *   without the two `offKeys`): `hashStart` and `hashStep` (FNV-1a) over its JSON with sorted keys. SillyTavern 1.20 rewrites an entry's
             *   `filter` when it reads a lorebook again (none, or `{ isExclude, names, tags }`, becomes a list), which Memory Books takes
             *   for a change of the user's: then it isn't sure. Cancel leaves everything for the next time the page loads.
             */
            questions: Object.freeze({
                versions: Object.freeze(['9.6', '9.7']),
                asked: 'tt-asked',
                title: 'h3, h4',
                titles: Object.freeze({
                    lorebook: Object.freeze(['Memory Lorebook Missing', 'STMemoryBooks_MemoryLorebookMissingTitle']),
                    summary: Object.freeze(['Consolidation Available', 'STMemoryBooks_AutoConsolidationPrompt_Title']),
                    rollBack: Object.freeze(['Choose memory rollback scope', 'STMemoryBooks_AutoRollback_ScopeTitle']),
                    rollBackSummaries: Object.freeze(['Delete dependent consolidations?', 'STMemoryBooks_AutoRollback_ConsolidationTitle']),
                    discard: Object.freeze(['Discard pending update', 'STMemoryBooks_Progress_Discard']),
                }),
                postpone: '#stmb-postpone-messages',
                retry: Object.freeze(['After selecting a lorebook, try again.', 'STMemoryBooks_AutoSummaryRetryAfterSelection']),
                nextPrompt: 'autoSummaryNextPromptAt',
                putOffBy: 20,
                buffer: 'autoSummaryBuffer',
                scene: '#stmb-scene-block',
                scenePrompt: '#stmb-summary-prompt',
                /** Only in its main window, which shows the marked messages and the prompt too. */
                mainWindow: '#stmb-profile-select',
                warning: '.info-block.warning',
                profile: 'h5 .success',
                suggested: 'autoConsolidationLastPromptKey',
                progress: Object.freeze({
                    status: 'p[role="status"]',
                    rowKey: 'data-chat-key',
                    key: 'pendingProgress',
                    records: 'records',
                    chatKey: 'chatKey',
                    end: 'end',
                    origin: 'origin',
                    before: 'highest',
                }),
                recovery: Object.freeze({
                    list: '#stmb-recovery-list',
                    rowKey: 'data-checkpoint-id',
                    resume: '.stmb-resume-consolidation',
                    dismiss: '.stmb-dismiss-consolidation',
                    key: 'consolidationCheckpoints',
                    id: 'id',
                    status: 'status',
                    saved: 'completed',
                    unsure: 'needsReview',
                    book: 'lorebookName',
                    candidate: 'candidate',
                    title: 'title',
                    options: 'options',
                    tier: 'targetTier',
                    sources: 'sources',
                    uid: 'uid',
                    hash: 'hash',
                    contentHash: 'contentHash',
                    offKeys: Object.freeze(['disable', 'disabledBySummaryId']),
                    hashStart: 0x811c9dc5,
                    hashStep: 0x01000193,
                    filter: 'characterFilter',
                }),
                rollBackBody: Object.freeze(['Deleting {{count}} message(s) from the middle of the chat affects {{memories}} Memory entry or entries.', 'STMemoryBooks_AutoRollback_ScopeBody']),
                all: '.popup-controls [data-result="1001"]',
                affected: '.popup-controls [data-result="1002"]',
                rows: 'ul li',
                deletesMemories: 'autoRollbackDeleteLastMemory',
            }),
            /**
             * Its Jobs drawer (only while SillyTavern's Top Info Bar is there; without it Memory
             * Books makes memories directly, with no jobs). The drawer lists only the open chat's
             * jobs and redraws its rows every second. Each row: a tone class, the title (`strong`),
             * a status label, detail, meta lines (lorebook, range, elapsed "42s" / "1m 5s") and an
             * error line; buttons carry `data-action` and `data-job-id`. Labels are translated with
             * SillyTavern's `translate(fallback, key)`, so the page compares with the same call. Tones: running (queued and every active state), awaiting
             * (needs review / awaiting approval), failed (failed, blocked, canceled), completed.
             * A blocked summary job: one of its sources changed after it started. It has no review to
             * open, and its Retry compares with the same old sources, so it blocks again.
             * Retry for a failed memory job: Retry All (`retryAll`); other kinds: `retry`. A running
             * job stopped with Cancel shows as failed, its error ending in `cancelReason` (the abort
             * reason, not translated).
             * `versions`: as `previewVersions`. Checked with Memory Books 9.4.0 and 9.6.1.
             */
            jobs: Object.freeze({
                versions: Object.freeze(['9.4', '9.5', '9.6', '9.7']),
                rows: '#stmb-jobs-rows',
                row: '.stmb-jobs-row',
                title: 'strong',
                status: '.stmb-jobs-row-status',
                meta: '.stmb-jobs-row-meta',
                error: '.stmb-jobs-row-error',
                jobId: '[data-job-id]',
                jobIdAttr: 'data-job-id',
                actionAttr: 'data-action',
                /** A meta line with the elapsed time: "42s" or "1m 5s" (minutes, seconds). */
                elapsed: /^(?:(\d+)m )?(\d+)s$/,
                toneRunning: 'stmb-jobs-tone-running',
                toneAwaiting: 'stmb-jobs-tone-awaiting',
                toneFailed: 'stmb-jobs-tone-failed',
                cancel: 'cancel-job',
                retryAll: 'retry-all',
                retry: 'retry-job',
                cancelReason: 'stmb-job-cancel',
                /** A summary job's title: the kind's name, never translated; tier 1 first. A side prompt of the same name looks the same. */
                summaryTitles: Object.freeze(['Arc', 'Chapter', 'Book', 'Legend', 'Series', 'Epic']),
                /** [fallback, key] pairs, as Memory Books passes them. */
                labels: Object.freeze({
                    queued: Object.freeze(['Queued', 'STMemoryBooks_Jobs_Queued']),
                    canceled: Object.freeze(['Canceled', 'STMemoryBooks_Jobs_Canceled']),
                    blocked: Object.freeze(['Blocked', 'STMemoryBooks_Jobs_Blocked']),
                    memory: Object.freeze(['Memory', 'STMemoryBooks_Jobs_Memory']),
                    range: Object.freeze(['Messages — Start: {{start}} · End: {{end}}', 'STMemoryBooks_Jobs_MessageRange']),
                }),
            }),
        }),

        /** power_user (getContext().powerUserSettings) fields for persona lorebooks. */
        powerUser: Object.freeze({
            context: 'powerUserSettings',
            personaNames: 'personas',
            personaDescriptions: 'persona_descriptions',
            personaLorebook: 'lorebook',
            currentPersonaLorebook: 'persona_description_lorebook',
        }),

        /**
         * Personas. Verified against 1.19.0 source. Data is in powerUser.context; `user_avatar`
         * isn't on getContext(), so the bridge imports SillyTavern's own personas module (a live
         * binding: read it each time).
         */
        personas: Object.freeze({
            modulePath: '/scripts/personas.js',
            module: Object.freeze({
                /** The active persona's avatar id (reassigned: read it each time). */
                active: 'user_avatar',
                /** (avatarId): switches like a click in SillyTavern's list; emits PERSONA_CHANGED. */
                select: 'setUserAvatar',
                /** (state, 'chat'): chat_metadata.persona = the active persona. */
                setLock: 'setPersonaLockState',
            }),
            /** powerUserSettings fields. */
            descriptions: 'persona_descriptions',
            defaultPersona: 'default_persona',
            /**
             * true: SillyTavern locks every picked persona to the open chat (`setUserAvatar` checks
             * it before its first await).
             */
            autoLock: 'persona_auto_lock',
            descriptor: Object.freeze({ description: 'description', title: 'title' }),
            /** The name SillyTavern gives a picture file without a persona (personas.js `addMissingPersonas`). Checked in 1.20.2. */
            unnamed: '[Unnamed Persona]',
            /**
             * Slash commands whose callbacks are called directly (SlashCommandParser.commands[name]
             * .callback(args, '')): SillyTavern's own create / update / delete, without the
             * parser, so `{{user}}` and quotes in a description stay as typed.
             */
            commands: Object.freeze({
                create: 'persona-create',
                update: 'persona-update',
                remove: 'persona-delete',
            }),
            thumbnailType: 'persona',
            /** Where the commands upload a picture (personas.js `uploadPersonaAvatar`); they don't say when that failed. Same in 1.19.1 and 1.20.2. */
            pictureUploadPath: '/api/avatars/upload',
            events: Object.freeze([
                'PERSONA_CHANGED',
                'PERSONA_CREATED',
                'PERSONA_UPDATED',
                'PERSONA_RENAMED',
                'PERSONA_DELETED',
                'CHAT_CHANGED',
            ]),
        }),

        /**
         * The app's name for each text field of a card → its argument in `/char-update`. All take
         * text: `tags` separated by commas, `depthPromptDepth` a whole
         * number, `depthPromptRole` `system`, `user` or `assistant`. Verified on 1.19.1 (source and
         * a live page).
         */
        characterFieldArgs: Object.freeze({
            name: 'name',
            description: 'description',
            firstMessage: 'firstMessage',
            personality: 'personality',
            scenario: 'scenario',
            reminder: 'depthPrompt',
            reminderDepth: 'depthPromptDepth',
            reminderFrom: 'depthPromptRole',
            startInstructions: 'systemPrompt',
            endInstructions: 'postHistoryInstructions',
            notes: 'creatorNotes',
            tags: 'tags',
            madeBy: 'creator',
            version: 'characterVersion',
            exampleChats: 'messageExamples',
        }),

        /**
         * Create a character: the request SillyTavern's own `/char-create` makes, which answers with the new avatar
         * key as plain text. Not the command itself: it reads the whole character list after that, and when only
         * that fails it says that nothing was created. Verified in the source of 1.19.1 and 1.20.1
         * (`createCharacterCallback` in `slash-commands.js`, `/create` in `src/endpoints/characters.js`).
         */
        characterCreate: Object.freeze({
            path: '/api/characters/create',
            /** The app's name for each text field → its name in the request. The server fills in what is missing. */
            fields: Object.freeze({
                name: 'ch_name',
                description: 'description',
                firstMessage: 'first_mes',
                personality: 'personality',
                scenario: 'scenario',
                reminder: 'depth_prompt_prompt',
                reminderDepth: 'depth_prompt_depth',
                reminderFrom: 'depth_prompt_role',
                startInstructions: 'system_prompt',
                endInstructions: 'post_history_instructions',
                notes: 'creator_notes',
                tags: 'tags',
                madeBy: 'creator',
                version: 'character_version',
                exampleChats: 'mes_example',
            }),
            /** Fields of the picture's upload, a form ([characterUpdate].avatarUploadPath). */
            picture: 'avatar',
            pictureOf: 'avatar_url',
            /** Option of getRequestHeaders: the browser sets the form's own content type. */
            withoutContentType: 'omitContentType',
        }),

        /**
         * Edit a character: SillyTavern's own `/char-update` callback, called directly
         * (SlashCommandParser.commands[name].callback(args, '')) so `{{char}}`, quotes and pipes stay as typed.
         * It merges only the given fields into the card on the server
         * (`/api/characters/merge-attributes`), then uploads the picture, re-reads the card and
         * emits CHARACTER_EDITED. Returns the avatar key, or '' on failure. `char` finds the open
         * character by name or key first, then any character by key. Verified on 1.19.1 (source and
         * a live page).
         */
        characterUpdate: Object.freeze({
            command: 'char-update',
            args: Object.freeze({
                char: 'char',
                /** A `data:image/…` URL (resolveAvatarData). */
                avatar: 'avatar',
                /** 'false': no crop popup in the hidden page. */
                avatarPromptResize: 'avatarPromptResize',
            }),
            /**
             * The picture upload `/char-update` makes after the merge. A failed upload only
             * toasts and the command still returns the key, so the bridge watches this request's
             * resource entry (`responseStatus`) instead.
             */
            avatarUploadPath: '/api/characters/edit-avatar',
        }),

        /**
         * The model connection (the banner's Connect). The same buttons SillyTavern's auto-connect presses
         * (`RossAscends-mods.js` `RA_autoconnect`), by `main_api`; other APIs (e.g. `koboldhorde`)
         * have none. Each carries the `disabled` class while an attempt runs (`startStatusLoading()`
         * to `stopStatusLoading()`). Verified in 1.19.1's source and in a live
         * page.
         */
        model: Object.freeze({
            /** getContext() members. */
            onlineStatus: 'onlineStatus',
            mainApi: 'mainApi',
            /** onlineStatus while not connected. */
            noConnection: 'no_connection',
            /** Key into context.event_types; emitted only when the status changes, with the new one. */
            statusChanged: 'ONLINE_STATUS_CHANGED',
            connectButtons: Object.freeze({
                kobold: '#api_button',
                novel: '#api_button_novel',
                textgenerationwebui: '#api_button_textgenerationwebui',
                openai: '#api_button_openai',
            }),
            connectingClass: 'disabled',
        }),

        /**
         * API connections. Verified against 1.19.1's source and a live page. SillyTavern's own maps: `onConnectButtonClick`'s key per
         * source (`openai.js`), the Text Completion connect button's key list and `SERVER_INPUTS`
         * (`textgen-settings.js`), `getModelOptions`' model control per source or type
         * (`slash-commands.js`). Keys are SECRET_KEYS member names (`secrets.js`), resolved at runtime.
         */
        apiConnection: Object.freeze({
            /** `main_api` select; option text is SillyTavern's own (translated) name. */
            apiSelect: '#main_api',
            sourceSelect: '#chat_completion_source',
            typeSelect: '#textgen_type',
            /** `main_api` values the app sets up; every other API is "Set up in full SillyTavern". */
            chatApi: 'openai',
            textApi: 'textgenerationwebui',
            /** getContext() members: settings objects (live, read each time). */
            chatSettings: 'chatCompletionSettings',
            textSettings: 'textCompletionSettings',
            chatSourceField: 'chat_completion_source',
            textTypeField: 'type',
            /** chatCompletionSettings: Custom's server address and model name. */
            customUrlField: 'custom_url',
            customModelField: 'custom_model',
            /** textCompletionSettings.server_urls[type]: each local type's saved address. */
            serverUrlsField: 'server_urls',
            /** getContext(): the selected Chat Completion model, per source (openai.js). */
            getChatModel: 'getChatCompletionModel',
            /** `power_user.auto_connect`; the checkbox's `input` handler saves it (power-user.js). */
            powerUserAutoConnect: 'auto_connect',
            autoConnectCheckbox: '#auto-connect-checkbox',
            autoConnectEvent: 'input',
            /**
             * The statuses SillyTavern sets for a check it skips (openai.js getStatusOpen): Custom whenever its check
             * fails, OpenAI and Text Completion Generic / Text Generation WebUI with Bypass status check on. The second
             * one is new in 1.20: Custom with a provider from its own list. The third: sources without a check, such as
             * Claude or Z.AI. The fourth: Custom with an address that isn't one. Compared through SillyTavern's own
             * `translate`, so any UI language matches.
             */
            i18nModulePath: '/scripts/i18n.js',
            translate: 'translate',
            bypassedStatuses: Object.freeze([
                'Status check bypassed', 'Not checked; use Test Message', 'Key saved; press "Test Message" to verify.',
                'Invalid endpoint URL. Requests may fail.',
            ]),
            secretsModulePath: '/scripts/secrets.js',
            /** secrets.js exports: SECRET_KEYS (name → key) and secret_state (live binding). */
            secretKeys: 'SECRET_KEYS',
            secretState: 'secret_state',
            /** One secret_state entry: never read its `value` (masked, or the whole key with allowKeysExposure). */
            secretActive: 'active',
            secretLabel: 'label',
            /**
             * Chat Completion sources the app sets up: SECRET_KEYS member and model control id.
             * `keyOptional`: SillyTavern connects without a key (`keyless`). `address`: Custom's
             * server address (`/api-url api=custom`). Endpoint / region selects (SiliconFlow,
             * MiniMax, Z.AI) keep their saved choice, set in full SillyTavern. Sources not listed here
             * (Azure OpenAI, Vertex AI, Cloudflare Workers AI, Pollinations: extra required setup)
             * are "Set up in full SillyTavern".
             */
            chatSources: Object.freeze({
                openai: Object.freeze({ secret: 'OPENAI', model: 'model_openai_select' }),
                custom: Object.freeze({ secret: 'CUSTOM', model: 'custom_model_id', keyOptional: true, address: true }),
                ai21: Object.freeze({ secret: 'AI21', model: 'model_ai21_select' }),
                aimlapi: Object.freeze({ secret: 'AIMLAPI', model: 'model_aimlapi_select' }),
                chutes: Object.freeze({ secret: 'CHUTES', model: 'model_chutes_select' }),
                claude: Object.freeze({ secret: 'CLAUDE', model: 'model_claude_select' }),
                cohere: Object.freeze({ secret: 'COHERE', model: 'model_cohere_select' }),
                deepseek: Object.freeze({ secret: 'DEEPSEEK', model: 'model_deepseek_select' }),
                electronhub: Object.freeze({ secret: 'ELECTRONHUB', model: 'model_electronhub_select' }),
                fireworks: Object.freeze({ secret: 'FIREWORKS', model: 'model_fireworks_select' }),
                groq: Object.freeze({ secret: 'GROQ', model: 'model_groq_select' }),
                makersuite: Object.freeze({ secret: 'MAKERSUITE', model: 'model_google_select' }),
                mistralai: Object.freeze({ secret: 'MISTRALAI', model: 'model_mistralai_select' }),
                minimax: Object.freeze({ secret: 'MINIMAX', model: 'model_minimax_select' }),
                moonshot: Object.freeze({ secret: 'MOONSHOT', model: 'model_moonshot_select' }),
                nanogpt: Object.freeze({ secret: 'NANOGPT', model: 'model_nanogpt_select' }),
                openrouter: Object.freeze({ secret: 'OPENROUTER', model: 'model_openrouter_select' }),
                perplexity: Object.freeze({ secret: 'PERPLEXITY', model: 'model_perplexity_select' }),
                siliconflow: Object.freeze({ secret: 'SILICONFLOW', model: 'model_siliconflow_select' }),
                xai: Object.freeze({ secret: 'XAI', model: 'model_xai_select' }),
                zai: Object.freeze({ secret: 'ZAI', model: 'model_zai_select' }),
            }),
            /**
             * Text Completion types: SECRET_KEYS member (null: no key field) and the model control id
             * (null: the server's loaded model, shown from SillyTavern's status). `keyOptional`: local
             * servers, where a key is optional; online services need one. `address`: a `SERVER_INPUTS`
             * type (`/api-url`).
             */
            textTypes: Object.freeze({
                ooba: Object.freeze({ secret: 'OOBA', model: 'custom_model_textgenerationwebui', keyOptional: true, address: true }),
                vllm: Object.freeze({ secret: 'VLLM', model: 'vllm_model', keyOptional: true, address: true }),
                aphrodite: Object.freeze({ secret: 'APHRODITE', model: 'aphrodite_model', keyOptional: true, address: true }),
                tabby: Object.freeze({ secret: 'TABBY', model: 'tabby_model', keyOptional: true, address: true }),
                koboldcpp: Object.freeze({ secret: 'KOBOLDCPP', model: null, keyOptional: true, address: true }),
                llamacpp: Object.freeze({ secret: 'LLAMACPP', model: 'llamacpp_model', keyOptional: true, address: true }),
                ollama: Object.freeze({ secret: null, model: 'ollama_model', address: true }),
                huggingface: Object.freeze({ secret: 'HUGGINGFACE', model: null, keyOptional: true, address: true }),
                generic: Object.freeze({ secret: 'GENERIC', model: 'generic_model_textgenerationwebui', keyOptional: true, address: true }),
                mancer: Object.freeze({ secret: 'MANCER', model: 'mancer_model' }),
                togetherai: Object.freeze({ secret: 'TOGETHERAI', model: 'model_togetherai_select' }),
                infermaticai: Object.freeze({ secret: 'INFERMATICAI', model: 'model_infermaticai_select' }),
                dreamgen: Object.freeze({ secret: 'DREAMGEN', model: 'model_dreamgen_select' }),
                openrouter: Object.freeze({ secret: 'OPENROUTER', model: 'openrouter_model' }),
                featherless: Object.freeze({ secret: 'FEATHERLESS', model: 'featherless_model' }),
            }),
            /** secrets.js export: (key, value) → the new key's id, or null on failure. An empty value DELETES the key. */
            writeSecret: 'writeSecret',
            /**
             * Slash command callbacks, called directly (SlashCommandParser.commands[name].callback(args, value)).
             * `api` (value: a CONNECT_API_MAP name; presses SillyTavern's Connect when anything changed),
             * `api-url` (args `api` = a Text Completion type or `custom`, `connect: 'false'`, `quiet`;
             * returns '' when it refused), `model` (args `quiet`; value = an option value; returns the
             * selected value; falls back to a text, then a fuzzy match, so the bridge checks for an exact
             * value first). Verified in 1.19.1 (`slash-commands.js`), `model` also in a live page.
             */
            commands: Object.freeze({ api: 'api', apiUrl: 'api-url', model: 'model' }),
            /**
             * New in 1.20: chatCompletionSettings' `state`.`active` is there once a Custom profile or provider was picked.
             * Its `credential` (`{ mode, key?, id? }`) then names the one key a request takes, and a changed address takes
             * it away. openai.js `bind` (key, id) ties another one to the current address; before one goes to an http://
             * address it asks in a pop-up, and it changes nothing when the answer is no. Read in 1.20.1's openai.js,
             * custom-providers.js and src/custom-auth.js. Keys captured from an older profile are SillyTavern's Custom ones.
             */
            tiedKey: Object.freeze({
                modulePath: '/scripts/openai.js',
                bind: 'bindCustomCredential',
                state: 'custom_provider_state',
                active: 'active',
                credential: 'credential',
                key: 'key',
                id: 'id',
            }),
            /**
             * getContext(): SillyTavern's raw generation ({ prompt, responseLength }) for both Chat and
             * Text Completion; resolves to the reply text or throws. Test Message uses it.
             */
            generateRaw: 'generateRaw',
            /** What it throws when the model answered without any text (script.js). */
            emptyAnswer: 'No message generated',
            /** getContext(): name → { selected (main_api), source?, type?, button? } (`setupConnectAPIMap`). */
            connectApiMap: 'CONNECT_API_MAP',
            connectMapSelected: 'selected',
            connectMapSource: 'source',
            connectMapType: 'type',
            /** api-url's `api` value for Chat Completion's Custom. */
            customApiUrlTarget: 'custom',
            /** A free-text model field counts as typed after this (SillyTavern's handlers save it). */
            modelInputEvent: 'input',
            /**
             * Connection Manager (built-in extension). Its slash commands exist only while it is
             * enabled, so `profile` being registered means profiles are available.
             */
            profiles: Object.freeze({
                command: 'profile',
                settings: 'connectionManager',
                list: 'profiles',
                selected: 'selectedProfile',
                id: 'id',
                name: 'name',
                /**
                 * Commands (Connection Manager's `index.js`, 1.19.1). `profile` (value: a name; `<None>`
                 * clears; an unknown name falls back to a FUZZY match, so the bridge passes only exact
                 * names; arg `await` waits for the profile and up to 2 s for a connection; returns the
                 * name, '' when not found), `profile-create` (value: the name; no popup; every field;
                 * selects it; returns the sanitized name, '' when empty, taken or `<None>`),
                 * `profile-update` (overwrites the selected profile; '' when none is selected).
                 */
                create: 'profile-create',
                update: 'profile-update',
                /** Value `/profile` takes for "no profile", and the name no profile may have. */
                none: '<None>',
                /**
                 * The suggested name for a new profile, as `createConnectionProfile` builds it: these
                 * commands called with no value only read the current setting ("{api} {model} - {preset}").
                 */
                suggestionCommands: Object.freeze(['api', 'model', 'preset']),
                /** SillyTavern's profile dropdown; rebuilt as `renderConnectionProfiles` does after a rename or delete. */
                dropdown: '#connection_profiles',
                /** Global HTML sanitizer SillyTavern runs on a profile name (rename repeats it). */
                sanitizer: 'DOMPurify',
                /** Event keys (context.event_types) a rename or delete emits, as SillyTavern's own buttons do. */
                updatedEvent: 'CONNECTION_PROFILE_UPDATED',
                deletedEvent: 'CONNECTION_PROFILE_DELETED',
                loadedEvent: 'CONNECTION_PROFILE_LOADED',
            }),
            /** Event keys after which the connection state may have changed (SETTINGS_UPDATED: after every settings save). */
            events: Object.freeze([
                'MAIN_API_CHANGED',
                'CHATCOMPLETION_SOURCE_CHANGED',
                'CHATCOMPLETION_MODEL_CHANGED',
                'ONLINE_STATUS_CHANGED',
                'SECRET_WRITTEN',
                'SECRET_DELETED',
                'SECRET_ROTATED',
                'SECRET_EDITED',
                'CONNECTION_PROFILE_LOADED',
                'CONNECTION_PROFILE_CREATED',
                'CONNECTION_PROFILE_UPDATED',
                'CONNECTION_PROFILE_DELETED',
                'SETTINGS_UPDATED',
            ]),
        }),

        /** selectCharacterById option: false opens the chat without the character editor panel. */
        selectOptions: Object.freeze({ switchMenu: false }),

        /** DOM nodes the bridge reads. */
        dom: Object.freeze({
            /** The message list; its scroll position settles once a chat is fully drawn. */
            chat: '#chat',
            /** Main chat input; send reads its value directly (`sendTextareaMessage`). */
            sendTextarea: '#send_textarea',
            /**
             * SillyTavern's welcome popup (asks for the user's name) while it is open. Shown on a first
             * run (`firstRun` in settings) before SillyTavern finishes starting: `doOnboarding()` moves
             * `#onboarding_template .onboarding` into an open `dialog.popup`. Verified in 1.19.1
             * (script.js getSettings / doOnboarding, live DOM).
             */
            welcomePopup: 'dialog.popup[open] .onboarding',
            /** Send button; its click handler runs SillyTavern's sendTextareaMessage(). */
            sendButton: '#send_but',
            /** Main column; the app's scroll-to-newest button is added in here. */
            sheld: '#sheld',
            /** SillyTavern's chat background; it sets an inline background-image when one is chosen. */
            background: '#bg1',
            /**
             * SillyTavern's default background (`background_settings` in `scripts/backgrounds.js`):
             * a transparent image, so the chat shows no picture. Counts as no background.
             */
            transparentBackgroundFile: '__transparent.png',
        }),

        /**
         * Programmatic text counts as typing after this event (bubbling): SillyTavern's own
         * listener resizes the input and saves the draft. SillyTavern fills the input the same
         * way itself (impersonate, restoring a draft). Verified against 1.19.0.
         */
        inputEvent: 'input',

        /** Body class that turns on clean-theme.css. */
        cleanClass: 'tt-clean',

        // The selectors clean-theme.css uses are listed in that stylesheet's header.
    });
})();
