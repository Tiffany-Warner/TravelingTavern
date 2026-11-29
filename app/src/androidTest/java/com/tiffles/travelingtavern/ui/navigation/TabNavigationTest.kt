package com.tiffles.travelingtavern.ui.navigation

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Back between tabs (review N1): Back from any tab lands on Chats, and Back on Chats leaves the
 * app. Drives the app's own [navigateToTab] and [leaveConnectAfterSave] on a graph with the same
 * shape as `TravelingTavernNavHost` (a nested graph per tab, Connect beside them), for a normal
 * launch straight to Chats and a first launch through Connect.
 */
@RunWith(AndroidJUnit4::class)
class TabNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var navController: TestNavHostController

    private fun launch(startDestination: String) {
        composeRule.setContent {
            navController = TestNavHostController(InstrumentationRegistry.getInstrumentation().targetContext)
                .apply { navigatorProvider.addNavigator(ComposeNavigator()) }
            NavHost(navController = navController, startDestination = startDestination) {
                TopLevelTab.entries.forEach { tab ->
                    navigation(startDestination = tab.rootRoute(), route = tab.graphRoute) {
                        composable(tab.rootRoute()) {}
                    }
                }
                composable(Routes.FullScreen.CONNECT) {}
            }
        }
        if (startDestination == Routes.FullScreen.CONNECT) onMain { navController.leaveConnectAfterSave() }
    }

    private fun TopLevelTab.rootRoute(): String = when (graphRoute) {
        Routes.Tab.CHATS -> Routes.Tab.CHATS_ROOT
        Routes.Tab.CHARACTERS -> Routes.Tab.CHARACTERS_ROOT
        Routes.Tab.LOREBOOKS -> Routes.Tab.LOREBOOKS_ROOT
        else -> Routes.Tab.SETTINGS_ROOT
    }

    private fun onMain(block: () -> Unit) {
        composeRule.runOnUiThread(block)
        composeRule.waitForIdle()
    }

    private fun goTo(tab: TopLevelTab) = onMain { navController.navigateToTab(tab) }

    /** Back as the system Back does it; false means nothing was left to pop (the app closes). */
    private fun back(): Boolean {
        var popped = false
        onMain { popped = navController.popBackStack() }
        return popped
    }

    private fun currentRoute(): String? = navController.currentDestination?.route

    private fun assertBackLandsOnChats() {
        assertEquals(true, back())
        assertEquals(Routes.Tab.CHATS_ROOT, currentRoute())
        assertFalse("Back on Chats should leave the app", back())
    }

    @Test
    fun chatsLorebooksSettingsBack_landsOnChats() {
        launch(Routes.Tab.CHATS)
        goTo(TopLevelTab.LOREBOOKS)
        goTo(TopLevelTab.SETTINGS)
        assertBackLandsOnChats()
    }

    @Test
    fun settingsBack_landsOnChats() {
        launch(Routes.Tab.CHATS)
        goTo(TopLevelTab.SETTINGS)
        assertBackLandsOnChats()
    }

    @Test
    fun secondTabSwitchBack_landsOnChats() {
        launch(Routes.Tab.CHATS)
        goTo(TopLevelTab.CHARACTERS)
        goTo(TopLevelTab.CHATS)
        goTo(TopLevelTab.SETTINGS)
        assertBackLandsOnChats()
    }

    @Test
    fun afterConnect_chatsLorebooksSettingsBack_landsOnChats() {
        launch(Routes.FullScreen.CONNECT)
        assertEquals(Routes.Tab.CHATS_ROOT, currentRoute())
        goTo(TopLevelTab.LOREBOOKS)
        goTo(TopLevelTab.SETTINGS)
        assertBackLandsOnChats()
    }

    @Test
    fun afterConnect_settingsBack_landsOnChats() {
        launch(Routes.FullScreen.CONNECT)
        goTo(TopLevelTab.SETTINGS)
        assertBackLandsOnChats()
    }
}
