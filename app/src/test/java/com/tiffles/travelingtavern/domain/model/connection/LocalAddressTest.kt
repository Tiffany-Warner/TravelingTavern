package com.tiffles.travelingtavern.domain.model.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class LocalAddressTest {

    private fun isLocal(ip: String) = isLocalAddress(InetAddress.getByName(ip))

    @Test
    fun `addresses in a home network count as local`() {
        listOf("192.168.1.50", "10.0.0.5", "172.16.0.1", "172.31.255.254", "169.254.1.1", "fe80::1", "fd12:3456:789a::1")
            .forEach { assertTrue(it, isLocal(it)) }
    }

    @Test
    fun `Tailscale addresses, internet addresses and the phone itself don't count as local`() {
        listOf("100.64.0.2", "100.127.255.254", "fd7a:115c:a1e0::2", "192.0.2.1", "172.32.0.1", "2001:db8::1", "127.0.0.1", "::1")
            .forEach { assertFalse(it, isLocal(it)) }
    }

    @Test
    fun `only names that end in dot local count as local`() {
        assertTrue(isLocalName("mypc.local"))
        assertTrue(isLocalName("MyPC.Local."))
        assertFalse(isLocalName("mypc"))
        assertFalse(isLocalName("local.example.com"))
        assertFalse(isLocalName("desktop.tail1234.ts.net"))
    }

    @Test
    fun `the host comes without port and brackets`() {
        assertEquals("192.0.2.1", hostOf("http://192.0.2.1:8000"))
        assertEquals("mypc.local", hostOf("https://mypc.local"))
        assertEquals("fd12::1", hostOf("http://[fd12::1]:8000"))
        assertNull(hostOf("not a url"))
    }
}
