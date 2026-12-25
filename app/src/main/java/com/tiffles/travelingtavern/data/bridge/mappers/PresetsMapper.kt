package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.presets.RulesState

fun BridgeMessage.Presets.toDomain() =
    Presets(names, selected, isChatCompletion, apiName, rules.associate { it.name to RulesState(it.count, it.on) })
