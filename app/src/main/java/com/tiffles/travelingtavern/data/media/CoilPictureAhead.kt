package com.tiffles.travelingtavern.data.media

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.BlackholeDecoder
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.tiffles.travelingtavern.domain.repository.LoadedAhead
import com.tiffles.travelingtavern.domain.repository.PictureAheadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** [PictureAheadRepository] into Coil's disk cache only: nothing is decoded or held in memory. */
class CoilPictureAhead @Inject constructor(@ApplicationContext private val context: Context) : PictureAheadRepository {

    @OptIn(ExperimentalCoilApi::class)
    override suspend fun loadAhead(url: String): LoadedAhead {
        if (!isOnWifi()) return LoadedAhead.NotOnWifi
        val request = ImageRequest.Builder(context)
            .data(url)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .decoderFactory(BlackholeDecoder.Factory())
            .build()
        return if (SingletonImageLoader.get(context).execute(request) is SuccessResult) LoadedAhead.Done else LoadedAhead.Failed
    }

    /** With a VPN such as Tailscale on, Android names the network under it too. */
    private fun isOnWifi(): Boolean {
        val networks = context.getSystemService(ConnectivityManager::class.java)
        return networks.getNetworkCapabilities(networks.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }
}
