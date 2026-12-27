package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.RecentChatDto
import com.tiffles.travelingtavern.domain.model.chats.ChatActivity
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import java.time.Instant

internal fun RecentChatDto.toDomain() = ChatActivity(
    characterId = characterId,
    chatFile = chatFile,
    chatId = chatId,
    lastMessage = lastMessage,
    lastMessageAt = lastMessageAt?.let(Instant::ofEpochMilli),
    messageCount = messageCount,
    isTouched = tainted
)

/** Only `chat` and null need telling apart: an unknown cause is still something stuck. */
internal fun BridgeMessage.PageStuck.toDomain(): StuckPage? = when (cause) {
    null -> null
    "chat" -> StuckPage.ChatNotLoaded
    else -> StuckPage.ReplySave
}
