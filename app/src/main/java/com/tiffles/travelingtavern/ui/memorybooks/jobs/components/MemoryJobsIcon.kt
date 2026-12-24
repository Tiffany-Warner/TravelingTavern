package com.tiffles.travelingtavern.ui.memorybooks.jobs.components

import android.content.res.Configuration
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The top bar's book icon with Memory Books' job count; nothing at all when [count] is 0. In the
 * error color when every job failed ([failedOnly]), so a failure that needs Retry stays in reach.
 * TalkBack reads "Memory jobs: *N*".
 */
@Composable
fun MemoryJobsIcon(count: Int, failedOnly: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val label = stringResource(R.string.memory_jobs_icon, count)
    IconButton(
        onClick = onClick,
        modifier = modifier.clearAndSetSemantics {
            contentDescription = label
            role = Role.Button
        }
    ) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = if (failedOnly) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    contentColor = if (failedOnly) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                ) { Text(count.toString()) }
            }
        ) {
            Icon(painterResource(R.drawable.ic_book_outline), contentDescription = null)
        }
    }
}

@Preview(name = "Jobs icon · light", showBackground = true)
@Preview(name = "Jobs icon · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MemoryJobsIconPreview() {
    TravelingTavernTheme {
        MemoryJobsIcon(count = 2, failedOnly = false, onClick = {})
    }
}

@Preview(name = "Jobs icon · failed", showBackground = true)
@Composable
private fun MemoryJobsIconFailedPreview() {
    TravelingTavernTheme {
        MemoryJobsIcon(count = 1, failedOnly = true, onClick = {})
    }
}
