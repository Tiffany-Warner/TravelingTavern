package com.tiffles.travelingtavern.ui.settings.licenses

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Open-source licenses: the app's own AGPL notice first, then the third-party notices. */
@RunWith(AndroidJUnit4::class)
class LicensesContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private var backs = 0
    private var sourceOpens = 0

    private fun show() {
        composeRule.setContent {
            TravelingTavernTheme {
                LicensesContent(
                    notices = OpenSourceNotices.all,
                    onBack = { backs++ },
                    onOpenSource = { sourceOpens++ }
                )
            }
        }
    }

    @Test
    fun startsWithTheAppsOwnLicenseCopyrightAndNoWarranty() {
        show()

        val appLicense = composeRule.onNodeWithText(string(R.string.licenses_app_license)).fetchSemanticsNode()
        val firstNotice = composeRule.onNodeWithText(string(R.string.licenses_third_party)).fetchSemanticsNode()
        assertTrue(appLicense.boundsInRoot.top < firstNotice.boundsInRoot.top)
        composeRule.onNodeWithText(string(R.string.licenses_app_copyright)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.licenses_app_notice)).assertIsDisplayed()
    }

    @Test
    fun sourceLinkOpensTheSource() {
        show()

        composeRule.onNodeWithText(string(R.string.licenses_source)).performClick()
        assertEquals(1, sourceOpens)
    }

    @Test
    fun backLeaves() {
        show()

        composeRule.onNodeWithContentDescription(string(R.string.licenses_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun everyThirdPartyNoticeIsListed() {
        show()

        OpenSourceNotices.all.forEach { notice ->
            composeRule.onNodeWithText(notice.name).performScrollTo().assertIsDisplayed()
        }
    }

    /** License texts load on IO, which Compose's idle check doesn't wait for. */
    private fun awaitText(text: String) = composeRule.waitUntil(TEXT_TIMEOUT.inWholeMilliseconds) {
        composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun toggle(id: Int, name: String) {
        val label = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, name)
        composeRule.onNodeWithContentDescription(label).performScrollTo().performClick()
    }

    @Test
    fun theAegisIscLicenseShowsInFullAndHidesAgain() {
        show()
        val aegis = OpenSourceNotices.all.first { it.licenseName == "ISC License" }.name

        toggle(R.string.licenses_show_for, aegis)
        awaitText("Permission to use, copy, modify")

        listOf("Copyright (c) 2026", "Permission to use, copy, modify", "USE OR PERFORMANCE OF THIS SOFTWARE").forEach {
            composeRule.onNodeWithText(it, substring = true).assertExists()
        }
        toggle(R.string.licenses_hide_for, aegis)
        composeRule.onNodeWithText("Permission to use, copy, modify", substring = true).assertDoesNotExist()
    }

    @Test
    fun theCopiedLibrariesHaveTheirOwnNotices() {
        show()

        composeRule.onNodeWithText("Protocol Buffers (inside DataStore and Tink)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Public Suffix List (inside OkHttp)").performScrollTo().assertIsDisplayed()
        toggle(R.string.licenses_show_for, "Public Suffix List (inside OkHttp)")
        awaitText("Mozilla Public License, v. 2.0")
        composeRule.onNodeWithText("Mozilla Public License, v. 2.0", substring = true).assertExists()
    }

    private companion object {
        val TEXT_TIMEOUT = 5.seconds
    }
}
