package com.tiffles.travelingtavern.data.bridge

import android.content.Context
import android.webkit.WebView
import androidx.webkit.WebViewFeature
import com.tiffles.travelingtavern.data.lifecycle.AppForegroundTracker
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

class BridgeInstallerTest {

    private val context: Context = mockk { every { assets.open(any()) } answers { "".byteInputStream() } }
    private val foreground: AppForegroundTracker = mockk { every { isForeground } returns MutableStateFlow(true) }
    private val pageTheme = PageThemeStore()
    private val installer = BridgeInstaller(context, mockk(relaxed = true), PageModeStore(), pageTheme, foreground)
    private val webView: WebView = mockk(relaxed = true)

    @Before
    fun setUp() {
        mockkStatic(WebViewFeature::class)
        every { WebViewFeature.isFeatureSupported(any()) } returns true
    }

    @After
    fun tearDown() = unmockkStatic(WebViewFeature::class)

    private fun scriptsRun(): List<String> {
        val scripts = mutableListOf<String>()
        verify { webView.evaluateJavascript(capture(scripts), any()) }
        return scripts
    }

    @Test
    fun `the text size and whether emotions show go to the page with every load`() {
        pageTheme.textScale = 1.2
        pageTheme.showsEmotions = true
        installer.injectScripts(webView)
        installer.injectScripts(webView)

        assertEquals(2, scriptsRun().count { "__ttBridge.setTextScale(1.2);" in it })
        assertEquals(2, scriptsRun().count { "__ttBridge.setShowEmotions(true);" in it })
    }

    @Test
    fun `a text size that isn't read yet and visual novel mode that is off aren't sent`() {
        installer.injectScripts(webView)

        val script = scriptsRun().single()
        assertFalse("setTextScale" in script)
        assertFalse("setVisualNovel" in script)
        assertFalse("setChatBackground" in script)
    }

    @Test
    fun `visual novel mode's look goes to the page with every load, once the page has the theme`() {
        pageTheme.visualNovel = PageVisualNovel(immersion = true, full = false, top = 232, tint = "#1e1428")
        installer.injectScripts(webView)
        installer.injectScripts(webView)

        val call = """__ttBridge.setVisualNovel({"immersion":true,"full":false,"top":232,"tint":"#1e1428","typing":false});"""
        assertEquals(2, scriptsRun().count { call in it })
    }

    @Test
    fun `the app's own background goes to the page with every load`() {
        pageTheme.hasChatBackground = true
        installer.injectScripts(webView)
        installer.injectScripts(webView)
        assertEquals(2, scriptsRun().count { "__ttBridge.setChatBackground(true);" in it })
    }
}
