package com.tiffles.travelingtavern.ui.chat.scene.prompts.editor.components

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.ui.chat.scene.prompts.nameRes
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.InfoSheetContent
import com.tiffles.travelingtavern.ui.components.boldStart
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Where prompt [kind]'s text goes, in plain words. */
@Composable
fun ScenePromptInfoSheet(kind: ScenePromptKind, onDismiss: () -> Unit) {
    InfoSheet(
        title = stringResource(R.string.scene_info_title),
        paragraphs = infoParagraphs(kind),
        note = stringResource(R.string.scene_info_note),
        onDismiss = onDismiss
    )
}

@Composable
private fun infoParagraphs(kind: ScenePromptKind): List<AnnotatedString> = when (kind) {
    ScenePromptKind.MindRead -> listOf(
        AnnotatedString(stringResource(R.string.scene_info_mind_read)),
        boldStart(stringResource(R.string.scene_info_how_often_label), stringResource(R.string.scene_info_how_often)),
        boldStart(stringResource(R.string.scene_info_format_label), stringResource(R.string.scene_info_format)),
        AnnotatedString(stringResource(R.string.scene_info_stars))
    )
    ScenePromptKind.StirThingsUp, ScenePromptKind.TheirSide -> {
        val name = stringResource(kind.nameRes())
        listOf(
            withBold(stringResource(R.string.scene_info_action, name), name),
            AnnotatedString(stringResource(R.string.scene_info_once))
        )
    }
}

private fun withBold(text: String, bold: String): AnnotatedString = buildAnnotatedString {
    append(text)
    val start = text.indexOf(bold)
    if (start >= 0) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, start + bold.length)
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MindReadInfoPreview() {
    TravelingTavernTheme {
        Surface {
            InfoSheetContent(
                stringResource(R.string.scene_info_title),
                infoParagraphs(ScenePromptKind.MindRead),
                note = stringResource(R.string.scene_info_note)
            )
        }
    }
}

@Preview(name = "An action", showBackground = true)
@Composable
private fun ActionInfoPreview() {
    TravelingTavernTheme {
        Surface {
            InfoSheetContent(
                stringResource(R.string.scene_info_title),
                infoParagraphs(ScenePromptKind.StirThingsUp),
                note = stringResource(R.string.scene_info_note)
            )
        }
    }
}
