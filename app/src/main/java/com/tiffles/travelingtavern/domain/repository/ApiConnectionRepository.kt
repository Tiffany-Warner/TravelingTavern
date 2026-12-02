package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.apiconnections.ApiActionOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiModel
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.apiconnections.TestMessageOutcome
import kotlinx.coroutines.flow.Flow

/**
 * SillyTavern's model connection (1.11). Every read and write runs SillyTavern's own code through
 * the JS bridge; the app stores no keys and no connection settings of its own.
 */
interface ApiConnectionRepository {

    /** The connection as SillyTavern reports it, or null until it has this session. */
    val connection: Flow<ApiConnection?>

    /** True while SillyTavern is generating a reply: connection changes wait until it ends. */
    val generating: Flow<Boolean>

    /** Whether the SillyTavern page is loading, ready or failed. */
    val pageState: Flow<PageState>

    /**
     * Asks the page for the connection again. Returns once it answered, at once when the session
     * lease refuses the command, or after a timeout (also when the page has no API yet, e.g. parked
     * at load: the bridge sends nothing then).
     */
    suspend fun refresh()

    /** Reloads the page after a load error. */
    fun retry()

    /** Saves the key, address and model through SillyTavern, then runs its connect. Bounded (20 s). */
    suspend fun connect(request: ApiConnectRequest): ApiConnectOutcome

    /** The model list SillyTavern loaded for the selected setup; failure when it has none. Bounded (10 s). */
    suspend fun models(): Result<List<ApiModel>>

    /** Picks [id], exactly one of [models], through SillyTavern. Bounded (10 s). */
    suspend fun setModel(id: String): ApiActionOutcome

    /** One short generation (only from a user tap). Bounded (20 s). */
    suspend fun testMessage(): TestMessageOutcome

    /** Selects profile [id] (null: none); SillyTavern applies it. Bounded (20 s). */
    suspend fun selectProfile(id: String?): ApiActionOutcome

    /** Creates profile [name] from every current setting and selects it. Bounded (10 s). */
    suspend fun createProfile(name: String): ApiActionOutcome

    /** Overwrites the selected profile with the current settings. Bounded (10 s). */
    suspend fun updateProfile(): ApiActionOutcome

    /** Renames profile [id]. Bounded (10 s). */
    suspend fun renameProfile(id: String, name: String): ApiActionOutcome

    /** Deletes profile [id], the selected one. The caller has confirmed. Bounded (10 s). */
    suspend fun deleteProfile(id: String): ApiActionOutcome

    /** SillyTavern's suggested name for a new profile, null when none came. Bounded (10 s). */
    suspend fun suggestProfileName(): String?

    /** SillyTavern's "Auto-connect to Last Server". Bounded (10 s). */
    suspend fun setAutoConnect(enabled: Boolean): Result<Unit>
}
