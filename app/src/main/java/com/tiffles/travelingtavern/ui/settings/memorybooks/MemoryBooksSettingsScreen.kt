package com.tiffles.travelingtavern.ui.settings.memorybooks

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.AutoMemoryCount
import com.tiffles.travelingtavern.domain.model.memorybooks.HideAfterMemory
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettings
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileLock
import com.tiffles.travelingtavern.ui.components.BannerTone
import com.tiffles.travelingtavern.ui.components.Choice
import com.tiffles.travelingtavern.ui.components.ChoiceSheet
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.InfoIcon
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.CountSwitch
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.MemoryBooksChoices
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.SheetHint
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.ValueRow
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.countLabel
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.earlierMemoriesLabel
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.hideLabel
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.howOftenLabel
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.keepVisibleLabel
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.maxLengthLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Memory Books screen's taps, grouped so previews and tests stay readable. */
data class MemoryBooksSettingsActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRetryPage: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {},
    val onSet: (MemoryBooksSettingChange) -> Unit = {},
    val onOpenPicker: (MemoryBooksPicker) -> Unit = {},
    val onClosePicker: () -> Unit = {},
    val onOpenProfiles: () -> Unit = {},
    val onOpenPrompts: () -> Unit = {},
    val onOpenSidePrompts: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

/** Settings → Memory Books: the settings most likely to need changing on a phone, Profiles, Memory prompts and Side prompts. */
@Composable
fun MemoryBooksSettingsScreen(
    onBack: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenPrompts: () -> Unit,
    onOpenSidePrompts: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenServerSettings: () -> Unit,
    viewModel: MemoryBooksSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    MemoryBooksSettingsContent(
        uiState = uiState,
        actions = MemoryBooksSettingsActions(
            onBack = onBack,
            onRetry = viewModel::retry,
            onRetryPage = viewModel::retryPage,
            onOpenServerSettings = onOpenServerSettings,
            onSet = viewModel::set,
            onOpenPicker = viewModel::openPicker,
            onClosePicker = viewModel::closePicker,
            onOpenProfiles = onOpenProfiles,
            onOpenPrompts = onOpenPrompts,
            onOpenSidePrompts = onOpenSidePrompts,
            onOpenFullSillyTavern = onOpenFullSillyTavern
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryBooksSettingsContent(uiState: MemoryBooksSettingsUiState, actions: MemoryBooksSettingsActions, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.mb_settings_title))
                        Text(
                            stringResource(R.string.mb_settings_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when (uiState) {
                MemoryBooksSettingsUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                is MemoryBooksSettingsUiState.ServerError -> ConnectionBanner(
                    error = uiState.error,
                    onRetry = actions.onRetryPage,
                    onOpenServerSettings = actions.onOpenServerSettings,
                    onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
                    modifier = Modifier.padding(16.dp)
                )
                MemoryBooksSettingsUiState.LoadFailed -> LoadFailed(actions.onRetry)
                MemoryBooksSettingsUiState.Off -> EmptyState(
                    message = stringResource(R.string.mb_settings_off),
                    actionLabel = stringResource(R.string.mb_settings_open_full),
                    onAction = actions.onOpenFullSillyTavern
                )
                is MemoryBooksSettingsUiState.Ready -> Ready(uiState, actions)
            }
        }
    }
}

@Composable
private fun LoadFailed(onRetry: () -> Unit) {
    InlineBanner(
        modifier = Modifier.padding(16.dp),
        actions = { TextButton(onClick = onRetry) { Text(stringResource(R.string.mb_settings_retry)) } }
    ) {
        Text(stringResource(R.string.mb_settings_load_failed), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Ready(state: MemoryBooksSettingsUiState.Ready, actions: MemoryBooksSettingsActions) {
    val settings = state.setup.settings
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Notices(state)
        MakingGroup(settings, actions)
        HidingGroup(settings, actions)
        QualityGroup(settings, actions)
        SettingsGroupHeader(stringResource(R.string.mb_settings_group_setup))
        ValueRow(
            title = stringResource(R.string.mb_settings_profiles),
            value = profilesStatus(state.setup),
            onClick = actions.onOpenProfiles,
            enabled = settings.writable
        )
        ValueRow(
            title = stringResource(R.string.mb_settings_prompts),
            value = state.promptCount?.let { pluralStringResource(R.plurals.mb_settings_prompts_status, it, it) }
                ?: stringResource(R.string.mb_settings_prompts_status_unknown),
            onClick = actions.onOpenPrompts
        )
        ValueRow(
            title = stringResource(R.string.mb_settings_side_prompts),
            value = sidePromptsStatus(state.sidePromptsOn),
            onClick = actions.onOpenSidePrompts
        )
        ValueRow(
            title = stringResource(R.string.mb_settings_more),
            value = stringResource(R.string.mb_settings_more_detail),
            onClick = actions.onOpenFullSillyTavern,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
    state.picker?.let { PickerSheet(it, settings, actions) }
}

/** A version the app wasn't checked with, and a change that didn't save (read out by TalkBack). */
@Composable
private fun Notices(state: MemoryBooksSettingsUiState.Ready) {
    val notice = when {
        !state.setup.settings.writable -> R.string.mb_settings_unchecked to BannerTone.Neutral
        state.saveFailed -> R.string.mb_settings_save_failed to BannerTone.Error
        else -> return
    }
    InlineBanner(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        tone = notice.second,
        actions = {}
    ) {
        Text(stringResource(notice.first), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MakingGroup(settings: MemoryBooksSettings, actions: MemoryBooksSettingsActions) {
    SettingsGroupHeader(stringResource(R.string.mb_settings_group_making), first = true)
    SettingSwitch(
        label = stringResource(R.string.mb_settings_review_memories),
        detail = stringResource(R.string.mb_settings_review_memories_detail),
        value = settings.reviewMemories,
        writable = settings.writable
    ) { actions.onSet(MemoryBooksSettingChange.ReviewMemories(it)) }
    SettingSwitch(
        label = stringResource(R.string.mb_settings_auto),
        detail = stringResource(R.string.mb_model_on_its_own),
        value = settings.autoMemories,
        writable = settings.writable
    ) { actions.onSet(MemoryBooksSettingChange.AutoMemories(it)) }
    if (settings.autoMemories == true) {
        SettingValue(stringResource(R.string.mb_settings_how_often), howOftenLabel(settings), settings.writable) {
            actions.onOpenPicker(MemoryBooksPicker.HowOften)
        }
    }
    SettingSwitch(
        label = stringResource(R.string.mb_settings_review_summaries),
        detail = stringResource(R.string.mb_settings_review_summaries_detail),
        value = settings.reviewSummaries,
        writable = settings.writable
    ) { actions.onSet(MemoryBooksSettingChange.ReviewSummaries(it)) }
    var info by rememberSaveable { mutableStateOf<MemoryBooksInfo?>(null) }
    SettingSwitch(
        label = stringResource(R.string.mb_settings_suggest_summaries),
        detail = stringResource(R.string.mb_settings_suggest_summaries_detail),
        value = settings.suggestSummaries,
        writable = settings.writable,
        info = { InfoIcon(stringResource(R.string.mb_settings_suggest_summaries_info), onClick = { info = MemoryBooksInfo.SuggestSummaries }) }
    ) { actions.onSet(MemoryBooksSettingChange.SuggestSummaries(it)) }
    SettingSwitch(
        label = stringResource(R.string.mb_settings_roll_back),
        detail = stringResource(R.string.mb_settings_roll_back_detail),
        value = settings.rollBack,
        writable = settings.writable,
        info = { InfoIcon(stringResource(R.string.mb_settings_roll_back_info), onClick = { info = MemoryBooksInfo.RollBack }) }
    ) { actions.onSet(MemoryBooksSettingChange.RollBack(it)) }
    info?.let { SettingInfoSheet(it, onDismiss = { info = null }) }
}

/** The switches with an info icon. */
private enum class MemoryBooksInfo { SuggestSummaries, RollBack }

@Composable
private fun SettingInfoSheet(info: MemoryBooksInfo, onDismiss: () -> Unit) = when (info) {
    MemoryBooksInfo.SuggestSummaries -> InfoSheet(
        title = stringResource(R.string.mb_settings_suggest_summaries),
        paragraphs = listOf(R.string.mb_settings_suggest_summaries_info_what, R.string.mb_settings_suggest_summaries_info_how)
            .map { AnnotatedString(stringResource(it)) },
        onDismiss = onDismiss,
        note = stringResource(R.string.mb_settings_suggest_summaries_info_note)
    )
    MemoryBooksInfo.RollBack -> InfoSheet(
        title = stringResource(R.string.mb_settings_roll_back),
        paragraphs = listOf(R.string.mb_settings_roll_back_info_what, R.string.mb_settings_roll_back_info_newest, R.string.mb_settings_roll_back_info_middle)
            .map { AnnotatedString(stringResource(it)) },
        onDismiss = onDismiss,
        note = stringResource(R.string.mb_settings_roll_back_info_note)
    )
}

@Composable
private fun HidingGroup(settings: MemoryBooksSettings, actions: MemoryBooksSettingsActions) {
    SettingsGroupHeader(stringResource(R.string.mb_settings_group_hiding))
    SettingValue(stringResource(R.string.mb_settings_hide), settings.hide?.let { hideLabel(it) }, settings.writable) {
        actions.onOpenPicker(MemoryBooksPicker.Hide)
    }
    SettingValue(stringResource(R.string.mb_settings_keep_visible), settings.keepVisible?.let { keepVisibleLabel(it) }, settings.writable) {
        actions.onOpenPicker(MemoryBooksPicker.KeepVisible)
    }
}

@Composable
private fun QualityGroup(settings: MemoryBooksSettings, actions: MemoryBooksSettingsActions) {
    SettingsGroupHeader(stringResource(R.string.mb_settings_group_quality))
    SettingValue(stringResource(R.string.mb_settings_earlier), settings.earlierMemories?.let { earlierMemoriesLabel(it) }, settings.writable) {
        actions.onOpenPicker(MemoryBooksPicker.EarlierMemories)
    }
    val maxLength = settings.maxLength?.let {
        stringResource(R.string.mb_settings_value_and_hint, maxLengthLabel(it), stringResource(R.string.mb_settings_max_length_hint))
    }
    SettingValue(stringResource(R.string.mb_settings_max_length), maxLength, settings.writable) {
        actions.onOpenPicker(MemoryBooksPicker.MaxLength)
    }
}

/** A switch; off with "Set in full SillyTavern" when its [value] can't be read or the version wasn't checked. */
@Composable
private fun SettingSwitch(
    label: String,
    detail: String,
    value: Boolean?,
    writable: Boolean,
    info: (@Composable () -> Unit)? = null,
    onChange: (Boolean) -> Unit
) {
    SwitchRow(
        label = label,
        supporting = if (value == null) stringResource(R.string.mb_settings_in_full) else detail,
        checked = value == true,
        enabled = value != null && writable,
        onCheckedChange = onChange,
        info = info,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

/** A value row; off with "Set in full SillyTavern" when its [value] can't be read or the version wasn't checked. */
@Composable
private fun SettingValue(title: String, value: String?, writable: Boolean, onClick: () -> Unit) {
    ValueRow(
        title = title,
        value = value ?: stringResource(R.string.mb_settings_in_full),
        enabled = value != null && writable,
        onClick = onClick
    )
}

/** "… · 2 on", "… · all off", or the row's plain line until the side prompts are read. */
@Composable
private fun sidePromptsStatus(on: Int?): String = when (on) {
    null -> stringResource(R.string.mb_settings_side_prompts_status_unknown)
    0 -> stringResource(R.string.mb_settings_side_prompts_status_none)
    else -> pluralStringResource(R.plurals.mb_settings_side_prompts_status, on, on)
}

@Composable
private fun profilesStatus(setup: MemoryBooksSetup): String {
    val name = setup.defaultProfile?.name.orEmpty()
    return pluralStringResource(R.plurals.mb_settings_profiles_status, setup.profiles.size, setup.profiles.size, name)
}

@Composable
private fun PickerSheet(picker: MemoryBooksPicker, settings: MemoryBooksSettings, actions: MemoryBooksSettingsActions) {
    when (picker) {
        MemoryBooksPicker.HowOften -> HowOftenSheet(settings, actions)
        MemoryBooksPicker.Hide -> ChoiceSheet(
            title = stringResource(R.string.mb_settings_hide),
            choices = HideAfterMemory.entries.map { Choice(it, hideLabel(it)) },
            selected = settings.hide,
            onPick = { actions.onSet(MemoryBooksSettingChange.Hide(it)) },
            onDismiss = actions.onClosePicker
        )
        MemoryBooksPicker.KeepVisible -> NumberSheet(
            R.string.mb_settings_keep_visible, MemoryBooksChoices.KEEP_VISIBLE, settings.keepVisible, { keepVisibleLabel(it) }, actions
        ) { MemoryBooksSettingChange.KeepVisible(it) }
        MemoryBooksPicker.EarlierMemories -> NumberSheet(
            R.string.mb_settings_earlier, MemoryBooksChoices.EARLIER_MEMORIES, settings.earlierMemories, { earlierMemoriesLabel(it) }, actions
        ) { MemoryBooksSettingChange.EarlierMemories(it) }
        MemoryBooksPicker.MaxLength -> NumberSheet(
            R.string.mb_settings_max_length, MemoryBooksChoices.MAX_LENGTH, settings.maxLength, { maxLengthLabel(it) }, actions,
            hint = R.string.mb_settings_max_length_hint
        ) { MemoryBooksSettingChange.MaxLength(it) }
    }
}

@Composable
private fun NumberSheet(
    @StringRes title: Int,
    values: List<Int>,
    current: Int?,
    label: @Composable (Int) -> String,
    actions: MemoryBooksSettingsActions,
    @StringRes hint: Int? = null,
    change: (Int) -> MemoryBooksSettingChange
) {
    ChoiceSheet(
        title = stringResource(title),
        choices = MemoryBooksChoices.withCurrent(values, current).map { Choice(it, label(it)) },
        selected = current,
        onPick = { actions.onSet(change(it)) },
        onDismiss = actions.onClosePicker,
        header = { hint?.let { SheetHint(stringResource(it)) } }
    )
}

/** How often: Messages or Tokens on top (saved at once, the sheet stays), then that kind's values. */
@Composable
private fun HowOftenSheet(settings: MemoryBooksSettings, actions: MemoryBooksSettingsActions) {
    val count = settings.autoCount ?: AutoMemoryCount.Messages
    val (values, current) = when (count) {
        AutoMemoryCount.Messages -> MemoryBooksChoices.AUTO_MESSAGES to settings.autoMessages
        AutoMemoryCount.Tokens -> MemoryBooksChoices.AUTO_TOKENS to settings.autoTokens
    }
    ChoiceSheet(
        title = stringResource(R.string.mb_settings_how_often),
        choices = MemoryBooksChoices.withCurrent(values, current).map { Choice(it, countLabel(it, count)) },
        selected = current,
        onPick = {
            actions.onSet(if (count == AutoMemoryCount.Messages) MemoryBooksSettingChange.AutoMessages(it) else MemoryBooksSettingChange.AutoTokens(it))
        },
        onDismiss = actions.onClosePicker,
        header = { CountSwitch(count) { if (it != count) actions.onSet(MemoryBooksSettingChange.Count(it)) } }
    )
}

internal fun previewSetup(settings: MemoryBooksSettings = previewSettings()) = MemoryBooksSetup(
    settings = settings,
    profiles = listOf(
        MemoryBooksProfile(0, "k0", "Current SillyTavern Settings", ProfileConnection.SameAsSillyTavern, null, null, "summary", true, false, null),
        MemoryBooksProfile(1, "k1", "Main", ProfileConnection.Provider("openrouter", "OpenRouter"), "deepseek-chat", 0.7, "comprehensive", false, false, null),
        MemoryBooksProfile(2, "k2", "Own server", ProfileConnection.OwnKey, null, null, "summary", false, false, ProfileLock.OwnKey)
    ),
    defaultIndex = 1,
    providers = listOf(ProfileConnection.Provider("openrouter", "OpenRouter"))
)

internal fun previewSettings(writable: Boolean = true) = MemoryBooksSettings(
    writable = writable, reviewMemories = true, autoMemories = true, autoCount = AutoMemoryCount.Messages, autoMessages = 50,
    autoTokens = 4000, reviewSummaries = false, hide = HideAfterMemory.UpToLastMemory, keepVisible = 2, earlierMemories = 0, maxLength = 4000,
    suggestSummaries = true, rollBack = false
)

@Preview(name = "Memory Books · light", showBackground = true)
@Preview(name = "Memory Books · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryBooksSettingsPreview() {
    TravelingTavernTheme { MemoryBooksSettingsContent(MemoryBooksSettingsUiState.Ready(previewSetup()), MemoryBooksSettingsActions()) }
}

/** A value of the wrong type (Keep newest visible) and a change that didn't save. */
@Preview(name = "Memory Books · unreadable", showBackground = true)
@Composable
private fun MemoryBooksSettingsUnreadablePreview() {
    val setup = previewSetup(previewSettings().copy(keepVisible = null, reviewSummaries = null))
    TravelingTavernTheme { MemoryBooksSettingsContent(MemoryBooksSettingsUiState.Ready(setup, saveFailed = true), MemoryBooksSettingsActions()) }
}

@Preview(name = "Memory Books · load failed", showBackground = true)
@Composable
private fun MemoryBooksSettingsFailedPreview() {
    TravelingTavernTheme { MemoryBooksSettingsContent(MemoryBooksSettingsUiState.LoadFailed, MemoryBooksSettingsActions()) }
}

@Preview(name = "Memory Books · off", showBackground = true)
@Composable
private fun MemoryBooksSettingsOffPreview() {
    TravelingTavernTheme { MemoryBooksSettingsContent(MemoryBooksSettingsUiState.Off, MemoryBooksSettingsActions()) }
}
