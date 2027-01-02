package com.tiffles.travelingtavern.domain.usecase.lorebooks

import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookStatus
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookTie
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class GetLorebooksUseCaseTest {

    private val lorebooks = FakeLorebookRepository()
    private val characters = FakeCharacterRepository()
    private val getLorebooks = GetLorebooksUseCase(lorebooks, characters)

    @Test
    fun `there is no list until both the lorebooks and the characters are known`() = runTest {
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria"))
        assertNull(getLorebooks().first())

        lorebooks.lorebooks.value = null
        characters.characters.value = emptyList()
        assertNull(getLorebooks().first())
    }

    @Test
    fun `lorebooks are sorted by name`() = runTest {
        lorebooks.lorebooks.value = listOf(lorebook("zeta"), lorebook("Alpha"), lorebook("beta"))
        characters.characters.value = emptyList()

        assertEquals(listOf("Alpha", "beta", "zeta"), getLorebooks().first()!!.map { it.lorebook.name })
    }

    @Test
    fun `attached characters are resolved by name and unknown IDs dropped`() = runTest {
        val seraphina = character("Seraphina")
        val bob = character("Bob")
        characters.characters.value = listOf(seraphina, bob)
        lorebooks.lorebooks.value = listOf(lorebook("Eldoria", characterIds = listOf(seraphina.id, "gone.png", bob.id)))

        val card = getLorebooks().first()!!.single()

        assertEquals(listOf(bob, seraphina), card.characters)
        assertEquals(LorebookStatus.Characters(first = bob, others = 1), card.status)
    }

    @Test
    fun `a tie says which characters have the lorebook as Primary, and leaves out characters that are gone`() = runTest {
        val mara = character("Mara")
        val elias = character("Elias")
        characters.characters.value = listOf(mara, elias)
        lorebooks.lorebooks.value = listOf(
            lorebook("Eldoria", characterIds = listOf(mara.id, elias.id, "gone.png"), primaryCharacterIds = listOf(mara.id, "gone.png"))
        )

        val ties = getLorebooks().first()!!.single().ties

        assertEquals(listOf(LorebookTie(elias, isPrimary = false), LorebookTie(mara, isPrimary = true)), ties)
    }

    @Test
    fun `a lorebook shows as on for all chats first, then by its characters, then its personas, else as not in use`() = runTest {
        val bob = character("Bob")
        characters.characters.value = listOf(bob)
        lorebooks.lorebooks.value = listOf(
            lorebook("A", global = true, characterIds = listOf(bob.id)),
            lorebook("B", characterIds = listOf(bob.id), personaNames = listOf("Me")),
            lorebook("C", personaNames = listOf("Me")),
            lorebook("D")
        )

        val statuses = getLorebooks().first()!!.map { it.status }

        assertEquals(
            listOf(LorebookStatus.Global, LorebookStatus.Characters(bob, 0), LorebookStatus.Persona, LorebookStatus.NotActive),
            statuses
        )
    }

    @Test
    fun `a cover from a character uses that character's portrait, and there is none when the character is gone`() = runTest {
        val bob = character("Bob")
        characters.characters.value = listOf(bob)
        lorebooks.lorebooks.value = listOf(
            lorebook("A", picture = LorebookPicture.Character(bob.id)),
            lorebook("B", picture = LorebookPicture.Character("gone.png")),
            lorebook("C")
        )

        val cards = getLorebooks().first()!!

        assertEquals(listOf(bob.portraitUrl, null, null), cards.map { it.coverUrl })
        assertEquals(listOf(true, true, false), cards.map { it.coverIsPortrait })
    }

    @Test
    fun `a framed character picture carries its framing, an unframed one keeps the automatic crop`() = runTest {
        val bob = character("Bob")
        val crop = PhotoCrop(0f, 0.2f, 1f, 0.7625f)
        characters.characters.value = listOf(bob)
        lorebooks.lorebooks.value = listOf(
            lorebook("A", picture = LorebookPicture.Character(bob.id, crop)),
            lorebook("B", picture = LorebookPicture.Character(bob.id))
        )

        val cards = getLorebooks().first()!!

        assertEquals(listOf(crop, null), cards.map { it.coverCrop })
        assertEquals(listOf(bob.portraitUrl, bob.portraitUrl), cards.map { it.coverUrl })
    }

    @Test
    fun `a photo uses its own address and is center-cropped`() = runTest {
        val url = "http://192.0.2.1:8000/user/images/tt-lorebooks/a.jpg"
        characters.characters.value = emptyList()
        lorebooks.lorebooks.value = listOf(lorebook("A", picture = LorebookPicture.Photo("user/images/tt-lorebooks/a.jpg", url)))

        val card = getLorebooks().first()!!.single()

        assertEquals(url, card.coverUrl)
        assertFalse(card.coverIsPortrait)
    }
}
