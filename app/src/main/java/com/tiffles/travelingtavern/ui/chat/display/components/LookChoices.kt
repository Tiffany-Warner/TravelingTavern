package com.tiffles.travelingtavern.ui.chat.display.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.ui.chat.display.LookSample
import com.tiffles.travelingtavern.ui.chat.visualnovel.HALF_TEXT_TOP
import com.tiffles.travelingtavern.ui.chat.visualnovel.PICTURE_HEIGHT
import com.tiffles.travelingtavern.ui.chat.visualnovel.PicturePlaces
import com.tiffles.travelingtavern.ui.chat.visualnovel.loadPicture
import com.tiffles.travelingtavern.ui.chat.visualnovel.pictureShade
import com.tiffles.travelingtavern.ui.chat.visualnovel.toColor
import com.tiffles.travelingtavern.ui.theme.AmberContainerDark
import com.tiffles.travelingtavern.ui.theme.BackgroundDark
import com.tiffles.travelingtavern.ui.theme.OnAmberContainerDark
import com.tiffles.travelingtavern.ui.theme.OnImageScrim
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.math.max
import kotlin.math.roundToInt

/** How messages look in visual novel mode: a small chat for each look, side by side, over [sample]. */
@Composable
internal fun LookChoices(selected: MessageLook?, sample: LookSample, onPick: (MessageLook) -> Unit) {
    val picture = rememberPicture(sample)
    Row(
        // Both as high as the one whose line needs more room.
        modifier = Modifier.padding(horizontal = 16.dp).height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MessageLook.entries.forEach { look ->
            LookChoice(look, look == selected, sample, picture, onPick = { onPick(look) }, modifier = Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** One picture for both, about as large as they show it. */
@Composable
private fun rememberPicture(sample: LookSample): ImageBitmap? {
    val context = LocalContext.current
    val width = LocalWindowInfo.current.containerSize.width / 2
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(sample, width) {
        picture = listOfNotNull(sample.pictureUrl, sample.portraitUrl).distinct().firstNotNullOfOrNull { loadPicture(context, it, width) }
    }
    return picture
}

/** A small chat in [look], and under it its name with a radio button and what it is: one tap target. */
@Composable
private fun LookChoice(
    look: MessageLook,
    isSelected: Boolean,
    sample: LookSample,
    picture: ImageBitmap?,
    onPick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBoxes = look == MessageLook.Boxes
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onPick)
            .padding(4.dp)
    ) {
        val outline = if (isSelected) {
            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, SampleShape)
        } else {
            Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, SampleShape)
        }
        SampleChat(look, sample, picture, outline)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 56.dp).padding(vertical = 8.dp)) {
            RadioButton(selected = isSelected, onClick = null, modifier = Modifier.padding(end = 8.dp))
            Column {
                Text(stringResource(look.labelRes()), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(if (isBoxes) R.string.chat_display_boxes_line else R.string.chat_display_immersion_line),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private val SampleShape = RoundedCornerShape(12.dp)

/** A message of the character's and one of the user's over the picture. In the same colors in both themes. TalkBack skips it. */
@Composable
private fun SampleChat(look: MessageLook, sample: LookSample, picture: ImageBitmap?, modifier: Modifier = Modifier) {
    val isBoxes = look == MessageLook.Boxes
    val base = if (isBoxes) BackgroundDark else sample.tint.toColor()
    // Higher with a large font, and always the same for both looks.
    val height = 250.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(SampleShape)
            .drawBehind {
                drawRect(base)
                picture?.let { drawPicture(it, look, base) }
            }
            .padding(8.dp)
            .clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)
    ) {
        val reply = AnnotatedString(stringResource(R.string.chat_display_look_reply))
        SampleMessage(characterLine(), OnImageScrim, SampleCard.takeIf { isBoxes }, Alignment.CenterStart)
        SampleMessage(reply, OnAmberContainerDark, AmberContainerDark.takeIf { isBoxes }, Alignment.CenterEnd)
    }
}

/** The picture from its top, as wide as the tile, under the shade that [look] has in the chat's Half screen. */
private fun DrawScope.drawPicture(picture: ImageBitmap, look: MessageLook, base: Color) {
    val area = IntSize(size.width.roundToInt(), (size.width * PICTURE_HEIGHT).roundToInt())
    val scale = max(area.width / picture.width.toFloat(), area.height / picture.height.toFloat())
    val part = IntSize((area.width / scale).roundToInt().coerceAtMost(picture.width), (area.height / scale).roundToInt().coerceAtMost(picture.height))
    drawImage(picture, srcOffset = IntOffset((picture.width - part.width) / 2, 0), srcSize = part, dstSize = area)
    val places = PicturePlaces(
        height = size.height,
        pictureBottom = area.height.toFloat(),
        halfTop = size.height * HALF_TEXT_TOP,
        // A tile has neither a top bar nor a message box.
        barBottom = -size.height,
        inputTop = size.height * 2,
        dp = size.height / SCREEN_HEIGHT_DP
    )
    val stops = pictureShade(look, TextRoom.HalfScreen, places).map { it.y / size.height to base.copy(alpha = it.alpha) }
    drawRect(Brush.verticalGradient(*stops.toTypedArray()))
}

@Composable
private fun characterLine(): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(stringResource(R.string.chat_display_look_narration)) }
    append(" ")
    append(stringResource(R.string.chat_display_look_speech))
}

@Composable
private fun SampleMessage(text: AnnotatedString, color: Color, card: Color?, side: Alignment) {
    val isUser = side == Alignment.CenterEnd
    Box(Modifier.fillMaxWidth(), contentAlignment = side) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.merge(TextStyle(textAlign = if (isUser) TextAlign.End else TextAlign.Start)),
            color = color,
            modifier = Modifier
                .then(if (card == null) Modifier else Modifier.background(card, RoundedCornerShape(10.dp)))
                .padding(horizontal = if (card == null) 2.dp else 10.dp, vertical = if (card == null) 2.dp else 8.dp)
        )
    }
}

/** Lighter than the character's card in the chat, so that a box can be told from the dark behind it at this size. */
private val SampleCard = Color(0xFF4A4A4A)

/** The height of the screen that a tile stands for. */
private const val SCREEN_HEIGHT_DP = 915f

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark, large font", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 1.3f)
@Composable
private fun LookChoicesPreview() = TravelingTavernTheme {
    Surface { LookChoices(MessageLook.Boxes, LookSample(), onPick = {}) }
}
