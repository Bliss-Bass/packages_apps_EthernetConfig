package com.example.ethernetconfig.model

/**
 * Validation result sealed class, representing the three possible results of a field validation.
 *
 * Valid - Validation passed.
 * Invalid - Validation failed, contains error message.
 * Warning - Validation passed but with a warning, contains warning message.
 */
sealed class ValidationResult {
    object Valid : ValidationResult()
    data class Invalid(val errorMessage: String) : ValidationResult()
    data class Warning(val warningMessage: String) : ValidationResult()
}
