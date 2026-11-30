package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.ApiConnection
import com.tiffles.travelingtavern.domain.model.PageState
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

    /** SillyTavern's "Auto-connect to Last Server". Bounded (10 s). */
    suspend fun setAutoConnect(enabled: Boolean): Result<Unit>
}
