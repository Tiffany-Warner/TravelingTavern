package com.tiffles.travelingtavern.ui.characters.create.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.InfoIcon
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.boldStart

/** What the character form can explain: the sheet's [title] and SillyTavern's own name for it, if it has one. */
enum class CharacterInfo(@param:StringRes val title: Int, @param:StringRes val sillyTavernName: Int? = null) {
    AlwaysSent(R.string.character_always_sent),
    Names(R.string.character_names_info),
    Reminder(R.string.character_reminder, R.string.character_info_reminder_note),
    ReminderDepth(R.string.character_depth, R.string.character_info_depth_note),
    ReminderFrom(R.string.character_from, R.string.character_info_from_sillytavern),
    StartInstructions(R.string.character_start_instructions, R.string.character_info_start_note),
    EndInstructions(R.string.character_end_instructions, R.string.character_info_end_note)
}

/** The circled i that opens [info]'s sheet through [onInfo]. */
@Composable
fun CharacterInfoIcon(info: CharacterInfo, onInfo: (CharacterInfo) -> Unit) =
    InfoIcon(label = stringResource(R.string.character_info_label, stringResource(info.title)), onClick = { onInfo(info) })

@Composable
fun CharacterInfoSheet(info: CharacterInfo, onDismiss: () -> Unit) = InfoSheet(
    title = stringResource(info.title),
    paragraphs = info.paragraphs(),
    onDismiss = onDismiss,
    note = info.sillyTavernName?.let { stringResource(it) }
)

@Composable
private fun CharacterInfo.paragraphs(): List<AnnotatedString> = when (this) {
    CharacterInfo.AlwaysSent -> plain(R.string.character_info_tokens_1, R.string.character_info_tokens_2)
    CharacterInfo.Names -> plain(R.string.character_info_names_1, R.string.character_info_names_2)
    CharacterInfo.Reminder -> plain(R.string.character_info_reminder_1, R.string.character_info_reminder_2)
    CharacterInfo.ReminderDepth -> plain(R.string.character_info_depth_1, R.string.character_info_depth_2)
    CharacterInfo.ReminderFrom -> plain(R.string.character_info_from) + reminderFromChoices()
    CharacterInfo.StartInstructions ->
        plain(R.string.character_info_start, R.string.character_info_preset_1, R.string.character_info_preset_2)
    CharacterInfo.EndInstructions ->
        plain(R.string.character_info_end, R.string.character_info_preset_1, R.string.character_info_preset_2)
}

@Composable
private fun plain(@StringRes vararg texts: Int): List<AnnotatedString> = texts.map { AnnotatedString(stringResource(it)) }

/** The three choices in one paragraph, a line each. */
@Composable
private fun reminderFromChoices(): AnnotatedString {
    val choices = listOf(
        R.string.character_info_from_note_bold to R.string.character_info_from_note_text,
        R.string.character_info_from_you_bold to R.string.character_info_from_you_text,
        R.string.character_info_from_character_bold to R.string.character_info_from_character_text
    ).map { (name, text) -> boldStart(stringResource(name), " " + stringResource(text)) }
    return buildAnnotatedString {
        choices.forEachIndexed { index, choice ->
            if (index > 0) append("\n")
            append(choice)
        }
    }
}
