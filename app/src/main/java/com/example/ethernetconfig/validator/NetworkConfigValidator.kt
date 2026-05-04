package com.example.ethernetconfig.validator

import com.example.ethernetconfig.model.ValidationResult

/**
 * Network parameter validation utility class (singleton).
 * Responsible for format validation of IPv4 addresses, subnet masks, gateways, and DNS.
 */
object NetworkConfigValidator {

    /**
     * Validate IPv4 address format.
     * Valid format: four groups of decimal numbers from 0-255, separated by dots (e.g., 192.168.1.100).
     *
     * @param ip The IP address string to validate
     * @return ValidationResult.Valid or ValidationResult.Invalid
     */
    fun validateIpAddress(ip: String): ValidationResult {
        return if (isValidIpv4(ip)) {
            ValidationResult.Valid
        } else {
            ValidationResult.Invalid("Please enter a valid IPv4 address")
        }
    }

    /**
     * Validate DNS server address format, reuses IPv4 validation logic.
     *
     * @param dns The DNS server address string to validate
     * @return ValidationResult.Valid or ValidationResult.Invalid
     */
    fun validateDnsServer(dns: String): ValidationResult {
        return if (isValidIpv4(dns)) {
            ValidationResult.Valid
        } else {
            ValidationResult.Invalid("Please enter a valid DNS server address")
        }
    }

    /**
     * Validate subnet mask format.
     * Valid subnet mask: dotted-decimal representation of a 32-bit binary number with continuous high-order 1s and low-order 0s.
     * Valid examples: 255.255.255.0, 255.255.0.0, 255.0.0.0, 0.0.0.0, 255.255.255.255
     *
     * @param mask The subnet mask string to validate
     * @return ValidationResult.Valid or ValidationResult.Invalid
     */
    fun validateSubnetMask(mask: String): ValidationResult {
        return if (isValidSubnetMask(mask)) {
            ValidationResult.Valid
        } else {
            ValidationResult.Invalid("Please enter a valid subnet mask")
        }
    }

    /**
     * Check if the string is a valid subnet mask.
     * Valid condition: must be a valid IPv4 format, and when converted to 32-bit binary,
     * it must be continuous high-order 1s followed by continuous low-order 0s
     * (e.g., 11111111.11111111.11110000.00000000).
     */
    fun isValidSubnetMask(mask: String): Boolean {
        // Must be a valid IPv4 format first
        if (!isValidIpv4(mask)) return false

        val parts = mask.split(".")
        // Combine four octets into one 32-bit long
        val bits = parts.fold(0L) { acc, part ->
            (acc shl 8) or part.toLong()
        }

        // Special case: all zeros (0.0.0.0) is a valid subnet mask (prefix length 0)
        if (bits == 0L) return true

        // Invert and add 1; if the result is a power of 2, the original value was continuous 1s followed by 0s.
        // Example: 11111111.11110000.00000000.00000000 inverted is 00000000.00001111.11111111.11111111
        // Adding 1 gives 00000000.00010000.00000000.00000000, which is a power of 2.
        val inverted = bits.inv() and 0xFFFFFFFFL
        return (inverted and (inverted + 1)) == 0L
    }

    /**
     * Check if the gateway is within the subnet range defined by the IP address and subnet mask.
     * Condition: (gateway & mask) == (ip & mask)
     *
     * @param gateway Gateway address
     * @param ip IP address
     * @param mask Subnet mask
     * @return true if the gateway is within the subnet range
     */
    fun isGatewayInSubnet(gateway: String, ip: String, mask: String): Boolean {
        if (!isValidIpv4(gateway) || !isValidIpv4(ip) || !isValidIpv4(mask)) return false

        val gatewayLong = ipToLong(gateway)
        val ipLong = ipToLong(ip)
        val maskLong = ipToLong(mask)

        return (gatewayLong and maskLong) == (ipLong and maskLong)
    }

    /**
     * Validate gateway address: format validation + subnet range check.
     * - Returns Invalid if the format is invalid.
     * - Returns Warning if the format is valid but not within the subnet.
     * - Returns Valid if the format is valid and within the subnet.
     *
     * @param gateway Gateway address
     * @param ip IP address (used for subnet range check)
     * @param mask Subnet mask (used for subnet range check)
     * @return ValidationResult
     */
    fun validateGateway(gateway: String, ip: String, mask: String): ValidationResult {
        if (!isValidIpv4(gateway)) {
            return ValidationResult.Invalid("Please enter a valid IPv4 address")
        }
        if (isValidIpv4(ip) && isValidSubnetMask(mask) && !isGatewayInSubnet(gateway, ip, mask)) {
            return ValidationResult.Warning("Gateway is not within the subnet range")
        }
        return ValidationResult.Valid
    }

    /**
     * Convert dotted-decimal IPv4 address to a Long value.
     */
    private fun ipToLong(ip: String): Long {
        return ip.split(".").fold(0L) { acc, part ->
            (acc shl 8) or part.toLong()
        }
    }

    /**
     * Check if the string is a valid IPv4 address.
     * Valid condition: exactly four groups of decimal numbers separated by dots, each group
     * value within 0-255 range, and no leading zeros (except for "0" itself).
     */
    private fun isValidIpv4(ip: String): Boolean {
        val parts = ip.split(".")
        if (parts.size != 4) return false

        return parts.all { part ->
            // Cannot be empty
            if (part.isEmpty()) return@all false
            // Cannot contain non-digit characters
            if (!part.all { it.isDigit() }) return@all false
            // No leading zeros (except for "0" itself)
            if (part.length > 1 && part[0] == '0') return@all false
            // Value must be within 0-255 range
            val value = part.toIntOrNull() ?: return@all false
            value in 0..255
        }
    }
}
