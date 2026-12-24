package com.tiffles.travelingtavern.ui.memorybooks.jobs.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.components.BannerTone
import com.tiffles.travelingtavern.ui.components.InlineBanner
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.memorybooks.jobs.MemoryJobNotice
import com.tiffles.travelingtavern.ui.memorybooks.summaries.withArticleRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * "Making a memory for this chat" (or for *name*, or another chat; or "An Arc is being made …") with
 * the messages, "You can keep chatting" and "Keep the app open until it's done". Neutral: nothing is
 * wrong. ✕ closes it for this job.
 */
@Composable
fun MemoryJobNoticeBanner(notice: MemoryJobNotice, onClose: () -> Unit, modifier: Modifier = Modifier) {
    InlineBanner(
        tone = BannerTone.Neutral,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        actions = {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.memory_job_notice_close))
            }
        }
    ) {
        Column {
            Text(text = noticeTitle(notice), style = MaterialTheme.typography.titleSmall)
            Text(
                text = noticeBody(notice),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun noticeTitle(notice: MemoryJobNotice): String =
    notice.summary?.let { summaryTitle(notice, stringResource(it.withArticleRes())) } ?: memoryTitle(notice)

@Composable
private fun summaryTitle(notice: MemoryJobNotice, summary: String): String = when {
    notice.isHere -> stringResource(R.string.memory_job_notice_summary_here, summary)
    notice.characterName.isBlank() -> stringResource(R.string.memory_job_notice_summary_unnamed, summary)
    else -> stringResource(R.string.memory_job_notice_summary_other, summary, notice.characterName)
}

@Composable
private fun memoryTitle(notice: MemoryJobNotice): String = when {
    notice.isHere -> stringResource(R.string.memory_job_notice_here)
    notice.characterName.isBlank() -> stringResource(R.string.memory_job_notice_unnamed)
    else -> stringResource(R.string.memory_job_notice_other, notice.characterName)
}

@Composable
private fun noticeBody(notice: MemoryJobNotice): String {
    val first = notice.firstMessage
    val last = notice.lastMessage
    return if (first != null && last != null) stringResource(R.string.memory_job_notice_range, first, last)
    else stringResource(R.string.memory_job_notice_body)
}

@Preview(name = "Notice · light", showBackground = true)
@Preview(name = "Notice · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryJobNoticeBannerPreview() {
    TravelingTavernTheme {
        MemoryJobNoticeBanner(
            notice = MemoryJobNotice(jobId = "1", isHere = true, characterName = "", firstMessage = 14, lastMessage = 15),
            onClose = {}
        )
    }
}

@Preview(name = "Summary notice", showBackground = true)
@Composable
private fun SummaryJobNoticeBannerPreview() {
    TravelingTavernTheme {
        MemoryJobNoticeBanner(
            notice = MemoryJobNotice("2", isHere = true, characterName = "", firstMessage = null, lastMessage = null, summary = SummaryKind.Arc),
            onClose = {}
        )
    }
}
