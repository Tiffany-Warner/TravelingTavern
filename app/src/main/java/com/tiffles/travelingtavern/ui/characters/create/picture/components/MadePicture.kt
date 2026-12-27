package com.tiffles.travelingtavern.ui.characters.create.picture.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.ui.characters.create.picture.GeneratePictureActions
import com.tiffles.travelingtavern.ui.characters.create.picture.GeneratePictureUiState
import com.tiffles.travelingtavern.ui.chat.pictures.components.NoteUnderButton
import com.tiffles.travelingtavern.ui.chat.pictures.components.WideButton
import com.tiffles.travelingtavern.ui.chat.pictures.large.PictureArrows
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** A picture is being made. [isSlow]: for a minute already. */
@Composable
internal fun MakingPicture(isSlow: Boolean, onStop: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.own_picture_making),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Text(
            stringResource(if (isSlow) R.string.own_picture_slow else R.string.own_picture_keep_open),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        QuietButton(stringResource(R.string.own_picture_stop), enabled = true, onClick = onStop)
    }
}

/** The picture [shown], with arrows when there are more, and the way to another one. */
@Composable
internal fun MadePicture(state: GeneratePictureUiState, shown: OwnPicture, actions: GeneratePictureActions) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenHeight = maxHeight
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(contentAlignment = Alignment.BottomCenter) {
                WholePicture(shown, maxHeight = maxOf(screenHeight * PICTURE_PART, MIN_HEIGHT))
                if (state.pictures.size > 1) {
                    PictureArrows(state.index ?: 0, state.pictures.size, actions.onPrevious, actions.onNext, Modifier.padding(bottom = 16.dp))
                }
            }
            QuietButton(stringResource(R.string.own_picture_try_again), enabled = state.canMake, onClick = actions.onMake)
            NoteUnderButton(stringResource(if (state.isBusy) R.string.make_picture_busy else R.string.own_picture_try_again_cost))
        }
    }
}

/** [picture] in its own form, as large as fits in the width and [maxHeight]. */
@Composable
private fun WholePicture(picture: OwnPicture, maxHeight: Dp) {
    var ratio by remember(picture) { mutableFloatStateOf(TALL) }
    AsyncImage(
        model = picture.bytes,
        contentDescription = stringResource(R.string.own_picture_made),
        contentScale = ContentScale.Fit,
        onSuccess = { done -> done.painter.intrinsicSize.takeIf { it.isSpecified && it.width > 0f && it.height > 0f }?.let { ratio = it.width / it.height } },
        modifier = Modifier
            .heightIn(max = maxHeight)
            .aspectRatio(ratio)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )
}

@Composable
internal fun MadePictureBar(isTaking: Boolean, onUse: () -> Unit) = FormBottomBar {
    WideButton(stringResource(R.string.own_picture_use), enabled = !isTaking, onClick = onUse, isWorking = isTaking)
}

/** Room for the button under the picture, so it is seen without scrolling. */
private const val PICTURE_PART = 0.75f
private val MIN_HEIGHT = 240.dp
private const val TALL = 2f / 3f

@Preview(name = "Making · light", showBackground = true)
@Preview(name = "Making · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MakingPicturePreview() = TravelingTavernTheme { Surface { MakingPicture(isSlow = true, onStop = {}) } }
