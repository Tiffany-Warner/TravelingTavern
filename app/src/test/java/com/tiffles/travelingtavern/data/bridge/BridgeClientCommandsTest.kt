package com.tiffles.travelingtavern.data.bridge

import android.webkit.ValueCallback
import android.webkit.WebView
import com.tiffles.travelingtavern.data.session.CommandOrigin
import com.tiffles.travelingtavern.data.session.LeaseCheck
import com.tiffles.travelingtavern.data.session.LeaseGate
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.memorybooks.EditedSummary
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureWish
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureShape
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.SelfieDetails
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.domain.model.pictures.ShownPicture
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.VoiceQuality
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * What each command writes into the page, with a different value for every argument, so that two swapped ones show. Next to it
 * who asks: the lease check lets less through for what the app sends by itself than for a tap.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BridgeClientCommandsTest {

    private val webView: WebView = mockk()
    private val holder: WebViewHolder = mockk { every { webView } returns this@BridgeClientCommandsTest.webView }
    private val gate: LeaseGate = mockk()
    private val client = BridgeClient(holder, PageModeStore(), PageThemeStore(), gate)

    private val scripts = mutableListOf<String>()
    private var checkedAs: CommandOrigin? = null

    /** [call] is what the page is asked to run; [origin] how the lease check hears of it, null: not checked. */
    private class Command(val call: String, val origin: CommandOrigin?, val send: suspend BridgeClient.() -> Unit)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { gate.isOnlyWriter() } returns true
        coEvery { gate.check(any()) } answers {
            checkedAs = firstArg()
            LeaseCheck.Allowed
        }
        every { webView.evaluateJavascript(any(), any()) } answers {
            scripts += firstArg<String>()
            secondArg<ValueCallback<String>?>()?.onReceiveValue("true")
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Runs [commands] and shows only the ones that wrote something else than they should. */
    private fun assertSent(commands: List<Command>) = runTest {
        val wrong = commands.mapNotNull { command ->
            scripts.clear()
            checkedAs = null
            command.send(client)
            val expected = "${command.origin} ${script(command.call)}"
            val actual = "$checkedAs ${scripts.joinToString("\n")}"
            if (expected == actual) null else expected to actual
        }
        assertEquals(wrong.joinToString("\n") { it.first }, wrong.joinToString("\n") { it.second })
    }

    @Test
    fun `character commands are written into the page with the right arguments`() = assertSent(CHARACTERS)

    @Test
    fun `chat commands are written into the page with the right arguments`() = assertSent(CHATS)

    @Test
    fun `Scene and prompt commands are written into the page with the right arguments`() = assertSent(SCENE)

    @Test
    fun `voice commands are written into the page with the right arguments`() = assertSent(VOICES)

    @Test
    fun `picture commands are written into the page with the right arguments`() = assertSent(PICTURES)

    @Test
    fun `gallery and expression commands are written into the page with the right arguments`() = assertSent(GALLERY)

    @Test
    fun `lorebook and extension commands are written into the page with the right arguments`() = assertSent(LOREBOOKS)

    @Test
    fun `preset, connection and persona commands are written into the page with the right arguments`() = assertSent(CONNECTIONS)

    @Test
    fun `Memory Books commands are written into the page with the right arguments`() = assertSent(MEMORY_BOOKS)

    @Test
    fun `commands for the page's look are written into the page with the right arguments`() = assertSent(LOOKS)

    @Test
    fun `every command of BridgeClient is covered by this test`() {
        val names = Regex("""BridgeScript\.call\(\s*"(\w+)"""").findAll(File("src/main/java/com/tiffles/travelingtavern/data/bridge/BridgeClient.kt").readText())
            .map { it.groupValues[1] }.toSet()
        val all = CHARACTERS + CHATS + SCENE + VOICES + PICTURES + GALLERY + LOREBOOKS + CONNECTIONS + MEMORY_BOOKS + LOOKS
        assertEquals(emptySet<String>(), names - all.map { it.call.substringBefore('(') }.toSet())
    }

    private companion object {
        val CHAT = ChatRef("kai.png", "Kai - 1")
        val PICTURE = OpenPicture(CHAT, "date", "Kai", 1, listOf(ShownPicture("/one.png", "u1", "one"), ShownPicture("/two.png", "u2", "two")), 7, false)
        val NOTE = OwnVoiceNote(CHAT, messageId = 7, sendDate = "date", text = "old", isLatest = true, replyBy = "Kai")
        val FORM = VoiceServiceForm(VoiceQuality.Natural, "or/model", "or voices", "http://kokoro", "http://other", "other/model", "other voices")
        val FILE = JsonObject(mapOf("a" to JsonPrimitive(1)))

        fun script(call: String) = if (call.startsWith("lease.")) "window.__ttLease && window.__ttLease.${call.removePrefix("lease.")};" else "window.__ttBridge && window.__ttBridge.$call;"

        /** Started by a tap. */
        fun tap(call: String, send: suspend BridgeClient.() -> Unit) = Command(call, CommandOrigin.User, send)

        /** Sent by the app itself. */
        fun app(call: String, send: suspend BridgeClient.() -> Unit) = Command(call, CommandOrigin.App, send)

        /** Goes out without the lease check. */
        fun free(call: String, send: suspend BridgeClient.() -> Unit) = Command(call, null, send)

        val CHARACTERS = listOf(
            tap("""requestCharacters(true)""") { requestCharacters(fromServer = true) },
            tap("""createCharacter("r",{"name":"Kai","picture":"data:p"})""") { createCharacter("r", CharacterInput(mapOf("name" to "Kai"), "data:p")) },
            tap("""requestCharacterCard("r","kai.png")""") { requestCharacterCard("r", "kai.png") },
            tap("""updateCharacter("r","kai.png",{"name":"Kai"})""") { updateCharacter("r", "kai.png", CharacterInput(mapOf("name" to "Kai"))) },
            tap("""saveOtherGreetings("r","kai.png",["Hi","Hey"])""") { saveOtherGreetings("r", "kai.png", listOf("Hi", "Hey")) },
            tap("""deleteCharacter("r","kai.png")""") { deleteCharacter("r", "kai.png") },
            tap("""draftCharacter("r","system","prompt",40)""") { draftCharacter("r", "system", "prompt", 40) },
            free("""stopDraft("r")""") { stopDraft("r") },
            tap("""startImport("r","png")""") { startImport("r", "png") },
            free("""importPiece("r",2,"QUJD")""") { importPiece("r", 2, "QUJD") },
            tap("""sendImport("r",300)""") { sendImport("r", 300L) },
            free("""cancelImport("r")""") { cancelImport("r") },
            app("""requestCharacterIds("r")""") { requestCharacterIds("r") },
            app("""finishImport("r",["a.png","b.png"],true)""") { finishImport("r", listOf("a.png", "b.png"), late = true) }
        )

        val CHATS = listOf(
            app("""requestRecentChats()""") { requestRecentChats(CommandOrigin.App) },
            tap("""selectCharacter("r","kai.png","Kai - 1",true,false)""") { selectCharacter("r", "kai.png", "Kai - 1", reload = true, leaveUnsaved = false) },
            tap("""selectCharacter("r","kai.png",null,false,true)""") { selectCharacter("r", "kai.png", null, reload = false, leaveUnsaved = true) },
            app("""setAppState(true)""") { setAppState(foreground = true) },
            free("""setAppState(false)""") { setAppState(foreground = false) },
            app("""reloadChat(true,false)""") { reloadChat() },
            tap("""reloadChat(true,true)""") { reloadChat(CommandOrigin.User, onlyIfChanged = true) },
            free("""followPlace("kai.png","Kai - 1","place")""") { followPlace("kai.png", "Kai - 1", "place") },
            tap("""messageAction("r",7,"date","copy","kai.png")""") { messageAction("r", 7, "date", "copy", "kai.png") },
            tap("""regenerateReply("r","kai.png")""") { regenerateReply("r", "kai.png") },
            tap("""sendMessage("r","Hello","kai.png")""") { sendMessage("r", "Hello", "kai.png") },
            tap("""impersonate("r","kai.png")""") { impersonate("r", "kai.png") },
            tap("""finishEdit("r",true)""") { finishEdit("r", save = true) },
            tap("""stopGeneration()""") { stopGeneration() },
            free("""interruptReply()""") { interruptReply() },
            tap("""newChat("r",true,"kai.png")""") { newChat("r", deleteCurrent = true, characterId = "kai.png") },
            tap("""continueInNewChat("r","kai.png","Kai - 1","Hello",false)""") { continueInNewChat("r", "kai.png", "Kai - 1", "Hello", withMemories = false) },
            free("""leaveNewChat("r")""") { leaveNewChat("r") },
            tap("""deleteChat("r","kai.png","Kai - 1")""") { deleteChat("r", "kai.png", "Kai - 1") },
            app("""countTokens("r","text")""") { countTokens("r", "text") }
        )

        val SCENE = listOf(
            app("""requestMindRead()""") { requestMindRead() },
            tap("""setMindRead("r","kai.png","Kai - 1",true)""") { setMindRead("r", "kai.png", "Kai - 1", on = true) },
            tap("""writeScene("r","kai.png","Kai - 1","stir")""") { writeScene("r", "kai.png", "Kai - 1", "stir") },
            tap("""canWriteScene("r","kai.png","Kai - 1","side")""") { canWriteScene("r", "kai.png", "Kai - 1", "side") },
            app("""requestAppPrompts("r","scene")""") { requestAppPrompts("r", "scene") },
            tap("""saveAppPrompt("r","scene","mindRead","text",3)""") { saveAppPrompt("r", "scene", "mindRead", "text", every = 3) },
            tap("""saveAppPrompt("r","scene","stir","text",null)""") { saveAppPrompt("r", "scene", "stir", "text", every = null) },
            tap("""resetAppPrompt("r","scene","stir")""") { resetAppPrompt("r", "scene", "stir") },
            app("""requestRealTime("r","kai.png",true)""") { requestRealTime("r", "kai.png", fresh = true) },
            tap("""setRealTime("r","kai.png",{"a":1})""") { setRealTime("r", "kai.png", FILE) }
        )

        val VOICES = listOf(
            tap("""setVoiceService("r","phone")""") { setVoiceService("r", VoiceService.ThisPhone) },
            tap("""setVoiceService("r","none")""") { setVoiceService("r", VoiceService.None) },
            tap("""chooseServiceVoice("r","kai.png","amber")""") { chooseServiceVoice("r", "kai.png", "amber") },
            tap("""chooseServiceVoice("r",null,"amber")""") { chooseServiceVoice("r", null, "amber") },
            tap("""setAnswersInVoice("r","kai.png",true)""") { setAnswersInVoice("r", "kai.png", isOn = true) },
            tap("""connectVoiceService("r",{"service":"elevenlabs","key":"k","quality":"natural"})""") { connectVoiceService("r", VoiceService.ElevenLabs, FORM, "k") },
            tap("""connectVoiceService("r",{"service":"kokoro","key":"","address":"http://kokoro"})""") { connectVoiceService("r", VoiceService.Kokoro, FORM, "") },
            tap("""connectVoiceService("r",{"service":"openrouter","key":"k","model":"or/model","voices":"or voices"})""") {
                connectVoiceService("r", VoiceService.OpenRouter, FORM, "k")
            },
            tap("""connectVoiceService("r",{"service":"other","key":"k","address":"http://other","model":"other/model","voices":"other voices"})""") {
                connectVoiceService("r", VoiceService.Other, FORM, "k")
            },
            app("""requestVoiceList("r")""") { requestVoiceList("r") },
            app("""requestVoiceModels("r")""") { requestVoiceModels("r") },
            tap("""makeVoiceSample("r","amber")""") { makeVoiceSample("r", "amber") },
            free("""cancelVoiceRequest("r")""") { cancelVoiceRequest("r") },
            free("""voiceAudioPiece("r",2,"QUJD")""") { voiceAudioPiece("r", 2, "QUJD") },
            free("""voiceAudioDone("r",{"seconds":1.5,"wave":[1,2],"by":"amber"})""") { voiceAudioDone("r", VoiceNoteAbout(1.5, listOf(1, 2), "amber")) },
            free("""voiceAudioDone("r",null)""") { voiceAudioDone("r", null) },
            free("""voiceNotePiece("r",2,"QUJD")""") { voiceNotePiece("r", 2, "QUJD") },
            tap("""sendVoiceNote("r","kai.png","Kai - 1","words",{"seconds":1.5,"wave":[1,2]})""") { sendVoiceNote("r", CHAT, "words", VoiceNoteAbout(1.5, listOf(1, 2))) },
            free("""cancelVoiceNote("r")""") { cancelVoiceNote("r") },
            tap("""setTextService("r","groq","k")""") { setTextService("r", TextService.Groq, "k") },
            tap("""turnIntoText("r",2.5)""") { turnIntoText("r", 2500.milliseconds) },
            free("""cancelVoiceText("r")""") { cancelVoiceText("r") },
            tap("""fixVoiceNote("r","kai.png","Kai - 1",7,"date","new",true)""") { fixVoiceNote("r", NOTE, "new", wantsReply = true) },
            tap("""deleteVoiceNote("r","kai.png","Kai - 1",7,"date",true)""") { deleteVoiceNote("r", NOTE) },
            tap("""deleteVoiceNote("r","kai.png","Kai - 1",7,"date",false)""") { deleteVoiceNote("r", NOTE.copy(replyBy = null)) },
            free("""stopVoiceNote()""") { stopVoiceNote() }
        )

        val PICTURES = listOf(
            tap(
                """changePictureProfiles("r",{"put":{"id":"p1","name":"Mine","service":"google","model":"g/1","modelName":"One","takesPortrait":true,""" +
                    """"shape":"wide","style":"ink","answersText":true,"describer":"d1"},"key":"k"})"""
            ) {
                savePictureProfile("r", PictureProfile("p1", "Mine", PictureService.Google, PictureModel("g/1", "One", true, true), PictureShape.Wide, "ink", "d1"), "k")
            },
            tap("""changePictureProfiles("r",{"defaultId":"p1"})""") { setDefaultPictureProfile("r", "p1") },
            tap("""changePictureProfiles("r",{"remove":"p1","defaultId":"p2"})""") { deletePictureProfile("r", "p1", "p2") },
            tap("""changePictureProfiles("r",{"remove":"p1","defaultId":""})""") { deletePictureProfile("r", "p1", null) },
            tap("""changePictureChoice("r",{"selfieSetup":"check"})""") { setSelfieSetup("r", SelfieSetup.ChatAiChecked) },
            tap("""changePictureChoice("r",{"characterId":"kai.png","sendsWhenAsked":true})""") { setSendsPicturesWhenAsked("r", "kai.png", isOn = true) },
            tap("""changePictureChoice("r",{"characterId":"kai.png","looks":"tall"})""") { savePictureLooks("r", "kai.png", "tall") },
            app("""requestPictureModels("r","openrouter")""") { requestPictureModels("r", PictureService.OpenRouter) },
            tap(
                """makePicture("r","kai.png","Kai - 1",{"kind":"selfie","description":"d","isInIt":false,"isSent":true,"profileId":"p1",""" +
                    """"setUp":{"outfit":"coat","scene":"harbor","looks":"tall","position":"left","isOwn":true}})"""
            ) {
                makePicture("r", CHAT, PictureWish(PictureKind.Selfie, "p1", "d", isCharacterInIt = false, isAskedFor = true, SelfieDetails("coat", "harbor", "tall", "left", isOwn = true)))
            },
            tap("""makePicture("r","kai.png","Kai - 1",{"kind":"scene","description":"","isInIt":true,"isSent":false,"profileId":"p1"})""") {
                makePicture("r", CHAT, PictureWish(PictureKind.Scene, "p1"))
            },
            tap("""makeOwnPicture("r",{"profileId":"p1","shows":"a hat","style":"ink"})""") { makeOwnPicture("r", OwnPictureWish("a hat", "ink", "p1")) },
            free("""ownPicturePiece("r",2)""") { ownPicturePiece("r", 2) },
            free("""stopOwnPicture("r")""") { stopOwnPicture("r") },
            app("""dropPictureCheck("c1")""") { dropPictureCheck("c1") },
            tap("""changePicture("r","kai.png","Kai - 1",{"sendDate":"date","description":"new"})""") {
                changePicture("r", PictureToChange.InMessage(CHAT, "date", "Kai", "old"), "new")
            },
            tap("""changePicture("r","kai.png","Kai - 1",{"cardId":"c1","description":"new"})""") { changePicture("r", PictureToChange.Failed(CHAT, "c1", "Kai", "old"), "new") },
            tap("""showPicture("kai.png","Kai - 1","date","/two.png")""") { showPicture(PICTURE) },
            tap("""deletePicture("r","kai.png","Kai - 1","date","/two.png")""") { deletePicture("r", PICTURE) },
            app("""explainPicture("c1",["one","two"])""") { explainPicture("c1", listOf("one", "two")) }
        )

        val GALLERY = listOf(
            Command("""requestGallery("r","kai.png")""", CommandOrigin.Return) { requestGallery("r", "kai.png") },
            tap("""deleteFromGallery("r","/one.png")""") { deleteFromGallery("r", "/one.png") },
            Command("""requestExpressions("r","kai.png")""", CommandOrigin.Return) { requestExpressions("r", "kai.png") },
            tap("""requestExpressionsNamed("r","Kai")""") { requestExpressionsNamed("r", "Kai") },
            tap("""addExpression("r","kai.png","joy",300)""") { addExpression("r", "kai.png", "joy", 300) { true } },
            tap("""removeExpression("r","kai.png","joy",["/a.png","/b.png"])""") { removeExpression("r", "kai.png", "joy", listOf("/a.png", "/b.png")) },
            free("""watchEmotion({"characterId":"kai.png","isReady":true})""") { watchEmotion("kai.png", isReady = true) },
            free("""watchEmotion(null)""") { watchEmotion(null, isReady = true) },
            app("""prepareEmotions("r")""") { prepareEmotions("r") }
        )

        val LOREBOOKS = listOf(
            tap("""requestLorebooks()""") { requestLorebooks() },
            tap("""requestLorebook("r","Harbor")""") { requestLorebook("r", "Harbor") },
            tap("""createLorebook("r","Harbor")""") { createLorebook("r", "Harbor") },
            tap("""deleteLorebook("r","Harbor")""") { deleteLorebook("r", "Harbor") },
            tap("""requestDeletableLorebook("r","kai.png","Kai - 1")""") { requestDeletableLorebook("r", "kai.png", "Kai - 1") },
            tap("""deleteUnusedLorebook("r","Harbor")""") { deleteUnusedLorebook("r", "Harbor") },
            tap("""setLorebookGlobal("r","Harbor",true)""") { setLorebookGlobal("r", "Harbor", enabled = true) },
            tap("""requestChatLorebook("r","kai.png","Kai - 1")""") { requestChatLorebook("r", "kai.png", "Kai - 1") },
            tap("""setChatLorebook("r","kai.png","Kai - 1","Harbor")""") { setChatLorebook("r", "kai.png", "Kai - 1", "Harbor") },
            tap("""setChatLorebook("r","kai.png","Kai - 1",null)""") { setChatLorebook("r", "kai.png", "Kai - 1", null) },
            tap("""untiePrimaryLorebook("r","kai.png","Harbor")""") { untiePrimaryLorebook("r", "kai.png", "Harbor") },
            tap("""setCharacterLorebook("r","kai.png","Harbor",true)""") { setCharacterLorebook("r", "kai.png", "Harbor", tied = true) },
            tap("""addCardLorebook("r","kai.png",true)""") { addCardLorebook("r", "kai.png", again = true) },
            free("""stopCardLorebook()""") { stopCardLorebook() },
            tap(
                """saveLorebookEntry("r","Harbor",{"uid":4,"title":"Docks","keys":["dock","pier"],"content":"text","enabled":false},""" +
                    """{"uid":4,"title":"Quay","keys":["quay"],"content":"old","enabled":true})"""
            ) {
                saveLorebookEntry(
                    "r",
                    "Harbor",
                    LorebookEntryInput(4, "Docks", listOf("dock", "pier"), "text", enabled = false),
                    loaded = LorebookEntryInput(4, "Quay", listOf("quay"), "old", enabled = true)
                )
            },
            tap("""deleteLorebookEntry("r","Harbor",4,null)""") { deleteLorebookEntry("r", "Harbor", 4, loaded = null) },
            tap("""clearLorebookEntries("r","Harbor",[4,5])""") { clearLorebookEntries("r", "Harbor", listOf(4, 5)) },
            tap("""setLorebookPicture("r","Harbor",{"a":1})""") { setLorebookPicture("r", "Harbor", FILE) },
            tap("""setLorebookPhoto("r","Harbor","data:p")""") { setLorebookPhoto("r", "Harbor", "data:p") },
            tap("""importLorebook("r",3,"Harbor",12,true)""") { importLorebook("r", LorebookFile("file name", ByteArray(3), entryCount = 12, isCardFormat = true), "Harbor") },
            app("""requestLorebookImportOutcome("r","i1","Harbor")""") { requestLorebookImportOutcome("r", "i1", "Harbor") },
            tap("""installExtension("r",{"a":1})""") { installExtension("r", FILE) },
            tap("""updateExtension("r",{"a":1})""") { updateExtension("r", FILE) },
            tap("""uninstallExtension("r",{"a":1})""") { uninstallExtension("r", FILE) },
            free("""setExtensionReported(true)""") { setExtensionReported() }
        )

        val CONNECTIONS = listOf(
            app("""requestPresets()""") { requestPresets() },
            tap("""selectPreset("r","Mine","drop")""") { selectPreset("r", "Mine", "drop") },
            tap("""selectPreset("r","Mine",null)""") { selectPreset("r", "Mine", null) },
            tap("""renamePreset("r","Mine","Yours")""") { renamePreset("r", "Mine", "Yours") },
            app("""requestRenameOutcome("r","Mine","Yours")""") { requestRenameOutcome("r", "Mine", "Yours") },
            tap("""addPreset("r",300,"Mine",true)""") { addPreset("r", 300L, "Mine", useRules = true) },
            app("""requestAddOutcome("r","Mine",["a","b"],true)""") { requestAddOutcome("r", "Mine", listOf("a", "b"), useRules = true) },
            app("""requestPresetRules("r","Mine")""") { requestPresetRules("r", "Mine") },
            tap("""setPresetRules("r","Mine",true)""") { setPresetRules("r", "Mine", on = true) },
            app("""requestApiConnection()""") { requestApiConnection() },
            tap("""connectApi("r",{"api":"openai","source":"custom","type":"t","key":"k","url":"http://u","model":"m","unencrypted":true})""") {
                connectApi("r", ApiConnectInput("openai", "custom", "t", "k", "http://u", "m", unencrypted = true))
            },
            tap("""connectModel("r")""") { connectModel("r") },
            app("""requestApiModels("r")""") { requestApiModels("r") },
            tap("""setModel("r","m")""") { setModel("r", "m") },
            tap("""testMessage("r")""") { testMessage("r") },
            tap("""selectProfile("r","p1")""") { selectProfile("r", "p1") },
            tap("""selectProfile("r",null)""") { selectProfile("r", null) },
            tap("""createProfile("r","Mine")""") { createProfile("r", "Mine") },
            tap("""updateProfile("r")""") { updateProfile("r") },
            tap("""renameProfile("r","p1","Mine")""") { renameProfile("r", "p1", "Mine") },
            tap("""deleteProfile("r","p1")""") { deleteProfile("r", "p1") },
            app("""requestProfileName("r")""") { requestProfileName("r") },
            tap("""setAutoConnect("r",true)""") { setAutoConnect("r", enabled = true) },
            app("""requestPersonas(true)""") { requestPersonas(refreshPictures = true) },
            tap("""selectPersona("r","me.png",true)""") { selectPersona("r", "me.png", lockToChat = true) },
            tap("""requestPersona("r","me.png")""") { requestPersona("r", "me.png") },
            tap("""createPersona("r",{"name":"Sam","title":"T","description":"D","picture":"data:p"})""") { createPersona("r", PersonaInput("Sam", "T", "D", "data:p")) },
            tap("""savePersona("r","me.png",{"name":"Sam"})""") { savePersona("r", "me.png", PersonaInput("Sam")) },
            tap("""deletePersona("r","me.png")""") { deletePersona("r", "me.png") },
            tap("""setDefaultPersona("r","me.png",true)""") { setDefaultPersona("r", "me.png", isDefault = true) }
        )

        val MEMORY_BOOKS = listOf(
            tap("""answerMemoryPreview("r",3,"accept","Title","text",["a","b"])""") { answerMemoryPreview("r", 3, "accept", "Title", "text", listOf("a", "b")) },
            tap("""answerSummaryPreview("r",3,"accept",[{"index":1,"title":"Title","content":"text","keywords":["a"],"keep":false}])""") {
                answerSummaryPreview("r", 3, "accept", listOf(EditedSummary(1, "Title", "text", listOf("a"), keep = false)))
            },
            tap("""answerMemoryQuestion("r",3,"lorebook","Harbor")""") { answerMemoryQuestion("r", 3, "lorebook", "Harbor") },
            tap("""answerMemoryQuestion("r",4,"later",null)""") { answerMemoryQuestion("r", 4, "later", null) },
            tap("""cancelMemoryJob("r","j1")""") { cancelMemoryJob("r", "j1") },
            tap("""retryMemoryJob("r","j1")""") { retryMemoryJob("r", "j1") },
            app("""requestChatDisplay("r")""") { requestChatDisplay("r") },
            tap("""setChatDisplay("r",true,false,false)""") { setChatDisplay("r", line = true, jumpButton = false, clipButton = false) },
            tap("""setChatDisplay("r",false,true,false)""") { setChatDisplay("r", line = false, jumpButton = true, clipButton = false) },
            app("""requestMemoryBooksSettings("r")""") { requestMemoryBooksSettings("r") },
            app("""requestMemoryPrompts("r")""") { requestMemoryPrompts("r") },
            tap("""saveMemoryPrompt("r","key","Name","text","old text","Old name")""") { saveMemoryPrompt("r", "key", "Name", "text", "old text", "Old name") },
            tap("""copyMemoryPrompt("r","key","Name","text")""") { copyMemoryPrompt("r", "key", "Name", "text") },
            app("""awaitReloadable("r")""") { awaitReloadable("r") },
            tap("""restoreMemoryPrompts("r",{"a":1})""") { restoreMemoryPrompts("r", FILE) },
            tap("""deleteMemoryPrompt("r","key")""") { deleteMemoryPrompt("r", "key") },
            app("""requestSidePrompts("r")""") { requestSidePrompts("r") },
            tap("""saveSidePrompt("r","key","Name","prompt","format","Old name","old prompt","old format")""") {
                saveSidePrompt("r", "key", "Name", "prompt", "format", "Old name", "old prompt", "old format")
            },
            tap("""setSidePromptEnabled("r","key",true,false)""") { setSidePromptEnabled("r", "key", enabled = true, useCommand = false) },
            tap("""restoreSidePrompts("r",{"a":1})""") { restoreSidePrompts("r", FILE) },
            tap("""setMemoryBooksSetting("r","autoCreate",true)""") { setMemoryBooksSetting("r", "autoCreate", JsonPrimitive(true)) },
            tap("""saveMemoryBooksProfile("r",2,"key",{"a":1},true)""") { saveMemoryBooksProfile("r", 2, "key", FILE, makeDefault = true) },
            tap("""createMemoryBooksProfile("r",2,"key",{"a":1},true)""") { createMemoryBooksProfile("r", 2, "key", FILE, makeDefault = true) },
            tap("""setDefaultMemoryBooksProfile("r",2,"key")""") { setDefaultMemoryBooksProfile("r", 2, "key") },
            tap("""deleteMemoryBooksProfile("r",2,"key")""") { deleteMemoryBooksProfile("r", 2, "key") },
            free("""startPicking("First","Last")""") { startPicking("First", "Last") },
            free("""showPicked(2,9,[[0,1],[4,5]])""") { showPicked(2, 9, listOf(0..1, 4..5)) },
            free("""showPicked(null,null,[])""") { showPicked(null, null, emptyList()) },
            free("""stopPicking()""") { stopPicking() },
            tap("""makeMemory("r",2,9)""") { makeMemory("r", 2, 9) },
            tap("""makeMemory("r",null,null)""") { makeMemory("r", null, null) },
            app("""requestMemoryBook("r","kai.png","Kai - 1")""") { requestMemoryBook("r", "kai.png", "Kai - 1") },
            app("""requestSummarySources("r","kai.png","Kai - 1")""") { requestSummarySources("r", "kai.png", "Kai - 1") },
            tap("""makeSummary("r",{"a":1})""") { makeSummary("r", FILE) },
            tap("""setSummaryMinimum("r",1,5)""") { setSummaryMinimum("r", tier = 1, minimum = 5) },
            app("""requestMemories("r","Harbor")""") { requestMemories("r", "Harbor") }
        )

        val LOOKS = listOf(
            free("""setClean(true)""") { setCleanMode(true) },
            free("""setTextScale(1.2)""") { setTextScale(1.2) },
            free("""setShowEmotions(true)""") { setShowEmotions(true) },
            free("""setVisualNovel({"immersion":true,"full":false,"top":320,"tint":"#112233","typing":true})""") {
                setVisualNovel(PageVisualNovel(immersion = true, full = false, top = 320, tint = "#112233", typing = true))
            },
            free("""setChatBackground(true)""") { setChatBackground(true) },
            free("""setVisualNovel(null)""") { setVisualNovel(null) },
            free("""setTheme({"dark":true,"colors":{"text":"#ffffff"}})""") { setPageTheme(PageTheme(dark = true, colors = mapOf("text" to "#ffffff"))) },
            free("lease.useHere()") { useHere() },
            free("lease.onForeground()") { onForeground() },
            free("lease.refresh()") { leaseAction("refresh") }
        )
    }
}
