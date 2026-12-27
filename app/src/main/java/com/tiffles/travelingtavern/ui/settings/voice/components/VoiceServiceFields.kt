package com.tiffles.travelingtavern.ui.settings.voice.components

import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.VoiceModel
import com.tiffles.travelingtavern.domain.model.voice.VoiceQuality
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.ui.components.Choice
import com.tiffles.travelingtavern.ui.components.ChoiceSheet
import com.tiffles.travelingtavern.ui.components.InfoIcon
import com.tiffles.travelingtavern.ui.components.SpokenLabel
import com.tiffles.travelingtavern.ui.components.openInBrowser
import com.tiffles.travelingtavern.ui.components.rememberSyncedState
import com.tiffles.travelingtavern.ui.settings.voice.VoiceModelsState
import com.tiffles.travelingtavern.ui.settings.voice.VoiceServiceState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import com.tiffles.travelingtavern.ui.theme.extendedColors

/** What can be done to the fields of a voice service. */
data class VoiceServiceActions(
    val onPickService: (VoiceService) -> Unit = {},
    val onChange: (VoiceServiceForm) -> Unit = {},
    val onRetryModels: () -> Unit = {},
    val onConnect: () -> Unit = {},
    val onCancel: () -> Unit = {}
)

/**
 * The voice service and what it needs. [keyField] belongs to the ViewModel; a key is never in [state]. [inUseMeanwhile]:
 * what stays in use until this service is connected.
 */
@Composable
fun VoiceServiceFields(
    state: VoiceServiceState,
    keyField: TextFieldState,
    actions: VoiceServiceActions,
    modifier: Modifier = Modifier,
    inUseMeanwhile: VoiceService? = null
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var info by rememberSaveable { mutableStateOf<VoiceServiceInfo?>(null) }
    val enabled = !state.isConnecting
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        PickField(
            label = stringResource(R.string.voice_service_label),
            value = state.service?.let { stringResource(it.nameRes()) },
            placeholder = stringResource(R.string.voice_service_choose),
            enabled = enabled,
            onClick = { choosing = true },
            hint = when (state.service) {
                VoiceService.ElevenLabs, VoiceService.OpenRouter -> stringResource(R.string.voice_online_detail)
                VoiceService.Kokoro -> stringResource(R.string.voice_kokoro_detail)
                VoiceService.Other -> stringResource(R.string.voice_other_detail)
                VoiceService.None, VoiceService.ThisPhone, null -> null
            }
        )
        if (inUseMeanwhile != null && state.service != null) StaysInUseCard(inUseMeanwhile, until = state.service)
        when (state.service) {
            VoiceService.ElevenLabs -> {
                KeyField(keyField, state.hasSavedKey, enabled, onInfo = { info = VoiceServiceInfo.ElevenLabsKey })
                QualityChoice(state.form.quality, enabled) { actions.onChange(state.form.copy(quality = it)) }
            }
            VoiceService.Kokoro -> KokoroFields(state.form, enabled, actions.onChange, onInfo = { info = VoiceServiceInfo.KokoroAddress })
            VoiceService.OpenRouter -> {
                KeyField(keyField, state.hasSavedKey, enabled, onInfo = { info = VoiceServiceInfo.Key })
                ModelFields(state, enabled, actions)
            }
            VoiceService.Other -> OtherFields(state, keyField, enabled, actions.onChange, onInfo = { info = it })
            VoiceService.None, VoiceService.ThisPhone, null -> Unit
        }
    }
    if (choosing) {
        VoiceServiceSheet(onPick = { choosing = false; actions.onPickService(it) }, onDismiss = { choosing = false })
    }
    info?.let { VoiceServiceInfoSheet(it, onDismiss = { info = null }) }
}

/** Picking a service changes nothing yet: [service] goes on until [until] is connected. */
@Composable
private fun StaysInUseCard(service: VoiceService, until: VoiceService) {
    val next = stringResource(if (until == VoiceService.Other) R.string.voice_stays_until_other else until.nameRes())
    val text = when (service) {
        VoiceService.ThisPhone -> stringResource(R.string.voice_stays_phone, next)
        VoiceService.Other -> stringResource(R.string.voice_stays_other, next)
        else -> stringResource(R.string.voice_stays, stringResource(service.nameRes()), next)
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Icon(Icons.Outlined.Info, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

@Composable
private fun KokoroFields(form: VoiceServiceForm, enabled: Boolean, onChange: (VoiceServiceForm) -> Unit, onInfo: () -> Unit) {
    val context = LocalContext.current
    Column {
        TypeField(
            label = stringResource(R.string.voice_address),
            value = form.kokoroAddress,
            onValueChange = { onChange(form.copy(kokoroAddress = it)) },
            placeholder = "",
            enabled = enabled,
            keyboardType = KeyboardType.Uri,
            hint = stringResource(R.string.voice_address_kokoro_detail),
            infoLabel = stringResource(R.string.voice_info_address),
            onInfo = onInfo
        )
        TextButton(onClick = { context.openInBrowser(KOKORO_PAGE) }, contentPadding = PaddingValues()) {
            Text(stringResource(R.string.voice_kokoro_setup))
        }
    }
}

@Composable
private fun OtherFields(
    state: VoiceServiceState,
    keyField: TextFieldState,
    enabled: Boolean,
    onChange: (VoiceServiceForm) -> Unit,
    onInfo: (VoiceServiceInfo) -> Unit
) {
    val form = state.form
    TypeField(
        label = stringResource(R.string.voice_address),
        value = form.otherAddress,
        onValueChange = { onChange(form.copy(otherAddress = it)) },
        placeholder = stringResource(R.string.voice_address_hint),
        enabled = enabled,
        keyboardType = KeyboardType.Uri,
        infoLabel = stringResource(R.string.voice_info_address),
        onInfo = { onInfo(VoiceServiceInfo.OtherAddress) }
    )
    KeyField(keyField, state.hasSavedKey, enabled, onInfo = { onInfo(VoiceServiceInfo.Key) }, label = stringResource(R.string.voice_key_optional))
    TypeField(
        label = stringResource(R.string.voice_model),
        value = form.otherModel,
        onValueChange = { onChange(form.copy(otherModel = it)) },
        placeholder = stringResource(R.string.voice_model_name),
        enabled = enabled
    )
    TypeField(
        label = stringResource(R.string.voice_names),
        value = form.otherVoices,
        onValueChange = { onChange(form.copy(otherVoices = it)) },
        placeholder = stringResource(R.string.voice_names_hint),
        enabled = enabled
    )
}

/** OpenRouter's model, and the names of its voices when OpenRouter doesn't list them. */
@Composable
private fun ModelFields(state: VoiceServiceState, enabled: Boolean, actions: VoiceServiceActions) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val models = state.models
    val isLoading = models == VoiceModelsState.Loading
    Column {
        PickField(
            label = stringResource(R.string.voice_model),
            value = state.model?.name,
            placeholder = stringResource(if (isLoading) R.string.voice_models_loading else R.string.voice_model_choose),
            enabled = enabled && models is VoiceModelsState.Loaded,
            onClick = { choosing = true },
            hint = stringResource(if (models == VoiceModelsState.Failed) R.string.voice_models_failed else R.string.voice_model_detail)
        )
        if (models == VoiceModelsState.Failed) {
            TextButton(onClick = actions.onRetryModels, enabled = enabled) { Text(stringResource(R.string.voice_retry)) }
        }
    }
    if (state.model?.hasVoices == false) {
        TypeField(
            label = stringResource(R.string.voice_names),
            value = state.form.modelVoices,
            onValueChange = { actions.onChange(state.form.copy(modelVoices = it)) },
            placeholder = stringResource(R.string.voice_names_hint),
            enabled = enabled
        )
    }
    if (choosing && models is VoiceModelsState.Loaded) {
        ChoiceSheet(
            title = stringResource(R.string.voice_model),
            choices = models.models.map { Choice(it.id, it.name) },
            selected = state.model?.id,
            onPick = { id ->
                choosing = false
                // The names typed for one model mean nothing to another.
                if (id != state.form.model) actions.onChange(state.form.copy(model = id, modelVoices = ""))
            },
            onDismiss = { choosing = false }
        )
    }
}

@Composable
private fun QualityChoice(quality: VoiceQuality, enabled: Boolean, onPick: (VoiceQuality) -> Unit) {
    Column {
        Label(stringResource(R.string.voice_quality), hidden = false)
        Column(modifier = Modifier.selectableGroup()) {
            RadioRow(
                name = stringResource(R.string.voice_quality_natural),
                detail = stringResource(R.string.voice_quality_natural_detail),
                selected = quality == VoiceQuality.Natural,
                enabled = enabled,
                onPick = { onPick(VoiceQuality.Natural) }
            )
            RadioRow(
                name = stringResource(R.string.voice_quality_fast),
                detail = stringResource(R.string.voice_quality_fast_detail),
                selected = quality == VoiceQuality.Fast,
                enabled = enabled,
                onPick = { onPick(VoiceQuality.Fast) }
            )
        }
    }
}

/** The key: masked, never filled in. Under it, that SillyTavern has one, when it does. */
@Composable
internal fun KeyField(
    state: TextFieldState,
    hasSavedKey: Boolean,
    enabled: Boolean,
    onInfo: () -> Unit,
    label: String = stringResource(R.string.voice_key)
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LabelWithInfo(label, stringResource(R.string.voice_info_key), onInfo)
        OutlinedSecureTextField(
            state = state,
            enabled = enabled,
            prefix = { SpokenLabel(label) },
            placeholder = { Text(stringResource(if (hasSavedKey) R.string.voice_key_replace else R.string.voice_key_paste)) },
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth()
        )
        if (hasSavedKey) {
            OkLine(stringResource(R.string.voice_key_saved))
        }
    }
}

/** A check and [text] in green, under a box. */
@Composable
internal fun OkLine(text: String) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val color = MaterialTheme.extendedColors.statusOk
        Icon(Icons.Filled.Check, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }

/** A box to type one line in, with its [label] and a [detail] above and a [hint] below. */
@Composable
internal fun TypeField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    hint: String? = null,
    infoLabel: String? = null,
    onInfo: () -> Unit = {},
    detail: String? = null,
    isError: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (infoLabel != null) LabelWithInfo(label, infoLabel, onInfo) else Label(label)
        detail?.let { Hint(it) }
        OutlinedTextField(
            state = rememberSyncedState(value, onValueChange),
            enabled = enabled,
            isError = isError,
            prefix = { SpokenLabel(label) },
            placeholder = { Text(placeholder) },
            shape = MaterialTheme.shapes.medium,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboardType, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth()
        )
        hint?.let { Hint(it) }
    }
}

/** A box that opens a sheet to choose from. TalkBack reads it as one button, with its label. */
@Composable
internal fun PickField(
    label: String,
    value: String?,
    placeholder: String,
    enabled: Boolean,
    onClick: () -> Unit,
    hint: String? = null,
    infoLabel: String? = null,
    onInfo: () -> Unit = {}
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (infoLabel != null) LabelWithInfo(label, infoLabel, onInfo) else Label(label)
        val shown = value ?: placeholder
        val spoken = stringResource(R.string.voice_service_field, label, shown)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = spoken }
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = shown,
                style = MaterialTheme.typography.bodyLarge,
                color = if (value != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).clearAndSetSemantics {}
            )
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        hint?.let { Hint(it) }
    }
}

@Composable
internal fun LabelWithInfo(label: String, infoLabel: String, onInfo: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Label(label, modifier = Modifier.weight(1f, fill = false))
        InfoIcon(label = infoLabel, onClick = onInfo)
    }

/** A label above a box. TalkBack skips it ([hidden]) where the box says it itself. */
@Composable
internal fun Label(text: String, modifier: Modifier = Modifier, hidden: Boolean = true) = Text(
    text = text,
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = if (hidden) modifier.semantics { hideFromAccessibility() } else modifier
)

@Composable
internal fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

private const val KOKORO_PAGE = "https://github.com/remsky/Kokoro-FastAPI"

@Composable
private fun FieldsPreview(state: VoiceServiceState, inUseMeanwhile: VoiceService? = null) = TravelingTavernTheme {
    Surface { VoiceServiceFields(state, TextFieldState(), VoiceServiceActions(), Modifier.padding(16.dp), inUseMeanwhile) }
}

@Preview(name = "OpenRouter · light", showBackground = true)
@Preview(name = "OpenRouter · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OpenRouterFieldsPreview() = FieldsPreview(
    VoiceServiceState(
        service = VoiceService.OpenRouter,
        form = VoiceServiceForm(model = "a"),
        hasSavedKey = true,
        models = VoiceModelsState.Loaded(listOf(VoiceModel("a", "Gemini 3.8 Flash Lite TTS", hasVoices = true)))
    )
)

@Preview(name = "ElevenLabs", showBackground = true)
@Composable
private fun ElevenLabsFieldsPreview() = FieldsPreview(VoiceServiceState(VoiceService.ElevenLabs), inUseMeanwhile = VoiceService.Kokoro)

@Preview(name = "Kokoro", showBackground = true)
@Composable
private fun KokoroFieldsPreview() = FieldsPreview(VoiceServiceState(VoiceService.Kokoro, VoiceServiceForm(kokoroAddress = "127.0.0.1:8880")))

@Preview(name = "Other", showBackground = true)
@Composable
private fun OtherFieldsPreview() = FieldsPreview(VoiceServiceState(VoiceService.Other))
