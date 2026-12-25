package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.RecentChatDto
import com.tiffles.travelingtavern.domain.model.chats.ChatActivity
import java.time.Instant

internal fun RecentChatDto.toDomain() = ChatActivity(
    characterId = characterId,
    chatFile = chatFile,
    lastMessage = lastMessage,
    lastMessageAt = lastMessageAt?.let(Instant::ofEpochMilli),
    messageCount = messageCount,
    isTouched = tainted
)
