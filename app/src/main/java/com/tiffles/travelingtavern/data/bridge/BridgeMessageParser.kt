package com.tiffles.travelingtavern.data.bridge

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Parses the JSON strings `bridge.js` posts: `{ "v": 1, "type": "...", ... }`.
 * Never throws — anything that isn't a valid message comes back as null.
 */
object BridgeMessageParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String): BridgeMessage? {
        val obj = try {
            json.parseToJsonElement(raw).jsonObject
        } catch (_: SerializationException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }
        // Every message carries a version; a missing one means it isn't ours.
        if ((obj["v"] as? JsonPrimitive)?.intOrNull == null) return null
        val type = (obj["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return when (type) {
            "ready" -> BridgeMessage.Ready
            "setupNeeded" -> BridgeMessage.SetupNeeded
            "chatSaved" -> BridgeMessage.ChatSaved
            "serviceRequest" -> decode(obj, BridgeMessage.ServiceRequest.serializer())
            "characters" -> decode(obj, BridgeMessage.Characters.serializer())
            "recentChats" -> decode(obj, BridgeMessage.RecentChats.serializer())
            "chatChanged" -> decode(obj, BridgeMessage.ChatChanged.serializer())
            "chatOpened" -> decode(obj, BridgeMessage.ChatOpened.serializer())
            "lorebooks" -> decode(obj, BridgeMessage.Lorebooks.serializer())
            "lorebookEntries" -> decode(obj, BridgeMessage.LorebookEntries.serializer())
            "lorebookResult" -> decode(obj, BridgeMessage.LorebookResult.serializer())
            "lorebookAdding" -> decode(obj, BridgeMessage.LorebookAdding.serializer())
            "chatLorebook" -> decode(obj, BridgeMessage.ChatLorebook.serializer())
            "deletableLorebook" -> decode(obj, BridgeMessage.DeletableLorebook.serializer())
            "personas" -> decode(obj, BridgeMessage.Personas.serializer())
            "personaResult" -> decode(obj, BridgeMessage.PersonaResult.serializer())
            "characterResult" -> decode(obj, BridgeMessage.CharacterResult.serializer())
            "characterCard" -> decode(obj, BridgeMessage.CharacterCard.serializer())
            "characterDraft" -> decode(obj, BridgeMessage.CharacterDraft.serializer())
            "importResult" -> decode(obj, BridgeMessage.ImportResult.serializer())
            "newChatResult" -> decode(obj, BridgeMessage.NewChatResult.serializer())
            "mindRead" -> decode(obj, BridgeMessage.MindRead.serializer())
            "mindReadResult" -> decode(obj, BridgeMessage.MindReadResult.serializer())
            "appPrompts" -> decode(obj, BridgeMessage.AppPrompts.serializer())
            "voiceSettings" -> decode(obj, BridgeMessage.VoiceSettings.serializer())
            "voiceSettingsResult" -> decode(obj, BridgeMessage.VoiceSettingsResult.serializer())
            "voiceConnectResult" -> decode(obj, BridgeMessage.VoiceConnectResult.serializer())
            "voiceList" -> decode(obj, BridgeMessage.VoiceList.serializer())
            "voiceModels" -> decode(obj, BridgeMessage.VoiceModels.serializer())
            "voiceSample" -> decode(obj, BridgeMessage.VoiceSample.serializer())
            "voiceMake" -> decode(obj, BridgeMessage.VoiceMake.serializer())
            "voiceNoteResult" -> decode(obj, BridgeMessage.VoiceNoteResult.serializer())
            "voiceTextResult" -> decode(obj, BridgeMessage.VoiceTextResult.serializer())
            "voiceNoteTapped" -> decode(obj, BridgeMessage.VoiceNoteTapped.serializer())
                ?.takeIf { it.action in BridgeMessage.VoiceNoteTapped.ACTIONS }
            "voiceSetUpTapped" -> decode(obj, BridgeMessage.VoiceSetUpTapped.serializer())
                ?.takeIf { it.action in BridgeMessage.VoiceSetUpTapped.ACTIONS }
            "voiceFixResult" -> decode(obj, BridgeMessage.VoiceFixResult.serializer())
            "voiceCancel" -> decode(obj, BridgeMessage.VoiceCancel.serializer())
            "appPromptResult" -> decode(obj, BridgeMessage.AppPromptResult.serializer())
            "realTime" -> decode(obj, BridgeMessage.RealTime.serializer())
            "realTimeResult" -> decode(obj, BridgeMessage.RealTimeResult.serializer())
            "characterIds" -> decode(obj, BridgeMessage.CharacterIds.serializer())
            "tokenCount" -> decode(obj, BridgeMessage.TokenCount.serializer())
            "generationState" -> decode(obj, BridgeMessage.GenerationState.serializer())
            "editState" -> decode(obj, BridgeMessage.EditState.serializer())
            "pageStuck" -> decode(obj, BridgeMessage.PageStuck.serializer())
            "messageTapped" -> decode(obj, BridgeMessage.MessageTapped.serializer())
            "latestActionTapped" -> decode(obj, BridgeMessage.LatestActionTapped.serializer())
                ?.takeIf { it.action in BridgeMessage.LatestActionTapped.ACTIONS }
            "chatResult" -> decode(obj, BridgeMessage.ChatResult.serializer())
            "impersonateReady" -> decode(obj, BridgeMessage.ImpersonateReady.serializer())
            "sendState" -> decode(obj, BridgeMessage.SendState.serializer())
            "error" -> decode(obj, BridgeMessage.Error.serializer())
            "leaseState" -> decode(obj, BridgeMessage.LeaseState.serializer())
            "leaseInfo" -> decode(obj, BridgeMessage.LeaseInfo.serializer())
            "leaseNotice" -> decode(obj, BridgeMessage.LeaseNotice.serializer())
            "connectResult" -> decode(obj, BridgeMessage.ConnectResult.serializer())
            "extensionResult" -> decode(obj, BridgeMessage.ExtensionResult.serializer())
            "presets" -> decode(obj, BridgeMessage.Presets.serializer())
            "presetResult" -> decode(obj, BridgeMessage.PresetResult.serializer())
            "presetAdding" -> decode(obj, BridgeMessage.PresetAdding.serializer())
            "presetRules" -> decode(obj, BridgeMessage.PresetRules.serializer())
            "presetNames" -> decode(obj, BridgeMessage.PresetNames.serializer())
            "apiConnection" -> decode(obj, BridgeMessage.ApiConnection.serializer())
            "apiConnectResult" -> decode(obj, BridgeMessage.ApiConnectResult.serializer())
            "apiResult" -> decode(obj, BridgeMessage.ApiResult.serializer())
            "apiModels" -> decode(obj, BridgeMessage.ApiModels.serializer())
            "memoryPreview" -> decode(obj, BridgeMessage.MemoryPreview.serializer())
            "summaryPreview" -> decode(obj, BridgeMessage.SummaryPreview.serializer())
            "memoryPreviewClosed" -> decode(obj, BridgeMessage.MemoryPreviewClosed.serializer())
            "memoryPreviewResult" -> decode(obj, BridgeMessage.MemoryPreviewResult.serializer())
            "memoryQuestion" -> decode(obj, BridgeMessage.MemoryQuestion.serializer())
            "memoryQuestionClosed" -> decode(obj, BridgeMessage.MemoryQuestionClosed.serializer())
            "memoryQuestionResult" -> decode(obj, BridgeMessage.MemoryQuestionResult.serializer())
            "memoryJobs" -> decode(obj, BridgeMessage.MemoryJobs.serializer())
            "memoryJobResult" -> decode(obj, BridgeMessage.MemoryJobResult.serializer())
            "memoryCommandOver" -> decode(obj, BridgeMessage.MemoryCommandOver.serializer())
            "memoryBooksState" -> decode(obj, BridgeMessage.MemoryBooksState.serializer())
            "memoryBookChanged" -> decode(obj, BridgeMessage.MemoryBookChanged.serializer())
            "memoryBook" -> decode(obj, BridgeMessage.MemoryBook.serializer())
            "windowLeftOpen" -> BridgeMessage.WindowLeftOpen
            "popupWaiting" -> decode(obj, BridgeMessage.PopupWaiting.serializer())
            "summarySources" -> decode(obj, BridgeMessage.SummarySources.serializer())
            "summaryStarted" -> decode(obj, BridgeMessage.SummaryStarted.serializer())
            "summaryFailed" -> decode(obj, BridgeMessage.SummaryFailed.serializer())
            "messagePicked" -> decode(obj, BridgeMessage.MessagePicked.serializer())
            "chatDisplay" -> decode(obj, BridgeMessage.ChatDisplay.serializer())
            "memoryBooksSettings" -> decode(obj, BridgeMessage.MemoryBooksSettings.serializer())
            "memoryPrompts" -> decode(obj, BridgeMessage.MemoryPrompts.serializer())
            "sidePrompts" -> decode(obj, BridgeMessage.SidePrompts.serializer())
            "reloadable" -> decode(obj, BridgeMessage.Reloadable.serializer())
            "reloadWaiting" -> decode(obj, BridgeMessage.ReloadWaiting.serializer())
            "pictureSettings" -> decode(obj, BridgeMessage.PictureSettings.serializer())
            "pictureSettingsResult" -> decode(obj, BridgeMessage.PictureSettingsResult.serializer())
            "pictureModels" -> decode(obj, BridgeMessage.PictureModels.serializer())
            "pictureResult" -> decode(obj, BridgeMessage.PictureResult.serializer())
            "pictureState" -> decode(obj, BridgeMessage.PictureState.serializer())
            "ownPicture" -> decode(obj, BridgeMessage.OwnPicture.serializer())
            "pictureStopped" -> BridgeMessage.PictureStopped
            "pictureRefused" -> decode(obj, BridgeMessage.PictureRefused.serializer())
            "pictureDescribe" -> decode(obj, BridgeMessage.PictureDescribe.serializer())
            "pictureChange" -> decode(obj, BridgeMessage.PictureChange.serializer())
            "pictureSetUp" -> decode(obj, BridgeMessage.PictureSetUp.serializer())
            "pictureOpened" -> decode(obj, BridgeMessage.PictureOpened.serializer())
            "pictureDeleted" -> decode(obj, BridgeMessage.PictureDeleted.serializer())
            "gallery" -> decode(obj, BridgeMessage.Gallery.serializer())
            "galleryDeleted" -> decode(obj, BridgeMessage.GalleryDeleted.serializer())
            "expressions" -> decode(obj, BridgeMessage.Expressions.serializer())
            "expressionResult" -> decode(obj, BridgeMessage.ExpressionResult.serializer())
            "emotion" -> decode(obj, BridgeMessage.Emotion.serializer())
            "chatPlace" -> decode(obj, BridgeMessage.ChatPlace.serializer())
            "visualNovelRest" -> decode(obj, BridgeMessage.VisualNovelRest.serializer())
            "emotionsReady" -> BridgeMessage.EmotionsReady
            "emotionsPrepared" -> decode(obj, BridgeMessage.EmotionsPrepared.serializer())
            else -> BridgeMessage.Unknown(type)
        }
    }

    private fun <T : BridgeMessage> decode(obj: JsonObject, strategy: DeserializationStrategy<T>): T? =
        try {
            json.decodeFromJsonElement(strategy, obj)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}
