package com.tiffles.travelingtavern.domain.model.presets

/** The largest preset file the app takes. */
const val MAX_PRESET_BYTES = 10L * 1024 * 1024

/** A preset the user picked, read and checked: its [content] as it is in the file, called [fileName]. */
class PresetFile(val fileName: String, val content: ByteArray, val rules: PresetRules) {
    override fun toString() = "PresetFile(${content.size} bytes, $rules)"
}

/** What reading a picked file came to. */
sealed interface PresetFileResult {
    data class Read(val file: PresetFile) : PresetFileResult
    data class Failed(val failure: PresetImportFailure) : PresetFileResult
}

/** What adding a preset came to. */
sealed interface PresetAdd {
    /** It is there, under the [name] SillyTavern saved, and not in use yet. */
    data class Added(val name: String) : PresetAdd {
        override fun toString() = "Added"
    }

    data class Failed(val failure: PresetImportFailure) : PresetAdd

    /** The session lease refused it, and says why itself. */
    data object Refused : PresetAdd
}

/** Why a preset wasn't imported. Nothing was added, except perhaps with [MaybeAdded]. */
enum class PresetImportFailure {
    NotAPreset,
    ForTextCompletion,
    IsCharacter,

    /** Larger than [MAX_PRESET_BYTES]. */
    TooBig,

    /** The phone couldn't open or finish reading the file. */
    Unreadable,

    /** Something is being written; SillyTavern adds nothing meanwhile. */
    Generating,

    /** SillyTavern said no, or it couldn't be made safe to save. */
    NotAdded,

    /** No answer, and there is no new preset. */
    NothingAdded,

    /** No answer, and it can't be told whether it was added. */
    MaybeAdded
}
