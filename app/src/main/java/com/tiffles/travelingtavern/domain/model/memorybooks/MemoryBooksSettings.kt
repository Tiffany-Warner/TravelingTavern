package com.tiffles.travelingtavern.domain.model.memorybooks

/** What Memory Books hides from the AI after it saves a memory. */
enum class HideAfterMemory { Nothing, UpToLastMemory, LastMemoryOnly }

/** What Make memories automatically counts before it makes the next memory. */
enum class AutoMemoryCount { Messages, Tokens }

/**
 * The Memory Books settings the phone shows. A null value: Memory Books holds something the app
 * can't read as the type and limits it expects, so that row is shown off ("Set in full
 * SillyTavern"). [writable]: the installed Memory Books is a version the app was checked with;
 * otherwise every row is read-only. [suggestSummaries]: it asks once there are enough memories for an Arc.
 * [rollBack]: it deletes memories along with their messages.
 */
data class MemoryBooksSettings(
    val writable: Boolean,
    val reviewMemories: Boolean?,
    val autoMemories: Boolean?,
    val autoCount: AutoMemoryCount?,
    val autoMessages: Int?,
    val autoTokens: Int?,
    val reviewSummaries: Boolean?,
    val hide: HideAfterMemory?,
    val keepVisible: Int?,
    val earlierMemories: Int?,
    val maxLength: Int?,
    val suggestSummaries: Boolean?,
    val rollBack: Boolean?
)

/** Memory Books' own limits (its settings panel's). A max length of 0 means SillyTavern's own setting. */
object MemoryBooksLimits {
    val AUTO_MESSAGES = 5..200
    val AUTO_TOKENS = 1..1_000_000
    val KEEP_VISIBLE = 0..50
    val EARLIER_MEMORIES = 0..7
    val MAX_LENGTH = 0..Int.MAX_VALUE
    val TEMPERATURE = 0.0..2.0
}

/** One change to a phone setting; each is saved on its own, at once. */
sealed interface MemoryBooksSettingChange {
    data class ReviewMemories(val on: Boolean) : MemoryBooksSettingChange
    data class AutoMemories(val on: Boolean) : MemoryBooksSettingChange
    data class Count(val count: AutoMemoryCount) : MemoryBooksSettingChange
    data class AutoMessages(val messages: Int) : MemoryBooksSettingChange
    data class AutoTokens(val tokens: Int) : MemoryBooksSettingChange
    data class ReviewSummaries(val on: Boolean) : MemoryBooksSettingChange
    data class SuggestSummaries(val on: Boolean) : MemoryBooksSettingChange
    data class RollBack(val on: Boolean) : MemoryBooksSettingChange
    data class Hide(val hide: HideAfterMemory) : MemoryBooksSettingChange
    data class KeepVisible(val messages: Int) : MemoryBooksSettingChange
    data class EarlierMemories(val count: Int) : MemoryBooksSettingChange
    data class MaxLength(val tokens: Int) : MemoryBooksSettingChange
}

/** Everything the Memory Books screens show: the settings, the profiles and which one is the default. */
data class MemoryBooksSetup(
    val settings: MemoryBooksSettings,
    val profiles: List<MemoryBooksProfile>,
    val defaultIndex: Int,
    val providers: List<ProfileConnection.Provider>
) {
    /** The default profile; the first one when the default's index is out of range, as Memory Books reads it. */
    val defaultProfile: MemoryBooksProfile?
        get() = profiles.firstOrNull { it.index == defaultIndex } ?: profiles.firstOrNull()

    fun isDefault(profile: MemoryBooksProfile): Boolean = defaultProfile?.index == profile.index
}
