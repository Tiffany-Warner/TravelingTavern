package com.tiffles.travelingtavern.ui.gallery.components

import android.content.res.Configuration
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureActions
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureFrame
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureStatus
import com.tiffles.travelingtavern.ui.chat.pictures.large.PictureArrows
import com.tiffles.travelingtavern.ui.chat.pictures.large.ZoomablePicture
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.launch

/** The gallery's large view: [open] of [pictures], with the others a swipe or an arrow away. [onShown]: another one shows now. */
@Composable
internal fun GalleryPager(
    pictures: List<GalleryPicture>,
    open: GalleryPicture,
    status: LargePictureStatus,
    actions: LargePictureActions,
    onShown: (GalleryPicture) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    // The count, the keys and the pages all read this one, so that a longer list never meets the old count or the old keys.
    val now by rememberUpdatedState(pictures)
    // Not saved: after a restart of the app the page shows, and a tap there says which picture is next.
    val pager = remember { PagerState(currentPage = pictures.indexOf(open).coerceAtLeast(0)) { now.size } }
    ReportShown(pager, pictures, onShown)
    LargePictureFrame(status, actions, stringResource(R.string.gallery_delete_message), snackbarHostState) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pageHeight = maxHeight
            // The arrows stand on the picture that shows, and stay where they are until the next one is loaded.
            var pictureHeight by remember(pageHeight) { mutableStateOf(pageHeight) }
            LargePages(pager, { now }, pageHeight, onHeight = { pictureHeight = it })
            if (pictures.size > 1) {
                val under = (pageHeight - pictureHeight).coerceAtLeast(0.dp) / 2
                Arrows(pager, pictures.size, Modifier.align(Alignment.BottomCenter).padding(bottom = under + 16.dp))
            }
        }
    }
}

/** The pages. [onHeight]: how high the one that shows is. */
@Composable
private fun LargePages(pager: PagerState, pictures: () -> List<GalleryPicture>, height: Dp, onHeight: (Dp) -> Unit) {
    var isZoomed by remember { mutableStateOf(false) }
    var hasTwoFingers by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    // A second finger in the middle of a swipe ends the swipe between two pictures.
    LaunchedEffect(hasTwoFingers) { if (!hasTwoFingers && pager.currentPageOffsetFraction != 0f) pager.animateScrollToPage(pager.currentPage) }
    HorizontalPager(
        state = pager,
        key = { pictures()[it].file },
        // One finger moves a zoomed picture, and two fingers zoom.
        userScrollEnabled = !isZoomed && !hasTwoFingers,
        modifier = Modifier.fillMaxSize().onTwoFingers { hasTwoFingers = it }
    ) { index ->
        val isShown = pager.currentPage == index
        var ownHeight by remember { mutableStateOf<Dp?>(null) }
        var isLarger by remember { mutableStateOf(false) }
        LaunchedEffect(isShown, ownHeight) { ownHeight?.takeIf { isShown }?.let(onHeight) }
        LaunchedEffect(isShown, isLarger) { if (isShown) isZoomed = isLarger }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val now = pictures()
            ZoomablePicture(
                // A page that is on its way out can be past the end.
                url = now.getOrNull(index)?.url.orEmpty(),
                description = stringResource(R.string.gallery_picture, index + 1, now.size),
                maxHeight = height,
                modifier = Modifier.onSizeChanged { ownHeight = with(density) { it.height.toDp() } },
                onZoomed = { isLarger = it }
            )
        }
    }
}

@Composable
private fun Arrows(pager: PagerState, count: Int, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val goTo = { page: Int -> if (page in 0 until count) scope.launch { pager.animateScrollToPage(page) } }
    PictureArrows(
        index = pager.currentPage.coerceAtMost(count - 1),
        count = count,
        onPrevious = { goTo(pager.targetPage - 1) },
        onNext = { goTo(pager.targetPage + 1) },
        modifier = modifier
    )
}

@Composable
private fun ReportShown(pager: PagerState, pictures: List<GalleryPicture>, onShown: (GalleryPicture) -> Unit) {
    val now by rememberUpdatedState(pictures)
    val shown by rememberUpdatedState(onShown)
    LaunchedEffect(pager) { snapshotFlow { now.getOrNull(pager.currentPage) }.collect { picture -> picture?.let(shown) } }
}

/** Tells when a second finger comes down, before anything under it takes the touch, and when all are up again. */
private fun Modifier.onTwoFingers(tell: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        var isTold = false
        do {
            val fingers = awaitPointerEvent(PointerEventPass.Initial).changes.count { it.pressed }
            if (fingers > 1 && !isTold) {
                isTold = true
                tell(true)
            }
        } while (fingers > 0)
        if (isTold) tell(false)
    }
}

@Preview(name = "Large · light", showBackground = true)
@Preview(name = "Large · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun GalleryPagerPreview() {
    val pictures = List(3) { GalleryPicture("$it", "$it", "") }
    TravelingTavernTheme { GalleryPager(pictures, pictures[1], LargePictureStatus(), LargePictureActions(), {}, remember { SnackbarHostState() }) }
}
