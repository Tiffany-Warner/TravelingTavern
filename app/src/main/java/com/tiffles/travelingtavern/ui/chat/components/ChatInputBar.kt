package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.ui.chat.scene.components.SceneChip
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState
import com.tiffles.travelingtavern.ui.chat.voice.components.RecordingBar
import com.tiffles.travelingtavern.ui.chat.voice.components.VoiceNoteActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The Chat screen's message bar: the microphone for a voice note, one rounded container holding the field, with a
 * small Write for me in its bottom-left corner and Send in its bottom-right one, so a tap meant for Send or for the field
 * never lands on Write for me, and below them the [persona] chip (once known) and the Scene chip. Scene and the microphone work only while
 * [chatShown] and no reply is written. The field grows upward to [MAX_FIELD_LINES] lines and the buttons stay on its
 * last line. While a reply is generating, Stop replaces Send and Write for me is disabled, as it is until [chatShown].
 * While the user types ([isTyping]: the keyboard is open for the field), the chips are away and a small arrow in the
 * microphone's place brings both back until the next change to the text. A [voiceNote] of the user's has its own bar in
 * place of all this. While a message is edited ([isEditingMessage]) that has its bar here, and the field shows only for
 * Stop. Voice typing is the keyboard's. [isSeeThrough]: a dark picture lies behind it.
 */
@Composable
fun ChatInputBar(
    text: String,
    generating: Boolean,
    canSend: Boolean,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onWriteForMe: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    persona: Persona? = null,
    onPersonaClick: () -> Unit = {},
    mindReadOn: Boolean = false,
    chatShown: Boolean = true,
    onSceneClick: () -> Unit = {},
    isTyping: Boolean = false,
    onFieldFocusChange: (Boolean) -> Unit = {},
    characterName: String = "",
    voiceNote: VoiceNoteUiState = VoiceNoteUiState.Idle,
    voiceNoteActions: VoiceNoteActions = VoiceNoteActions(),
    isSeeThrough: Boolean = false,
    isEditingMessage: Boolean = false,
    onFinishEdit: (save: Boolean) -> Unit = {}
) {
    var showsMore by remember { mutableStateOf(false) }
    LaunchedEffect(isTyping) { if (!isTyping) showsMore = false }
    val showsAll = !isTyping || showsMore
    val areEnabled = chatShown && !generating
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (isSeeThrough) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (isEditingMessage) EditMessageBar(onCancel = { onFinishEdit(false) }, onSave = { onFinishEdit(true) })
            if (voiceNote != VoiceNoteUiState.Idle) {
                RecordingBar(voiceNote, characterName, voiceNoteActions)
            } else if (!isEditingMessage || generating) {
                Row(verticalAlignment = Alignment.Bottom) {
                    if (showsAll) RecordButton(enabled = areEnabled, onClick = voiceNoteActions.onStart) else ShowMoreButton { showsMore = true }
                    MessageContainer(
                        text, generating, canSend, canWriteForMe = areEnabled,
                        onTextChange = {
                            showsMore = false
                            onTextChange(it)
                        },
                        onSend, onWriteForMe, onStop,
                        modifier = Modifier.weight(1f).onFocusChanged { onFieldFocusChange(it.hasFocus) }
                    )
                }
                if (showsAll) {
                    InputBarChipRow(first = persona?.let { { PersonaChip(persona = it, onClick = onPersonaClick) } }) {
                        SceneChip(mindReadOn = mindReadOn, enabled = areEnabled, onClick = onSceneClick)
                    }
                }
            }
        }
    }
}

/** On the last line of the field, like the buttons in it. */
private val BesideField = Modifier.padding(end = 4.dp, bottom = 4.dp)

@Composable
private fun RecordButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = BesideField) {
        Icon(painterResource(R.drawable.ic_mic), contentDescription = stringResource(R.string.own_voice_record))
    }
}

@Composable
private fun ShowMoreButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = BesideField) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.own_voice_show_more))
    }
}

/** The rounded container: Write for me, the field and Send / Stop. */
@Composable
private fun MessageContainer(
    text: String,
    generating: Boolean,
    canSend: Boolean,
    canWriteForMe: Boolean,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onWriteForMe: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(modifier = Modifier.weight(1f)) {
            // As wide as the container, also behind Write for me: a tap that just misses that one is a tap to type.
            MessageField(text = text, onTextChange = onTextChange, modifier = Modifier.fillMaxWidth())
            WriteForMeButton(
                enabled = canWriteForMe,
                onClick = onWriteForMe,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp)
            )
        }
        Box(modifier = Modifier.padding(end = 4.dp, bottom = 4.dp)) {
            if (generating) StopButton(onClick = onStop) else SendButton(enabled = canSend, onClick = onSend)
        }
    }
}

/** The text field itself, without its own container, so it sits inside the bar's. */
@Composable
private fun MessageField(text: String, onTextChange: (String) -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = text,
        onValueChange = onTextChange,
        modifier = modifier,
        placeholder = { Text(stringResource(R.string.chat_input_placeholder)) },
        leadingIcon = { Spacer(Modifier.width(TEXT_START)) },
        maxLines = MAX_FIELD_LINES,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        )
    )
}

/**
 * A small circle that is all there is to tap: smaller than the usual 48 dp on purpose, because it lies where the user
 * taps to type.
 */
@Composable
private fun WriteForMeButton(enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val content = MaterialTheme.colorScheme.onSurface
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        FilledIconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.size(WRITE_FOR_ME_SIZE),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = content.copy(alpha = WRITE_FOR_ME_CIRCLE_ALPHA),
                contentColor = content
            )
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_auto_fix_high),
                contentDescription = stringResource(R.string.chat_write_for_me),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SendButton(enabled: Boolean, onClick: () -> Unit) {
    FilledIconButton(onClick = onClick, enabled = enabled) {
        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chat_send))
    }
}

@Composable
private fun StopButton(onClick: () -> Unit) {
    FilledIconButton(onClick = onClick) {
        Icon(painter = painterResource(R.drawable.ic_stop), contentDescription = stringResource(R.string.chat_stop))
    }
}

private const val MAX_FIELD_LINES = 5

/** Where the field's text starts: 12 dp after Write for me. */
private val TEXT_START = 56.dp

private val WRITE_FOR_ME_SIZE = 32.dp

/** Enough for the circle to stand out from the container in light and dark. */
private const val WRITE_FOR_ME_CIRCLE_ALPHA = 0.16f

@Preview(name = "Input bar · empty", showBackground = true)
@Preview(name = "Input bar · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatInputBarEmptyPreview() {
    TravelingTavernTheme {
        ChatInputBar(text = "", generating = false, canSend = false, onTextChange = {}, onSend = {}, onWriteForMe = {}, onStop = {})
    }
}

@Preview(name = "Input bar · text and persona", showBackground = true)
@Composable
private fun ChatInputBarTextPreview() {
    TravelingTavernTheme {
        ChatInputBar(
            text = "Good morning!",
            generating = false,
            canSend = true,
            onTextChange = {},
            onSend = {},
            onWriteForMe = {},
            onStop = {},
            persona = Persona("1-Mira.png", "Mira", "", "", null, isActive = true, isDefault = false),
            mindReadOn = true
        )
    }
}

@Preview(name = "Input bar · typing", showBackground = true)
@Composable
private fun ChatInputBarTypingPreview() {
    TravelingTavernTheme {
        ChatInputBar(
            text = "I made it", generating = false, canSend = true, onTextChange = {}, onSend = {}, onWriteForMe = {}, onStop = {}, isTyping = true
        )
    }
}

@Preview(name = "Input bar · several lines", showBackground = true)
@Composable
private fun ChatInputBarMultilinePreview() {
    TravelingTavernTheme {
        ChatInputBar(
            text = "Good morning!\nDid you sleep well?\nI was thinking we could go to the market today.",
            generating = false,
            canSend = true,
            onTextChange = {},
            onSend = {},
            onWriteForMe = {},
            onStop = {}
        )
    }
}

@Preview(name = "Input bar · editing a message", showBackground = true)
@Preview(name = "Input bar · editing, dark, large font", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f)
@Composable
private fun ChatInputBarEditingPreview() {
    TravelingTavernTheme {
        ChatInputBar(
            text = "", generating = false, canSend = false, onTextChange = {}, onSend = {}, onWriteForMe = {}, onStop = {}, isEditingMessage = true
        )
    }
}

@Preview(name = "Input bar · generating", showBackground = true)
@Composable
private fun ChatInputBarGeneratingPreview() {
    TravelingTavernTheme {
        ChatInputBar(text = "", generating = true, canSend = false, onTextChange = {}, onSend = {}, onWriteForMe = {}, onStop = {})
    }
}
