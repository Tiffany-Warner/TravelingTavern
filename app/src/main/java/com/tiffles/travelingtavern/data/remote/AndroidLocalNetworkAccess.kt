package com.tiffles.travelingtavern.data.remote

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.tiffles.travelingtavern.domain.model.connection.hostOf
import com.tiffles.travelingtavern.domain.model.connection.isLocalAddress
import com.tiffles.travelingtavern.domain.model.connection.isLocalName
import com.tiffles.travelingtavern.domain.repository.LocalNetworkAccess
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import javax.inject.Inject

/** Looks a name up to see where it leads. A name that can't be looked up isn't called local. */
class AndroidLocalNetworkAccess @Inject constructor(
    @ApplicationContext private val context: Context
) : LocalNetworkAccess {

    override suspend fun isMissingFor(baseUrl: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN || isGranted()) return false
        val host = hostOf(baseUrl) ?: return false
        return isLocalName(host) || leadsToLocalAddress(host)
    }

    @RequiresApi(Build.VERSION_CODES.CINNAMON_BUN)
    private fun isGranted(): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

    private suspend fun leadsToLocalAddress(host: String): Boolean = withContext(Dispatchers.IO) {
        try {
            InetAddress.getAllByName(host).any(::isLocalAddress)
        } catch (_: IOException) {
            false
        }
    }
}
