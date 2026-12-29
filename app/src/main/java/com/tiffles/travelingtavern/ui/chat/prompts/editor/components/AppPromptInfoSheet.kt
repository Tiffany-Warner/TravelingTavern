package com.tiffles.travelingtavern.ui.chat.prompts.editor.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.ui.chat.prompts.nameRes
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.InfoSheetContent
import com.tiffles.travelingtavern.ui.components.boldStart
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Where prompt [kind]'s text goes, in plain words. */
@Composable
fun AppPromptInfoSheet(kind: AppPromptKind, onDismiss: () -> Unit) {
    InfoSheet(
        title = stringResource(R.string.app_prompt_info_title),
        paragraphs = infoParagraphs(kind),
        note = noteRes(kind)?.let { stringResource(it) },
        onDismiss = onDismiss
    )
}

@Composable
private fun infoParagraphs(kind: AppPromptKind): List<AnnotatedString> = when (kind) {
    AppPromptKind.MindRead -> listOf(
        AnnotatedString(stringResource(R.string.scene_info_mind_read)),
        boldStart(stringResource(R.string.scene_info_how_often_label), stringResource(R.string.scene_info_how_often)),
        boldStart(stringResource(R.string.scene_info_format_label), stringResource(R.string.scene_info_format)),
        AnnotatedString(stringResource(R.string.scene_info_stars))
    )
    AppPromptKind.StirThingsUp, AppPromptKind.TheirSide -> {
        val name = stringResource(kind.nameRes())
        listOf(
            withBold(stringResource(R.string.scene_info_action, name), name),
            AnnotatedString(stringResource(R.string.scene_info_once))
        )
    }
    AppPromptKind.WriteForMe -> listOf(
        AnnotatedString(stringResource(R.string.write_info_what)),
        AnnotatedString(stringResource(R.string.write_info_once))
    )
    AppPromptKind.KnowsTheTime -> {
        val name = stringResource(kind.nameRes())
        listOf(
            withBold(stringResource(R.string.time_info_1, name), name),
            AnnotatedString(stringResource(R.string.time_info_2)),
            AnnotatedString(stringResource(R.string.time_info_3))
        )
    }
    AppPromptKind.NoticesAway -> listOf(
        AnnotatedString(stringResource(R.string.time_info_away_1)),
        AnnotatedString(stringResource(R.string.time_info_away_2)),
        AnnotatedString(stringResource(R.string.time_info_away_3))
    )
    AppPromptKind.VoiceNote -> listOf(
        AnnotatedString(stringResource(R.string.voice_note_info_what)),
        AnnotatedString(stringResource(R.string.voice_note_info_own_line)),
        AnnotatedString(stringResource(R.string.voice_note_info_once))
    )
    AppPromptKind.Tone -> listOf(
        AnnotatedString(stringResource(R.string.voice_tone_info_what)),
        AnnotatedString(stringResource(R.string.voice_tone_info_gone))
    )
    AppPromptKind.Selfie, AppPromptKind.ScenePicture -> listOf(
        AnnotatedString(stringResource(R.string.picture_prompt_info_service)),
        AnnotatedString(stringResource(R.string.picture_prompt_info_words))
    )
    AppPromptKind.Moment -> listOf(AnnotatedString(stringResource(R.string.picture_prompt_info_moment)))
}

/** Where SillyTavern puts the text, for people who know it; null when it doesn't go in the chat's own request. */
@StringRes
private fun noteRes(kind: AppPromptKind): Int? = when (kind.set) {
    AppPromptSet.Scene -> if (kind == AppPromptKind.WriteForMe) R.string.write_info_note else R.string.scene_info_note
    AppPromptSet.Voice -> R.string.scene_info_note
    AppPromptSet.RealTime -> R.string.time_info_note
    AppPromptSet.Pictures -> null
}

private fun withBold(text: String, bold: String): AnnotatedString = buildAnnotatedString {
    append(text)
    val start = text.indexOf(bold)
    if (start >= 0) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, start + bold.length)
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MindReadInfoPreview() = InfoPreview(AppPromptKind.MindRead)

@Preview(name = "An action", showBackground = true)
@Composable
private fun ActionInfoPreview() = InfoPreview(AppPromptKind.StirThingsUp)

@Preview(name = "The time", showBackground = true)
@Composable
private fun TimeInfoPreview() = InfoPreview(AppPromptKind.KnowsTheTime)

@Preview(name = "A picture", showBackground = true)
@Composable
private fun PictureInfoPreview() = InfoPreview(AppPromptKind.Selfie)

@Composable
private fun InfoPreview(kind: AppPromptKind) {
    TravelingTavernTheme {
        Surface {
            InfoSheetContent(stringResource(R.string.app_prompt_info_title), infoParagraphs(kind), note = noteRes(kind)?.let { stringResource(it) })
        }
    }
}
