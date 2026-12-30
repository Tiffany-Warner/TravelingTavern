package com.tiffles.travelingtavern.ui.chat.prompts

import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.chats.HowOften

/** The prompt's name, the same as its row in the Scene or Real time sheet or on its page in Settings, where it has one. */
@StringRes
internal fun AppPromptKind.nameRes(): Int = when (this) {
    AppPromptKind.MindRead -> R.string.scene_mind_read
    AppPromptKind.StirThingsUp -> R.string.scene_stir
    AppPromptKind.TheirSide -> R.string.scene_side
    AppPromptKind.WriteForMe -> R.string.chat_write_for_me
    AppPromptKind.KnowsTheTime -> R.string.real_time_on
    AppPromptKind.TimeAway -> R.string.time_prompt_away
    AppPromptKind.VoiceNote -> R.string.voice_note_prompt
    AppPromptKind.Tone -> R.string.voice_tone_prompt
    AppPromptKind.Selfie -> R.string.picture_prompt_selfie
    AppPromptKind.ScenePicture -> R.string.picture_prompt_scene
    AppPromptKind.Moment -> R.string.picture_prompt_moment
}

internal fun previewAppPrompts(set: AppPromptSet = AppPromptSet.Scene) = allPreviewPrompts().filter { it.kind.set == set }

private fun allPreviewPrompts() = listOf(
    AppPrompt(
        AppPromptKind.MindRead,
        text = "In {{char}}'s reply, show what {{char}} is secretly thinking.\n\nWrite it like this:\n> 💭 the thought",
        original = "In {{char}}'s reply, show what {{char}} is secretly thinking.",
        howOften = HowOften.EveryOther
    ),
    AppPrompt(AppPromptKind.StirThingsUp, text = "A storm breaks.", original = "Something unexpected happens.", isEdited = true),
    AppPrompt(AppPromptKind.TheirSide, text = "Retell the last scene.", original = "Retell the last scene."),
    AppPrompt(AppPromptKind.WriteForMe, text = "Write {{user}}'s next message.", original = "Write {{user}}'s next message."),
    AppPrompt(
        AppPromptKind.KnowsTheTime,
        text = "Let the hour, the day and the season shape what {{char}} is doing.",
        original = "Let the hour, the day and the season shape what {{char}} is doing."
    ),
    AppPrompt(AppPromptKind.TimeAway, text = "{{char}} teases {{user}} about it.", original = "{{char}}'s life went on.", isEdited = true),
    AppPrompt(AppPromptKind.VoiceNote, text = "Answer with a voice note.", original = "Answer with a voice note."),
    AppPrompt(AppPromptKind.Tone, text = "Write how it sounds, such as [softly].", original = "Write how it sounds, such as [softly]."),
    AppPrompt(
        AppPromptKind.Selfie,
        text = "Make a new picture of {{char}}.\n\nAlways the same: {{looks}}\n\nRight now: {{moment}}",
        original = "Make a new picture of {{char}}."
    ),
    AppPrompt(AppPromptKind.ScenePicture, text = "Make a picture of this scene: {{moment}}", original = "Make a picture of this scene: {{moment}}"),
    AppPrompt(AppPromptKind.Moment, text = "Describe {{char}} right now.", original = "Describe {{char}} right now.")
)
