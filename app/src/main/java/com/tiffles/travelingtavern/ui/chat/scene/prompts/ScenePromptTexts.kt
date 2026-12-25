package com.tiffles.travelingtavern.ui.chat.scene.prompts

import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompt
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind

/** The prompt's name, the same as its row in the Scene sheet. */
@StringRes
internal fun ScenePromptKind.nameRes(): Int = when (this) {
    ScenePromptKind.MindRead -> R.string.scene_mind_read
    ScenePromptKind.StirThingsUp -> R.string.scene_stir
    ScenePromptKind.TheirSide -> R.string.scene_side
}

internal fun previewScenePrompts() = listOf(
    ScenePrompt(
        ScenePromptKind.MindRead,
        text = "In {{char}}'s reply, show what {{char}} is secretly thinking.\n\nWrite it like this:\n> 💭 the thought",
        original = "In {{char}}'s reply, show what {{char}} is secretly thinking.",
        howOften = HowOften.EveryOther
    ),
    ScenePrompt(ScenePromptKind.StirThingsUp, text = "A storm breaks.", original = "Something unexpected happens.", isEdited = true),
    ScenePrompt(ScenePromptKind.TheirSide, text = "Retell the last scene.", original = "Retell the last scene.")
)
