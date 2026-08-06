package com.example.ethernetconfig.aidl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EthernetTetherAddressesTest {

    @Test
    fun `normalize empty and blank uses default`() {
        assertEquals(
            EthernetTetherAddresses.DEFAULT_LOCAL,
            EthernetTetherAddresses.normalize("", EthernetTetherAddresses.DEFAULT_LOCAL)
        )
        assertEquals(
            EthernetTetherAddresses.DEFAULT_CLIENT,
            EthernetTetherAddresses.normalize("  ", EthernetTetherAddresses.DEFAULT_CLIENT)
        )
        assertEquals(
            EthernetTetherAddresses.DEFAULT_LOCAL,
            EthernetTetherAddresses.normalize(null, EthernetTetherAddresses.DEFAULT_LOCAL)
        )
    }

    @Test
    fun `normalize keeps explicit address`() {
        assertEquals(
            "10.55.55.1/24",
            EthernetTetherAddresses.normalize(" 10.55.55.1/24 ", EthernetTetherAddresses.DEFAULT_LOCAL)
        )
    }

    @Test
    fun `parseIpCidr reads prefix and defaults to 24`() {
        assertEquals("192.168.10.1" to 24, EthernetTetherAddresses.parseIpCidr("192.168.10.1/24"))
        assertEquals("10.0.0.1" to 24, EthernetTetherAddresses.parseIpCidr("10.0.0.1"))
        assertEquals("10.0.0.1" to 16, EthernetTetherAddresses.parseIpCidr("10.0.0.1/16"))
    }

    @Test
    fun `parseIpCidr rejects empty`() {
        assertThrows(IllegalArgumentException::class.java) {
            EthernetTetherAddresses.parseIpCidr("")
        }
    }

    @Test
    fun `sameIpv4Prefix true for default pair`() {
        assertTrue(
            EthernetTetherAddresses.sameIpv4Prefix(
                EthernetTetherAddresses.DEFAULT_LOCAL,
                EthernetTetherAddresses.DEFAULT_CLIENT
            )
        )
    }

    @Test
    fun `sameIpv4Prefix false across networks`() {
        assertFalse(
            EthernetTetherAddresses.sameIpv4Prefix("192.168.10.1/24", "10.55.55.2/24")
        )
    }

    @Test
    fun `resolvePair applies product defaults`() {
        val (local, client) = EthernetTetherAddresses.resolvePair("", "")
        assertEquals(EthernetTetherAddresses.DEFAULT_LOCAL, local)
        assertEquals(EthernetTetherAddresses.DEFAULT_CLIENT, client)
    }

    @Test
    fun `resolvePair accepts custom same-prefix pair`() {
        val (local, client) = EthernetTetherAddresses.resolvePair("10.55.55.1/24", "10.55.55.2/24")
        assertEquals("10.55.55.1/24", local)
        assertEquals("10.55.55.2/24", client)
    }

    @Test
    fun `resolvePair rejects mismatched prefixes`() {
        assertThrows(IllegalArgumentException::class.java) {
            EthernetTetherAddresses.resolvePair("192.168.10.1/24", "10.0.0.2/24")
        }
    }
}
