package com.example.ethernetconfig.validator

import com.example.ethernetconfig.model.ValidationResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.Tag
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

/**
 * Feature: android-ethernet-config, Property 3: Gateway Subnet Range Check Correctness
 *
 * Validates: Requirements 2.7
 *
 * For any valid IP address, subnet mask, and gateway address, the isGatewayInSubnet function returns true
 * if and only if (gateway & mask) == (ip & mask), i.e., the gateway and IP address are in the same subnet.
 */
class GatewaySubnetPropertyTest : FunSpec({

    tags(Tag("Feature: android-ethernet-config"), Tag("Property 3: Gateway Subnet Range Check Correctness"))

    val minIterations = PropTestConfig(iterations = 20)

    // --- Helpers ---

    /** Convert prefix length (0-32) to 32-bit mask Long value */
    fun prefixToMaskLong(prefixLength: Int): Long {
        return if (prefixLength == 0) 0L else (0xFFFFFFFFL shl (32 - prefixLength)) and 0xFFFFFFFFL
    }

    /** Convert 32-bit Long value to dotted decimal string */
    fun longToIp(value: Long): String {
        return listOf(
            (value shr 24) and 0xFF,
            (value shr 16) and 0xFF,
            (value shr 8) and 0xFF,
            value and 0xFF
        ).joinToString(".")
    }

    /** Convert dotted decimal string to 32-bit Long value */
    fun ipToLong(ip: String): Long {
        return ip.split(".").fold(0L) { acc, part ->
            (acc shl 8) or part.toLong()
        }
    }

    // --- Generators ---

    /** Valid IPv4 octet: 0-255 */
    val validOctet: Arb<Int> = Arb.int(0..255)

    /** Valid IPv4 address generator */
    val validIpv4: Arb<String> = Arb.bind(validOctet, validOctet, validOctet, validOctet) { a, b, c, d ->
        "$a.$b.$c.$d"
    }

    /** Valid subnet mask prefix length generator */
    val validPrefixLength: Arb<Int> = Arb.int(0..32)

    /** Valid subnet mask generator */
    val validSubnetMask: Arb<String> = validPrefixLength.map { prefix ->
        longToIp(prefixToMaskLong(prefix))
    }

    /**
     * Generate gateway address within the same subnet.
     * Strategy: Take network portion of IP, then generate random host portion.
     */
    data class SubnetTestCase(
        val ip: String,
        val mask: String,
        val gateway: String,
        val prefixLength: Int
    )

    val gatewayInSubnet: Arb<SubnetTestCase> = arbitrary {
        val prefix = Arb.int(0..32).bind()
        val maskLong = prefixToMaskLong(prefix)
        val maskStr = longToIp(maskLong)

        // Generate a random IP address
        val ipLong = Arb.long(0L..0xFFFFFFFFL).bind()
        val ipStr = longToIp(ipLong)

        // Compute network portion from IP
        val networkPart = ipLong and maskLong

        // Generate random host bits and combine with network portion
        val hostMask = maskLong.inv() and 0xFFFFFFFFL
        val hostBits = Arb.long(0L..hostMask).bind()
        val gatewayLong = networkPart or hostBits
        val gatewayStr = longToIp(gatewayLong)

        SubnetTestCase(ipStr, maskStr, gatewayStr, prefix)
    }

    /**
     * Generate gateway address not in the same subnet.
     * Strategy: Take network portion of IP, then flip at least one bit in the network portion.
     */
    val gatewayNotInSubnet: Arb<SubnetTestCase> = arbitrary {
        // Use prefix 1-31 to ensure there are both network and host bits to work with
        val prefix = Arb.int(1..31).bind()
        val maskLong = prefixToMaskLong(prefix)
        val maskStr = longToIp(maskLong)

        // Generate a random IP address
        val ipLong = Arb.long(0L..0xFFFFFFFFL).bind()
        val ipStr = longToIp(ipLong)

        // Compute network portion from IP
        val networkPart = ipLong and maskLong

        // Flip at least one bit in the network portion to create a different subnet
        val bitPosition = Arb.int((32 - prefix) until 32).bind()
        val flippedNetwork = networkPart xor (1L shl bitPosition)
        val maskedFlippedNetwork = flippedNetwork and maskLong

        // Add random host bits
        val hostMask = maskLong.inv() and 0xFFFFFFFFL
        val hostBits = Arb.long(0L..hostMask).bind()
        val gatewayLong = (maskedFlippedNetwork or hostBits) and 0xFFFFFFFFL
        val gatewayStr = longToIp(gatewayLong)

        SubnetTestCase(ipStr, maskStr, gatewayStr, prefix)
    }

    // --- Property Tests ---

    test("isGatewayInSubnet returns true when gateway is in the same subnet") {
        checkAll(minIterations, gatewayInSubnet) { case ->
            NetworkConfigValidator.isGatewayInSubnet(case.gateway, case.ip, case.mask) shouldBe true
        }
    }

    test("isGatewayInSubnet returns false when gateway is in a different subnet") {
        checkAll(minIterations, gatewayNotInSubnet) { case ->
            // Verify our generator actually produced a different network portion
            val gatewayNetwork = ipToLong(case.gateway) and ipToLong(case.mask)
            val ipNetwork = ipToLong(case.ip) and ipToLong(case.mask)
            // The network portions must differ for this test to be meaningful
            if (gatewayNetwork != ipNetwork) {
                NetworkConfigValidator.isGatewayInSubnet(case.gateway, case.ip, case.mask) shouldBe false
            }
        }
    }

    test("isGatewayInSubnet iff (gateway & mask) == (ip & mask) for random inputs") {
        checkAll(minIterations, validIpv4, validSubnetMask, validIpv4) { ip, mask, gateway ->
            val ipLong = ipToLong(ip)
            val maskLong = ipToLong(mask)
            val gatewayLong = ipToLong(gateway)

            val expectedInSubnet = (gatewayLong and maskLong) == (ipLong and maskLong)
            NetworkConfigValidator.isGatewayInSubnet(gateway, ip, mask) shouldBe expectedInSubnet
        }
    }

    test("validateGateway returns Valid when gateway is in subnet") {
        checkAll(minIterations, gatewayInSubnet) { case ->
            // Skip prefix 0 and 32 edge cases where mask is all-zeros or all-ones
            // as they may have special behavior
            val result = NetworkConfigValidator.validateGateway(case.gateway, case.ip, case.mask)
            result.shouldBeInstanceOf<ValidationResult.Valid>()
        }
    }

    test("validateGateway returns Warning when gateway is not in subnet") {
        checkAll(minIterations, gatewayNotInSubnet) { case ->
            val gatewayNetwork = ipToLong(case.gateway) and ipToLong(case.mask)
            val ipNetwork = ipToLong(case.ip) and ipToLong(case.mask)
            // Only assert when network portions actually differ
            if (gatewayNetwork != ipNetwork) {
                val result = NetworkConfigValidator.validateGateway(case.gateway, case.ip, case.mask)
                result.shouldBeInstanceOf<ValidationResult.Warning>()
                (result as ValidationResult.Warning).warningMessage shouldBe "Gateway is not within the subnet range"
            }
        }
    }

    test("isGatewayInSubnet returns false for invalid IP inputs") {
        NetworkConfigValidator.isGatewayInSubnet("invalid", "192.168.1.1", "255.255.255.0") shouldBe false
        NetworkConfigValidator.isGatewayInSubnet("192.168.1.1", "invalid", "255.255.255.0") shouldBe false
        NetworkConfigValidator.isGatewayInSubnet("192.168.1.1", "192.168.1.1", "invalid") shouldBe false
    }

    test("validateGateway returns Invalid for invalid gateway format") {
        val result = NetworkConfigValidator.validateGateway("not.an.ip", "192.168.1.1", "255.255.255.0")
        result.shouldBeInstanceOf<ValidationResult.Invalid>()
        (result as ValidationResult.Invalid).errorMessage shouldBe "Please enter a valid IPv4 address"
    }
})
