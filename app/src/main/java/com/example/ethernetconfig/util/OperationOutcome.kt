package com.example.ethernetconfig.util

sealed class OperationOutcome {
    object Success : OperationOutcome()
    data class Failure(val throwable: Throwable) : OperationOutcome()
}
