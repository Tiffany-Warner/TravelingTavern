package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.ApiSetupDto
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiChoice
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiForm
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiSetup
import com.tiffles.travelingtavern.domain.model.apiconnections.ConnectionProfile
import com.tiffles.travelingtavern.domain.model.apiconnections.KeyRule
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelKind

/**
 * Types the page's `apiConnection`. With profiles unavailable the list is dropped; a selected id
 * that isn't in the list counts as none.
 */
internal fun BridgeMessage.ApiConnection.toDomain(): ApiConnection {
    val profileList = if (profilesAvailable) profiles.map { ConnectionProfile(it.id, it.name) } else emptyList()
    return ApiConnection(
        api = api,
        chatSource = chatSource,
        textType = textType,
        connected = connected,
        bypassed = bypassed,
        model = model,
        autoConnect = autoConnect,
        apis = apis.map { ApiChoice(it.id, it.name, if (it.setUp) apiForm(it.form) else null) },
        chatSources = chatSources.map { it.toDomain() },
        textTypes = textTypes.map { it.toDomain() },
        profilesAvailable = profilesAvailable,
        profiles = profileList,
        selectedProfileId = selectedProfile?.takeIf { id -> profileList.any { it.id == id } },
        noneProfileName = noneProfileName
    )
}

/** An unknown key rule or model kind (a newer bridge) makes the option "Set up in full SillyTavern". */
private fun ApiSetupDto.toDomain(): ApiSetup {
    val keyRule = keyRule(key)
    val kind = modelKind(modelKind)
    if (!setUp || keyRule == null || kind == null) return ApiSetup(id = id, name = name, setUp = false)
    return ApiSetup(
        id = id,
        name = name,
        setUp = true,
        key = keyRule,
        keyLabel = keyLabel,
        hasAddress = hasAddress,
        address = address,
        modelKind = kind,
        model = model
    )
}

private fun apiForm(value: String?): ApiForm? = when (value) {
    "chat" -> ApiForm.Chat
    "text" -> ApiForm.Text
    else -> null
}

private fun keyRule(value: String): KeyRule? = when (value) {
    "required" -> KeyRule.Required
    "optional" -> KeyRule.Optional
    "none" -> KeyRule.None
    else -> null
}

private fun modelKind(value: String): ModelKind? = when (value) {
    "list" -> ModelKind.List
    "text" -> ModelKind.Text
    "server" -> ModelKind.Server
    else -> null
}
