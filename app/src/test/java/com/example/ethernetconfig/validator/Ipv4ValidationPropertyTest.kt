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
 * Feature: android-ethernet-config, Property 1: IPv4 Address Validation Correctness
 *
 * Validates: Requirements 2.4, 2.6, 3.3
 *
 * For any string consisting of four groups of decimal numbers in the 0-255 range separated by dots,
 * the validateIpAddress function should return Valid;
 * for any string that does not conform to this format, it should return Invalid.
 */
class Ipv4ValidationPropertyTest : FunSpec({

    tags(Tag("Feature: android-ethernet-config"), Tag("Property 1: IPv4 Address Validation Correctness"))

    val minIterations = PropTestConfig(iterations = 20)

    // --- Generators ---

    /** Valid IPv4 octet: 0-255 */
    val validOctet: Arb<Int> = Arb.int(0..255)

    /** Valid IPv4 address generator: Four groups of random numbers 0-255, connected by dots */
    val validIpv4: Arb<String> = Arb.bind(validOctet, validOctet, validOctet, validOctet) { a, b, c, d ->
        "$a.$b.$c.$d"
    }

    /** Invalid IPv4 generator - out-of-range numbers (at least one octet > 255) */
    val invalidIpv4OutOfRange: Arb<String> = arbitrary {
        val octets = List(4) { Arb.int(0..255).bind() }.toMutableList()
        // Pick a random position and set it to an out-of-range value (256-999)
        val pos = Arb.int(0..3).bind()
        octets[pos] = Arb.int(256..999).bind()
        octets.joinToString(".")
    }

    /** Invalid IPv4 generator - non-digit characters */
    val invalidIpv4NonDigit: Arb<String> = arbitrary {
        val octets = List(4) { Arb.int(0..255).bind().toString() }.toMutableList()
        val pos = Arb.int(0..3).bind()
        // Replace one octet with a string containing non-digit characters
        val nonDigitChar = Arb.element('a'..'z').bind()
        octets[pos] = "${octets[pos]}$nonDigitChar"
        octets.joinToString(".")
    }

    /** Invalid IPv4 generator - wrong separator (using non-dot separator) */
    val invalidIpv4WrongSeparator: Arb<String> = arbitrary {
        val octets = List(4) { Arb.int(0..255).bind().toString() }
        val separator = Arb.element(',', ':', ';', '/', '-', ' ').bind()
        octets.joinToString(separator.toString())
    }

    /** Invalid IPv4 generator - wrong segment count (not 4 segments) */
    val invalidIpv4WrongSegmentCount: Arb<String> = arbitrary {
        // Generate 1-3 or 5-8 segments (anything but 4)
        val count = Arb.element(1, 2, 3, 5, 6, 7, 8).bind()
        val octets = List(count) { Arb.int(0..255).bind().toString() }
        octets.joinToString(".")
    }

    /** Invalid IPv4 generator - leading zeros */
    val invalidIpv4LeadingZeros: Arb<String> = arbitrary {
        val octets = List(4) { Arb.int(0..255).bind().toString() }.toMutableList()
        val pos = Arb.int(0..3).bind()
        // Add a leading zero to a value that is not "0" itself
        val value = Arb.int(1..255).bind()
        octets[pos] = "0$value"
        octets.joinToString(".")
    }

    // --- Property Tests ---

    test("validateIpAddress returns Valid for any valid IPv4 address") {
        checkAll(minIterations, validIpv4) { ip ->
            val result = NetworkConfigValidator.validateIpAddress(ip)
            result.shouldBeInstanceOf<ValidationResult.Valid>()
        }
    }

    test("validateDnsServer returns Valid for any valid IPv4 address") {
        checkAll(minIterations, validIpv4) { ip ->
            val result = NetworkConfigValidator.validateDnsServer(ip)
            result.shouldBeInstanceOf<ValidationResult.Valid>()
        }
    }

    test("validateIpAddress returns Invalid for IPv4 with out-of-range octets") {
        checkAll(minIterations, invalidIpv4OutOfRange) { ip ->
            val result = NetworkConfigValidator.validateIpAddress(ip)
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
        }
    }

    test("validateIpAddress returns Invalid for IPv4 with non-digit characters") {
        checkAll(minIterations, invalidIpv4NonDigit) { ip ->
            val result = NetworkConfigValidator.validateIpAddress(ip)
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
        }
    }

    test("validateIpAddress returns Invalid for IPv4 with wrong separators") {
        checkAll(minIterations, invalidIpv4WrongSeparator) { ip ->
            val result = NetworkConfigValidator.validateIpAddress(ip)
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
        }
    }

    test("validateIpAddress returns Invalid for IPv4 with wrong segment count") {
        checkAll(minIterations, invalidIpv4WrongSegmentCount) { ip ->
            val result = NetworkConfigValidator.validateIpAddress(ip)
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
        }
    }

    test("validateIpAddress returns Invalid for IPv4 with leading zeros") {
        checkAll(minIterations, invalidIpv4LeadingZeros) { ip ->
            val result = NetworkConfigValidator.validateIpAddress(ip)
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
        }
    }

    test("validateIpAddress returns Invalid for empty string") {
        val result = NetworkConfigValidator.validateIpAddress("")
        result.shouldBeInstanceOf<ValidationResult.Invalid>()
    }

    test("validateDnsServer returns Invalid for any invalid IPv4 string") {
        checkAll(minIterations, invalidIpv4OutOfRange) { ip ->
            val result = NetworkConfigValidator.validateDnsServer(ip)
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
        }
    }

    test("validateIpAddress Invalid result contains error message") {
        checkAll(minIterations, invalidIpv4OutOfRange) { ip ->
            val result = NetworkConfigValidator.validateIpAddress(ip)
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
            (result as ValidationResult.Invalid).errorMessage shouldBe "Please enter a valid IPv4 address"
        }
    }

    test("validateDnsServer Invalid result contains DNS-specific error message") {
        checkAll(minIterations, invalidIpv4OutOfRange) { ip ->
            val result = NetworkConfigValidator.validateDnsServer(ip)
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
            (result as ValidationResult.Invalid).errorMessage shouldBe "Please enter a valid DNS server address"
        }
    }
})
