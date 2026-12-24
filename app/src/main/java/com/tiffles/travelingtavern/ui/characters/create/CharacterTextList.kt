package com.tiffles.travelingtavern.ui.characters.create

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.ExampleChats

/**
 * A part of the character that is several texts, each list on a page of its own inside the form's
 * screen. [firstNumber] is the first item's number (the first message is greeting 1), [newText] what
 * a new item starts with.
 */
enum class CharacterTextList(
    @param:StringRes val title: Int,
    @param:StringRes val intro: Int,
    @param:StringRes val item: Int,
    @param:StringRes val empty: Int,
    @param:StringRes val add: Int,
    @param:StringRes val deleteItem: Int,
    @param:StringRes val deleteTitle: Int,
    @param:PluralsRes val count: Int,
    val firstNumber: Int,
    val newText: String
) {
    Greetings(
        title = R.string.character_greetings,
        intro = R.string.character_greetings_intro,
        item = R.string.character_greeting_item,
        empty = R.string.character_greetings_empty,
        add = R.string.character_greeting_add,
        deleteItem = R.string.character_greeting_delete,
        deleteTitle = R.string.character_greeting_delete_title,
        count = R.plurals.character_greetings_count,
        firstNumber = 2,
        newText = ""
    ),
    Examples(
        title = R.string.character_examples,
        intro = R.string.character_examples_intro,
        item = R.string.character_example_item,
        empty = R.string.character_examples_empty,
        add = R.string.character_example_add,
        deleteItem = R.string.character_example_delete,
        deleteTitle = R.string.character_example_delete_title,
        count = R.plurals.character_examples_count,
        firstNumber = 1,
        newText = ExampleChats.STARTING_LINES
    );

    fun textsIn(form: CharacterCard): List<String> = when (this) {
        Greetings -> form.otherGreetings.orEmpty()
        Examples -> form.exampleChats
    }

    fun withTexts(form: CharacterCard, texts: List<String>): CharacterCard = when (this) {
        Greetings -> form.copy(otherGreetings = texts)
        Examples -> form.copy(exampleChats = texts)
    }

    /** Nothing written in it: left out on Save, not counted, and deleted without asking. */
    fun isEmpty(text: String): Boolean = when (this) {
        Greetings -> text.isBlank()
        Examples -> ExampleChats.isEmpty(text)
    }
}
