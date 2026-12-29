package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.characters.create.CardLorebookOffer
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Right after an import: whether to add the lorebook the card brought. Closing it any way means Not now. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardLorebookSheet(offer: CardLorebookOffer, characterName: String, onAdd: () -> Unit, onNotNow: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onNotNow,
        sheetState = rememberExpandedSheetState(),
        sheetGesturesEnabled = !offer.isAdding,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = !offer.isAdding,
            shouldDismissOnClickOutside = !offer.isAdding
        )
    ) {
        CardLorebookContent(offer, characterName, onAdd, onNotNow)
    }
}

/** What [CardLorebookSheet] holds. */
@Composable
fun CardLorebookContent(offer: CardLorebookOffer, characterName: String, onAdd: () -> Unit, onNotNow: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CharacterSavedLine(characterName)
        Text(
            stringResource(R.string.card_lorebook_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            pluralStringResource(R.plurals.card_lorebook_question, offer.entries, offer.entries, characterName),
            style = MaterialTheme.typography.bodyLarge
        )
        if (offer.hasFailed) {
            ErrorLine(
                stringResource(R.string.card_lorebook_failed),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        Button(onClick = onAdd, enabled = !offer.isAdding, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            if (offer.isAdding) AddingSpinner() else Text(stringResource(R.string.card_lorebook_add))
        }
        SheetOutlinedButton(stringResource(R.string.card_lorebook_not_now), onClick = onNotNow, enabled = !offer.isAdding)
    }
}

@Composable
private fun AddingSpinner() {
    val adding = stringResource(R.string.card_lorebook_adding)
    Box(Modifier.semantics { contentDescription = adding }) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CardLorebookPreview() = OfferPreview(CardLorebookOffer(entries = 12))

@Preview(name = "Adding", showBackground = true)
@Composable
private fun CardLorebookAddingPreview() = OfferPreview(CardLorebookOffer(entries = 1, isAdding = true))

@Preview(name = "Failed", showBackground = true)
@Composable
private fun CardLorebookFailedPreview() = OfferPreview(CardLorebookOffer(entries = 12, hasFailed = true))

@Composable
private fun OfferPreview(offer: CardLorebookOffer) {
    TravelingTavernTheme { Surface { CardLorebookContent(offer, "Juniper Hale", onAdd = {}, onNotNow = {}) } }
}
