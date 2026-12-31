package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.MemoryBooksProfileDto
import com.tiffles.travelingtavern.data.bridge.MemoryPromptDto
import com.tiffles.travelingtavern.data.bridge.SidePromptDto
import com.tiffles.travelingtavern.domain.model.memorybooks.AutoMemoryCount
import com.tiffles.travelingtavern.domain.model.memorybooks.HideAfterMemory
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksLimits
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettings
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileLock
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptRuns
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** Memory Books' values the app reads and writes (its own names; checked with Memory Books 9.4.0 and 9.6.1). */
internal object MemoryBooksValues {
    const val SAME_AS_SILLYTAVERN = "current_st"
    const val CUSTOM = "custom"
    const val OWN_KEY = "full-manual"
    const val COUNT_MESSAGES = "messages"
    const val COUNT_TOKENS = "tokens"
    const val HIDE_NONE = "none"
    const val HIDE_ALL = "all"
    const val HIDE_LAST = "last"
}

/** Types the page's `memoryBooksSettings` answer; a value of the wrong type or out of Memory Books' limits reads as null. */
internal fun BridgeMessage.MemoryBooksSettings.toDomain(): MemoryBooksSetup {
    val providers = providers.map { ProfileConnection.Provider(id = it.api, name = it.name) }
    return MemoryBooksSetup(
        settings = settingsOf(settings, writable = checked),
        profiles = profiles.map { it.toDomain(providers) },
        defaultIndex = defaultProfile,
        providers = providers
    )
}

private fun settingsOf(raw: JsonObject, writable: Boolean) = MemoryBooksSettings(
    writable = writable,
    reviewMemories = raw.flag("reviewMemories"),
    autoMemories = raw.flag("autoMemories"),
    // Memory Books counts messages unless the mode is "tokens" (a missing or unknown mode too).
    autoCount = if (raw.text("autoCount") == MemoryBooksValues.COUNT_TOKENS) AutoMemoryCount.Tokens else AutoMemoryCount.Messages,
    autoMessages = raw.number("autoMessages", MemoryBooksLimits.AUTO_MESSAGES),
    autoTokens = raw.number("autoTokens", MemoryBooksLimits.AUTO_TOKENS),
    reviewSummaries = raw.flag("reviewSummaries"),
    hide = when (raw.text("hide")) {
        MemoryBooksValues.HIDE_NONE -> HideAfterMemory.Nothing
        MemoryBooksValues.HIDE_ALL -> HideAfterMemory.UpToLastMemory
        MemoryBooksValues.HIDE_LAST -> HideAfterMemory.LastMemoryOnly
        else -> null
    },
    keepVisible = raw.number("keepVisible", MemoryBooksLimits.KEEP_VISIBLE),
    earlierMemories = raw.number("earlierMemories", MemoryBooksLimits.EARLIER_MEMORIES),
    maxLength = raw.number("maxLength", MemoryBooksLimits.MAX_LENGTH),
    suggestSummaries = raw.flag("suggestSummaries"),
    rollBack = raw.flag("rollBack")
)

private fun JsonObject.primitive(name: String): JsonPrimitive? = this[name] as? JsonPrimitive

private fun JsonObject.flag(name: String): Boolean? = primitive(name)?.takeUnless { it.isString }?.booleanOrNull

private fun JsonObject.text(name: String): String? = primitive(name)?.takeIf { it.isString }?.contentOrNull

private fun JsonObject.number(name: String, limits: IntRange): Int? =
    primitive(name)?.takeUnless { it.isString }?.intOrNull?.takeIf { it in limits }

private fun MemoryBooksProfileDto.toDomain(providers: List<ProfileConnection.Provider>) = MemoryBooksProfile(
    index = index,
    key = key,
    name = name,
    connection = connectionOf(api, providers),
    model = model,
    temperature = temperature?.takeIf { it in MemoryBooksLimits.TEMPERATURE },
    prompt = prompt,
    builtin = builtin,
    oldCustomPrompt = legacyPrompt,
    lock = when (readOnly) {
        null -> null
        "ownKey" -> ProfileLock.OwnKey
        "boundConnection" -> ProfileLock.BoundConnection
        else -> ProfileLock.Unknown
    }
)

private fun connectionOf(api: String, providers: List<ProfileConnection.Provider>): ProfileConnection = when (api) {
    MemoryBooksValues.SAME_AS_SILLYTAVERN -> ProfileConnection.SameAsSillyTavern
    MemoryBooksValues.CUSTOM -> ProfileConnection.Custom
    MemoryBooksValues.OWN_KEY -> ProfileConnection.OwnKey
    else -> providers.firstOrNull { it.id == api } ?: ProfileConnection.Unknown
}

internal fun MemoryPromptDto.toDomain() = MemoryPrompt(key = key, name = name, text = text, builtin = builtin, usedBy = usedBy)

internal fun SidePromptDto.toDomain() = SidePrompt(
    key = key,
    name = name,
    enabled = enabled,
    prompt = prompt,
    responseFormat = responseFormat,
    runs = runs?.let { SidePromptRuns(afterMemory = it.afterMemory, everyMessages = it.interval?.takeIf { n -> n >= 1 }, byHand = it.manual) }
        ?: SidePromptRuns(),
    assistance = special,
    builtin = builtin
)

/** The page's name for the changed setting and its value. */
internal fun MemoryBooksSettingChange.toPage(): Pair<String, JsonPrimitive> = when (this) {
    is MemoryBooksSettingChange.ReviewMemories -> "reviewMemories" to JsonPrimitive(on)
    is MemoryBooksSettingChange.AutoMemories -> "autoMemories" to JsonPrimitive(on)
    is MemoryBooksSettingChange.Count -> "autoCount" to JsonPrimitive(
        if (count == AutoMemoryCount.Tokens) MemoryBooksValues.COUNT_TOKENS else MemoryBooksValues.COUNT_MESSAGES
    )
    is MemoryBooksSettingChange.AutoMessages -> "autoMessages" to JsonPrimitive(messages)
    is MemoryBooksSettingChange.AutoTokens -> "autoTokens" to JsonPrimitive(tokens)
    is MemoryBooksSettingChange.ReviewSummaries -> "reviewSummaries" to JsonPrimitive(on)
    is MemoryBooksSettingChange.SuggestSummaries -> "suggestSummaries" to JsonPrimitive(on)
    is MemoryBooksSettingChange.RollBack -> "rollBack" to JsonPrimitive(on)
    is MemoryBooksSettingChange.Hide -> "hide" to JsonPrimitive(
        when (hide) {
            HideAfterMemory.Nothing -> MemoryBooksValues.HIDE_NONE
            HideAfterMemory.UpToLastMemory -> MemoryBooksValues.HIDE_ALL
            HideAfterMemory.LastMemoryOnly -> MemoryBooksValues.HIDE_LAST
        }
    )
    is MemoryBooksSettingChange.KeepVisible -> "keepVisible" to JsonPrimitive(messages)
    is MemoryBooksSettingChange.EarlierMemories -> "earlierMemories" to JsonPrimitive(count)
    is MemoryBooksSettingChange.MaxLength -> "maxLength" to JsonPrimitive(tokens)
}

/** The fields the page saves, by its names; null fields are left out (unchanged). An unknown or own-key connection is never sent. */
internal fun ProfileFields.toPage(): JsonObject = buildJsonObject {
    name?.let { put("name", it) }
    when (val c = connection) {
        ProfileConnection.SameAsSillyTavern -> put("api", MemoryBooksValues.SAME_AS_SILLYTAVERN)
        ProfileConnection.Custom -> put("api", MemoryBooksValues.CUSTOM)
        is ProfileConnection.Provider -> put("api", c.id)
        ProfileConnection.OwnKey, ProfileConnection.Unknown, null -> Unit
    }
    model?.let { put("model", it) }
    temperature?.let { put("temperature", it) }
    prompt?.let { put("prompt", it) }
}
