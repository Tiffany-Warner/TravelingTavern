package com.tiffles.travelingtavern.domain.model.memorybooks

/** Where a Memory Books profile sends its memory requests. */
sealed interface ProfileConnection {
    /** SillyTavern's own connection and model (Memory Books' "Current SillyTavern Settings"). */
    data object SameAsSillyTavern : ProfileConnection

    /** A Custom OpenAI-compatible connection: SillyTavern's active Custom connection. */
    data object Custom : ProfileConnection

    /** One of Memory Books' named providers: [id] is its own value, [name] what it shows. */
    data class Provider(val id: String, val name: String) : ProfileConnection

    /** Full Manual Configuration: its own address and API key. The app never reads either. */
    data object OwnKey : ProfileConnection

    /** A connection this app doesn't know (a newer Memory Books). */
    data object Unknown : ProfileConnection
}

/** Why a profile opens read-only ("Edit in full SillyTavern"). */
enum class ProfileLock {
    /** Full Manual Configuration: it holds its own address and API key. */
    OwnKey,

    /** A Custom connection tied to one of SillyTavern's connection profiles. */
    BoundConnection,

    /** Something the app can't read safely (no key or name, or an unknown connection). */
    Unknown
}

/** A profile as the app finds it in Memory Books' list: its [index] there and its [key]. */
data class ProfileRef(val index: Int, val key: String)

/**
 * One Memory Books profile. [prompt]: its summary prompt's key (empty: Memory Books' default).
 * [builtin]: the "Current SillyTavern Settings" profile, whose name and connection Memory Books
 * keeps as they are. [oldCustomPrompt]: an old custom prompt text that wins over [prompt]; the
 * prompt is then read-only. [lock]: why it can't be edited here, null when it can.
 */
data class MemoryBooksProfile(
    val index: Int,
    val key: String,
    val name: String,
    val connection: ProfileConnection,
    val model: String?,
    val temperature: Double?,
    val prompt: String?,
    val builtin: Boolean,
    val oldCustomPrompt: Boolean,
    val lock: ProfileLock?
) {
    val ref: ProfileRef get() = ProfileRef(index, key)
}

/**
 * The fields of a profile the app shows; a null field is left as it is. [model] blank removes
 * the model (Memory Books then uses the connection's own).
 */
data class ProfileFields(
    val name: String? = null,
    val connection: ProfileConnection? = null,
    val model: String? = null,
    val temperature: Double? = null,
    val prompt: String? = null
)

/** One of Memory Books' summary prompts: its [key] (what a profile stores) and its [name]. */
data class MemoryPrompt(val key: String, val name: String)

/** A new profile Memory Books now holds at [index], with everything read again in [setup]. */
data class CreatedProfile(val setup: MemoryBooksSetup, val index: Int)

/** Memory Books' own rules for its profiles, as its profile manager applies them. */
object ProfileRules {
    /** A new profile's name (saved in SillyTavern), before [newName] makes it unique. */
    const val NEW_NAME = "New profile"

    private val FORBIDDEN_IN_NAME = Regex("""[<>:"/\\|?*]""")

    /** A duplicate's name, before [newName] makes it unique. */
    fun copyName(name: String): String = "$name (copy)"

    /** The built-in profile and the last profile can't be deleted. */
    fun canDelete(profile: MemoryBooksProfile, profiles: List<MemoryBooksProfile>): Boolean =
        !profile.builtin && profiles.size > 1

    /**
     * [name] as Memory Books names a new profile: characters it doesn't allow dropped, then " (1)",
     * " (2)" … while another profile has that name. Blank stays blank (the editor asks for a name).
     */
    fun newName(name: String, profiles: List<MemoryBooksProfile>): String {
        val base = name.replace(FORBIDDEN_IN_NAME, "").trim()
        if (base.isEmpty()) return base
        val taken = profiles.map { it.name }.toSet()
        if (base !in taken) return base
        return generateSequence(1) { it + 1 }.map { "$base ($it)" }.first { it !in taken }
    }
}
