package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceQuality
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceSetup
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceMapperTest {

    private val form = VoiceServiceForm(
        quality = VoiceQuality.Natural,
        model = "router model",
        modelVoices = "router voices",
        kokoroAddress = "kokoro address",
        otherAddress = "other address",
        otherModel = "other model",
        otherVoices = "other voices"
    )

    private fun sent(service: VoiceService) = form.toJson(service, "k").mapValues { it.value.jsonPrimitive.content }

    @Test
    fun `Connect gets the fields of its own service only`() {
        assertEquals(mapOf("service" to "elevenlabs", "key" to "k", "quality" to "natural"), sent(VoiceService.ElevenLabs))
        assertEquals(mapOf("service" to "kokoro", "key" to "k", "address" to "kokoro address"), sent(VoiceService.Kokoro))
        assertEquals(
            mapOf("service" to "openrouter", "key" to "k", "model" to "router model", "voices" to "router voices"),
            sent(VoiceService.OpenRouter)
        )
        assertEquals(
            mapOf("service" to "other", "key" to "k", "address" to "other address", "model" to "other model", "voices" to "other voices"),
            sent(VoiceService.Other)
        )
    }

    @Test
    fun `an error the app doesn't know, or none, is just a failure`() {
        assertEquals(VoiceFailure.NoKey, voiceFailureOf("noKey"))
        assertEquals(VoiceFailure.Failed, voiceFailureOf("a new one"))
        assertEquals(VoiceFailure.Failed, voiceFailureOf(null))
    }

    @Test
    fun `every setting the page reports arrives in its own place`() {
        val message = BridgeMessage.VoiceSettings(
            service = "openrouter",
            quality = "natural",
            model = "router model",
            modelVoices = "router voices",
            kokoroAddress = "kokoro address",
            otherAddress = "other address",
            otherModel = "other model",
            otherVoices = "other voices",
            hasElevenLabsKey = true,
            hasOpenRouterKey = false,
            otherKeyAddress = "key address",
            everyone = "a",
            characters = mapOf("Theo.png" to "b"),
            canAct = true,
            canDirect = true,
            answersInVoice = listOf("Theo.png")
        )
        val expected = VoiceSettings(
            setup = VoiceSetup(VoiceService.OpenRouter, form),
            choices = VoiceChoices("a", mapOf("Theo.png" to "b")),
            hasElevenLabsKey = true,
            hasOpenRouterKey = false,
            otherKeyAddress = "key address",
            canAct = true,
            canDirect = true,
            answersInVoice = setOf("Theo.png")
        )
        assertEquals(expected, message.toDomain())
        assertEquals(VoiceQuality.Fast, message.copy(quality = "new one").toDomain().setup.form.quality)
    }
}
