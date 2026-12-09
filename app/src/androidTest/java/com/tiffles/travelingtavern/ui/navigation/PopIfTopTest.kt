package com.tiffles.travelingtavern.ui.navigation

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A second close from a screen that already left must not also close the screen under it. */
@RunWith(AndroidJUnit4::class)
class PopIfTopTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var navController: TestNavHostController

    private fun onMain(block: () -> Unit) {
        composeRule.runOnUiThread(block)
        composeRule.waitForIdle()
    }

    @Test
    fun aSecondCloseFromTheSameScreenIsIgnored() {
        composeRule.setContent {
            navController = TestNavHostController(InstrumentationRegistry.getInstrumentation().targetContext)
                .apply { navigatorProvider.addNavigator(ComposeNavigator()) }
            NavHost(navController = navController, startDestination = LIST) {
                composable(LIST) {}
                composable(DETAIL) {}
                composable(EDITOR) {}
            }
        }
        lateinit var editor: NavBackStackEntry
        onMain {
            navController.navigate(DETAIL)
            navController.navigate(EDITOR)
            editor = checkNotNull(navController.currentBackStackEntry)
        }

        onMain { navController.popIfTop(editor) }
        onMain { navController.popIfTop(editor) }

        assertEquals(DETAIL, navController.currentDestination?.route)
    }

    private companion object {
        const val LIST = "list"
        const val DETAIL = "detail"
        const val EDITOR = "editor"
    }
}
