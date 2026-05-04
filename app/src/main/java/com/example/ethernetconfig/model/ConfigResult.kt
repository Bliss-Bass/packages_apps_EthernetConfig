package com.example.ethernetconfig.model

/**
 * Configuration application result sealed class, representing the three possible states of a configuration operation.
 *
 * Success - Configuration applied successfully.
 * Failure - Configuration failed to apply, contains the failure reason.
 * Loading - Configuration is being applied.
 */
sealed class ConfigResult {
    object Success : ConfigResult()
    data class Failure(val reason: String) : ConfigResult()
    object Loading : ConfigResult()
}
