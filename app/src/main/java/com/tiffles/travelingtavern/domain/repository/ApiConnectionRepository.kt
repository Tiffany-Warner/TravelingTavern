package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.ApiConnection
import com.tiffles.travelingtavern.domain.model.ApiModel
import com.tiffles.travelingtavern.domain.model.ModelPickOutcome
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.TestMessageOutcome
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
    suspend fun setModel(id: String): ModelPickOutcome

    /** One short generation (only from a user tap). Bounded (20 s). */
    suspend fun testMessage(): TestMessageOutcome

    /** SillyTavern's "Auto-connect to Last Server". Bounded (10 s). */
    suspend fun setAutoConnect(enabled: Boolean): Result<Unit>
}
