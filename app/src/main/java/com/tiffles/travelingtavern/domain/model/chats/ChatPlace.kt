package com.tiffles.travelingtavern.domain.model.chats

/** Where [chat] stands on the screen. [place] names the message being read, in words only the page knows; null at the chat's end. */
data class ChatPlace(val chat: ChatRef, val place: String?)
