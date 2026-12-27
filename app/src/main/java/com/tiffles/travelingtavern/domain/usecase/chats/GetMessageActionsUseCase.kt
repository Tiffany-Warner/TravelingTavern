package com.tiffles.travelingtavern.domain.usecase.chats

import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.chats.TappedMessage
import javax.inject.Inject

/**
 * The actions the sheet offers for a tapped message: Copy, Edit, Branch, Hide or Show, Delete,
 * on every message; a picture has no Edit, since its text only says what it shows. Regenerate and Continue are icons under the latest message, not in the sheet.
 */
class GetMessageActionsUseCase @Inject constructor() {

    operator fun invoke(message: TappedMessage): List<MessageAction> = buildList {
        add(MessageAction.Copy)
        if (!message.isPicture) add(MessageAction.Edit)
        add(MessageAction.Branch)
        add(if (message.isHidden) MessageAction.Show else MessageAction.Hide)
        add(MessageAction.Delete)
    }

    /** While a reply is generating, only Copy can run. */
    fun isEnabled(action: MessageAction, generating: Boolean): Boolean =
        !generating || action == MessageAction.Copy
}
