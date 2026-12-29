package com.tiffles.travelingtavern.domain.model.connection

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/** The host of a [normalizeServerUrl] address, an IPv6 one without its brackets. */
fun hostOf(baseUrl: String): String? =
    runCatching { URI(baseUrl).host }.getOrNull()?.removeSurrounding(prefix = "[", suffix = "]")

/** A name that only devices on the same network answer to (`mypc.local`). Asking for its address is local traffic too. */
fun isLocalName(host: String): Boolean = host.removeSuffix(".").endsWith(".local", ignoreCase = true)

/**
 * Whether [address] is on the phone's own network (home Wi-Fi), which Android 17 guards with a permission.
 *
 * Tailscale's addresses don't count: Android lists `100.64.0.0/10` as local, but not over a VPN, which is the
 * only way the phone reaches them.
 */
fun isLocalAddress(address: InetAddress): Boolean = when (address) {
    is Inet4Address -> address.isSiteLocalAddress || address.isLinkLocalAddress
    is Inet6Address -> address.isLinkLocalAddress || address.isUniqueLocal() && !address.isTailscale()
    else -> false
}

/** `fc00::/7`, the IPv6 counterpart of `192.168.x.x`. */
private fun Inet6Address.isUniqueLocal(): Boolean = address[0].toInt() and 0xFE == 0xFC

/** `fd7a:115c:a1e0::/48`, the range Tailscale gives its devices. */
private fun Inet6Address.isTailscale(): Boolean = address.take(TAILSCALE_PREFIX.size) == TAILSCALE_PREFIX

private val TAILSCALE_PREFIX = listOf(0xFD, 0x7A, 0x11, 0x5C, 0xA1, 0xE0).map { it.toByte() }
