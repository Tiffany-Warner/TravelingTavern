package com.tiffles.travelingtavern.domain.model.voice

/** Why a voice couldn't be heard, or the voices couldn't be read. */
enum class VoiceFailure {
    /** The service didn't answer. */
    Unreached,

    /** The same, and SillyTavern may be blocking its address. */
    MaybeBlocked,

    /** SillyTavern has no key for the service, or another one is active. */
    NoKey,

    /** The service answered with an error. */
    Refused,

    /** Anything else, or not known. */
    Failed
}

/** The failure of a request for a voice or the voices. */
class VoiceFailureException(val why: VoiceFailure) : Exception()
