package com.example.ethernetconfig.aidl

import java.net.InetAddress

/**
 * Pure helpers for ethernet-tether local/client IPv4 CIDR pairs used by
 * [BlissEthernetController.startEthernetTethering].
 */
object EthernetTetherAddresses {
    const val DEFAULT_LOCAL = "192.168.10.1/24"
    const val DEFAULT_CLIENT = "192.168.10.2/24"

    fun normalize(value: String?, defaultValue: String): String {
        val trimmed = value?.trim().orEmpty()
        return if (trimmed.isEmpty()) defaultValue else trimmed
    }

    fun parseIpCidr(ipAddress: String): Pair<String, Int> {
        val trimmed = ipAddress.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("IP address is empty")
        }
        val slash = trimmed.indexOf('/')
        return if (slash >= 0) {
            val ip = trimmed.substring(0, slash)
            val prefix = trimmed.substring(slash + 1).toIntOrNull()
                ?: throw IllegalArgumentException("Invalid prefix length in $ipAddress")
            ip to prefix
        } else {
            trimmed to 24
        }
    }

    /** True when both IPv4 addresses share the same network prefix. */
    fun sameIpv4Prefix(cidrA: String, cidrB: String): Boolean {
        val (ipA, prefixA) = parseIpCidr(cidrA)
        val (ipB, prefixB) = parseIpCidr(cidrB)
        if (prefixA != prefixB) return false
        val aBytes = InetAddress.getByName(ipA).address
        val bBytes = InetAddress.getByName(ipB).address
        if (aBytes.size != 4 || bBytes.size != 4) return false
        var bits = prefixA
        for (i in 0 until 4) {
            if (bits <= 0) break
            val mask = if (bits >= 8) {
                0xff
            } else {
                (0xff shl (8 - bits)) and 0xff
            }
            if ((aBytes[i].toInt() and mask) != (bBytes[i].toInt() and mask)) {
                return false
            }
            bits -= 8
        }
        return true
    }

    /**
     * Resolve empty args to product defaults and ensure both ends share a prefix.
     * @return Pair(localCidr, clientCidr)
     */
    fun resolvePair(localIpv4: String?, clientIpv4: String?): Pair<String, String> {
        val local = normalize(localIpv4, DEFAULT_LOCAL)
        val client = normalize(clientIpv4, DEFAULT_CLIENT)
        if (!sameIpv4Prefix(local, client)) {
            throw IllegalArgumentException(
                "localIpv4 and clientIpv4 must be in the same prefix: $local vs $client"
            )
        }
        return local to client
    }
}
