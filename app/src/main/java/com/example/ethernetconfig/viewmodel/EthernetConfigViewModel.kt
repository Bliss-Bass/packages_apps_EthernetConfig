package com.example.ethernetconfig.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.ethernetconfig.aidl.EthernetTetherAddresses
import com.example.ethernetconfig.model.ConfigMode
import com.example.ethernetconfig.model.ConfigResult
import com.example.ethernetconfig.model.Field
import com.example.ethernetconfig.model.NetworkStatus
import com.example.ethernetconfig.model.ValidationResult
import com.example.ethernetconfig.repository.EthernetConfigRepository
import com.example.ethernetconfig.validator.NetworkConfigValidator
import com.example.ethernetconfig.util.OperationOutcome

/**
 * Ethernet configuration ViewModel, manages UI state and business logic.
 *
 * Responsible for configuration mode switching, field validation, form state management, and configuration application.
 * Provides reactive state updates to the UI layer via LiveData.
 *
 * @param application Android Application instance
 * @param repository Data repository coordinating underlying data sources
 */
class EthernetConfigViewModel(
    application: Application,
    private val repository: EthernetConfigRepository
) : AndroidViewModel(application) {

    // ---- Configuration Mode ----

    private val _configMode = MutableLiveData(ConfigMode.DHCP)

    /** Current configuration mode (DHCP or STATIC) */
    val configMode: LiveData<ConfigMode> get() = _configMode

    // ---- Interface Selection ----

    private val _availableInterfaces = MutableLiveData<List<String>>(emptyList())

    /** List of available Ethernet interfaces */
    val availableInterfaces: LiveData<List<String>> get() = _availableInterfaces

    private val _selectedInterface = MutableLiveData("eth0")

    /** Currently selected Ethernet interface name */
    val selectedInterface: LiveData<String> get() = _selectedInterface

    private val _interfaceEnabled = MutableLiveData(true)

    /** Whether the selected interface is administratively up */
    val interfaceEnabled: LiveData<Boolean> get() = _interfaceEnabled

    private val _interfaceAvailable = MutableLiveData(false)

    /** Whether the selected interface is available to the Ethernet stack */
    val interfaceAvailable: LiveData<Boolean> get() = _interfaceAvailable

    private val _interfaceMac = MutableLiveData("")

    /** MAC address of the selected interface */
    val interfaceMac: LiveData<String> get() = _interfaceMac

    private val _interfaceActionResult = MutableLiveData<ConfigResult>()

    /** Result of enable/disable interface actions */
    val interfaceActionResult: LiveData<ConfigResult> get() = _interfaceActionResult

    // ---- Ethernet Tethering ----

    private val _tetherActive = MutableLiveData(false)

    /** Whether ethernet tethering is currently active */
    val tetherActive: LiveData<Boolean> get() = _tetherActive

    /** Local (gateway) IPv4 CIDR for ethernet tethering */
    val tetherLocalIpv4 = MutableLiveData(EthernetTetherAddresses.DEFAULT_LOCAL)

    /** Client IPv4 CIDR for ethernet tethering */
    val tetherClientIpv4 = MutableLiveData(EthernetTetherAddresses.DEFAULT_CLIENT)

    private val _tetherResult = MutableLiveData<ConfigResult>()

    /** Result of start/stop tethering actions */
    val tetherResult: LiveData<ConfigResult> get() = _tetherResult

    // ---- Network Status ----

    /** Network connection status, provided by the Repository via NetworkMonitor */
    val networkStatus: LiveData<NetworkStatus> = repository.observeNetworkStatus()

    /** Network status read via root (complements cases where system NetworkMonitor cannot detect) */
    private val _rootNetworkStatus = MutableLiveData<NetworkStatus>()
    val rootNetworkStatus: LiveData<NetworkStatus> get() = _rootNetworkStatus

    // ---- Form Fields ----

    /** IP address input */
    val ipAddress = MutableLiveData("")

    /** Subnet mask input */
    val subnetMask = MutableLiveData("")

    /** Gateway input */
    val gateway = MutableLiveData("")

    /** Primary DNS input */
    val primaryDns = MutableLiveData("")

    /** Secondary DNS input */
    val secondaryDns = MutableLiveData("")

    // ---- Validation State ----

    private val _validationErrors = MutableLiveData<Map<Field, String>>(emptyMap())

    /** Validation error messages for each field */
    val validationErrors: LiveData<Map<Field, String>> get() = _validationErrors

    private val _isFormValid = MediatorLiveData<Boolean>().apply { value = false }

    /** Whether the form is valid (all required fields in static mode are non-empty and correctly formatted) */
    val isFormValid: LiveData<Boolean> get() = _isFormValid

    // ---- Configuration Result ----

    private val _configResult = MutableLiveData<ConfigResult>()

    /** Result of configuration application */
    val configResult: LiveData<ConfigResult> get() = _configResult

    init {
        // Load persisted configuration
        loadStoredConfiguration()

        // Load available Ethernet interfaces
        refreshInterfaces()
        refreshTetherStatus()

        // Listen for network status changes: refresh interface list, auto-select connected interface
        _isFormValid.addSource(networkStatus) { status ->
            // Refresh interface list when network status changes
            refreshInterfaces()

            // If an interface connects, auto-select it
            if (status != null && status.isConnected && status.interfaceName != null) {
                _selectedInterface.value = status.interfaceName
            }

            updateFormValidity()
            refreshInterfaceDetails()
            refreshTetherStatus()
        }

        // Listen for form field changes to update form validity in real-time
        val formSources = listOf(ipAddress, subnetMask, gateway, primaryDns, secondaryDns)
        for (source in formSources) {
            _isFormValid.addSource(source) { updateFormValidity() }
        }
        _isFormValid.addSource(_configMode) { updateFormValidity() }
        _isFormValid.addSource(_validationErrors) { updateFormValidity() }
    }

    /**
     * Switch configuration mode.
     *
     * - When switching to DHCP: Clear all manual configuration fields
     * - When switching to STATIC: Pre-fill fields with parameters obtained via DHCP from the current NetworkStatus
     *
     * @param mode Target configuration mode
     */
    fun setConfigMode(mode: ConfigMode) {
        _configMode.value = mode

        when (mode) {
            ConfigMode.DHCP -> {
                // Clear all manual configuration fields
                ipAddress.value = ""
                subnetMask.value = ""
                gateway.value = ""
                primaryDns.value = ""
                secondaryDns.value = ""
                // Clear validation errors
                _validationErrors.value = emptyMap()
            }
            ConfigMode.STATIC -> {
                // Pre-fill parameters obtained via DHCP from current NetworkStatus
                val status = networkStatus.value
                if (status != null && status.isConnected) {
                    ipAddress.value = status.currentIpAddress ?: ""
                    subnetMask.value = status.currentSubnetMask ?: ""
                    gateway.value = status.currentGateway ?: ""
                    val dnsList = status.currentDns
                    primaryDns.value = dnsList?.getOrNull(0) ?: ""
                    secondaryDns.value = dnsList?.getOrNull(1) ?: ""
                }
            }
        }
    }

    /**
     * Validate a single field.
     *
     * @param field Field to validate
     * @param value Field value
     * @return Validation result
     */
    fun validateField(field: Field, value: String): ValidationResult {
        val result = when (field) {
            Field.IP_ADDRESS -> NetworkConfigValidator.validateIpAddress(value)
            Field.SUBNET_MASK -> NetworkConfigValidator.validateSubnetMask(value)
            Field.GATEWAY -> NetworkConfigValidator.validateGateway(
                value,
                ipAddress.value ?: "",
                subnetMask.value ?: ""
            )
            Field.PRIMARY_DNS -> NetworkConfigValidator.validateDnsServer(value)
            Field.SECONDARY_DNS -> NetworkConfigValidator.validateDnsServer(value)
        }

        // Update validation errors map
        val currentErrors = _validationErrors.value?.toMutableMap() ?: mutableMapOf()
        when (result) {
            is ValidationResult.Invalid -> currentErrors[field] = result.errorMessage
            is ValidationResult.Valid -> currentErrors.remove(field)
            is ValidationResult.Warning -> currentErrors.remove(field)
        }
        _validationErrors.value = currentErrors

        return result
    }

    /**
     * Select an Ethernet interface.
     *
     * @param interfaceName Interface name (e.g., "eth0")
     */
    fun selectInterface(interfaceName: String) {
        _selectedInterface.value = interfaceName
        refreshInterfaceDetails()
    }

    /**
     * Bring the selected interface administratively up or down.
     */
    fun setInterfaceEnabled(enabled: Boolean) {
        val iface = _selectedInterface.value ?: return
        _interfaceActionResult.value = ConfigResult.Loading
        val result = repository.setInterfaceEnabled(iface, enabled)
        if (result is OperationOutcome.Success) {
            _interfaceEnabled.value = enabled
            _interfaceActionResult.value = ConfigResult.Success
            refreshInterfaceDetails()
            refreshInterfaces()
        } else if (result is OperationOutcome.Failure) {
            val reason = result.throwable.message ?: "Unknown error"
            _interfaceActionResult.value = ConfigResult.Failure(reason)
            // Re-sync switch to actual link state
            refreshInterfaceDetails()
        }
    }

    /**
     * Refresh availability, admin-up state, and MAC for the selected interface.
     */
    fun refreshInterfaceDetails() {
        val iface = _selectedInterface.value ?: return
        _interfaceAvailable.value = repository.isInterfaceAvailable(iface)
        _interfaceEnabled.value = repository.isInterfaceUp(iface)
        _interfaceMac.value = repository.getEthernetMacAddress(iface)
    }

    /**
     * Refresh ethernet tethering active flag and address fields.
     *
     * @param forceAddresses when true, overwrite local/client fields from the service
     *   (used after start/stop). Otherwise only fill blank fields so user edits are kept.
     */
    fun refreshTetherStatus(forceAddresses: Boolean = false) {
        _tetherActive.value = repository.isEthernetTetheringActive()
        val local = repository.getEthernetTetherLocalIpv4()
        val client = repository.getEthernetTetherClientIpv4()
        if (forceAddresses || tetherLocalIpv4.value.isNullOrBlank()) {
            tetherLocalIpv4.value = local
        }
        if (forceAddresses || tetherClientIpv4.value.isNullOrBlank()) {
            tetherClientIpv4.value = client
        }
    }

    /**
     * Start ethernet tethering with the configured local/client CIDRs.
     * Empty fields resolve to product defaults via the AIDL service.
     */
    fun startEthernetTethering() {
        _tetherResult.value = ConfigResult.Loading
        val local = tetherLocalIpv4.value?.trim().orEmpty()
        val client = tetherClientIpv4.value?.trim().orEmpty()
        val result = repository.startEthernetTethering(local, client)
        if (result is OperationOutcome.Success) {
            _tetherActive.value = true
            _tetherResult.value = ConfigResult.Success
            refreshTetherStatus(forceAddresses = true)
        } else if (result is OperationOutcome.Failure) {
            val reason = result.throwable.message ?: "Unknown error"
            _tetherResult.value = ConfigResult.Failure(reason)
            refreshTetherStatus()
        }
    }

    /**
     * Stop ethernet tethering.
     */
    fun stopEthernetTethering() {
        _tetherResult.value = ConfigResult.Loading
        val result = repository.stopEthernetTethering()
        if (result is OperationOutcome.Success) {
            _tetherActive.value = false
            _tetherResult.value = ConfigResult.Success
            refreshTetherStatus(forceAddresses = true)
        } else if (result is OperationOutcome.Failure) {
            val reason = result.throwable.message ?: "Unknown error"
            _tetherResult.value = ConfigResult.Failure(reason)
            refreshTetherStatus()
        }
    }

    /**
     * Refresh the list of available Ethernet interfaces.
     * Also reads interface status via root (not dependent on DHCP).
     */
    fun refreshInterfaces() {
        val interfaces = repository.getAvailableInterfaces()
        _availableInterfaces.value = interfaces
        // If the currently selected interface is not in the list, auto-select the first one
        val current = _selectedInterface.value
        if (interfaces.isNotEmpty() && (current == null || current !in interfaces)) {
            _selectedInterface.value = interfaces[0]
        }

        refreshInterfaceDetails()

        // If the system NetworkMonitor didn't detect a connection (no DHCP),
        // complement with interface status read via root
        val systemStatus = networkStatus.value
        if (systemStatus == null || !systemStatus.isConnected) {
            val selectedIface = _selectedInterface.value ?: return
            val rootStatus = repository.getInterfaceStatusViaRoot(selectedIface)
            if (rootStatus != null && rootStatus.isConnected) {
                // Notify UI update via _rootNetworkStatus
                _rootNetworkStatus.value = rootStatus
            }
        }
    }

    /**
     * Apply the current configuration to the Ethernet interface.
     *
     * Sets configResult to Loading before application,
     * Success on success, and Failure on failure.
     */
    fun applyConfiguration() {
        val mode = _configMode.value ?: ConfigMode.DHCP

        val config = com.example.ethernetconfig.model.NetworkConfiguration(
            mode = mode,
            ipAddress = ipAddress.value ?: "",
            subnetMask = subnetMask.value ?: "",
            gateway = gateway.value ?: "",
            primaryDns = primaryDns.value ?: "",
            secondaryDns = secondaryDns.value ?: "",
            interfaceName = _selectedInterface.value ?: "eth0"
        )

        _configResult.value = ConfigResult.Loading

        val result = repository.applyConfiguration(config)
        if (result is OperationOutcome.Success) {
            _configResult.value = ConfigResult.Success
        } else if (result is OperationOutcome.Failure) {
            val reason = result.throwable.message ?: "Unknown error"
            _configResult.value = ConfigResult.Failure(reason)
        }
    }

    /**
     * Load configuration from persistent storage to restore the last saved state.
     */
    private fun loadStoredConfiguration() {
        val stored = repository.getStoredConfiguration() ?: return

        _configMode.value = stored.mode
        ipAddress.value = stored.ipAddress
        subnetMask.value = stored.subnetMask
        gateway.value = stored.gateway
        primaryDns.value = stored.primaryDns
        secondaryDns.value = stored.secondaryDns
    }

    /**
     * Update form validity.
     *
     * Form is always valid in DHCP mode.
     * In STATIC mode, it is valid if all required fields (IP, mask, gateway, primary DNS) are non-empty and have no validation errors.
     */
    private fun updateFormValidity() {
        val mode = _configMode.value
        if (mode == ConfigMode.DHCP) {
            _isFormValid.value = true
            return
        }

        val ip = ipAddress.value ?: ""
        val mask = subnetMask.value ?: ""
        val gw = gateway.value ?: ""
        val dns = primaryDns.value ?: ""

        // All required fields non-empty
        val allFilled = ip.isNotEmpty() && mask.isNotEmpty() && gw.isNotEmpty() && dns.isNotEmpty()

        // No validation errors
        val noErrors = _validationErrors.value?.isEmpty() ?: true

        // Each required field's format validation passes
        val ipValid = NetworkConfigValidator.validateIpAddress(ip) is ValidationResult.Valid
        val maskValid = NetworkConfigValidator.validateSubnetMask(mask) is ValidationResult.Valid
        val gwValid = NetworkConfigValidator.validateGateway(gw, ip, mask).let {
            it is ValidationResult.Valid || it is ValidationResult.Warning
        }
        val dnsValid = NetworkConfigValidator.validateDnsServer(dns) is ValidationResult.Valid

        _isFormValid.value = allFilled && noErrors && ipValid && maskValid && gwValid && dnsValid
    }

    /**
     * ViewModelProvider.Factory for creating EthernetConfigViewModel instances.
     *
     * @param application Android Application instance
     * @param repository Data repository
     */
    class Factory(
        private val application: Application,
        private val repository: EthernetConfigRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(EthernetConfigViewModel::class.java)) {
                return EthernetConfigViewModel(application, repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
