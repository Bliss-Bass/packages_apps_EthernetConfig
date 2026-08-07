package com.example.ethernetconfig.ui

import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.example.ethernetconfig.R
import com.example.ethernetconfig.model.ConfigMode
import com.example.ethernetconfig.model.ConfigResult
import com.example.ethernetconfig.model.Field
import com.example.ethernetconfig.model.NetworkStatus
import com.example.ethernetconfig.model.ValidationResult
import com.example.ethernetconfig.network.EthernetManagerWrapper
import com.example.ethernetconfig.network.NetworkMonitor
import com.example.ethernetconfig.repository.EthernetConfigRepository
import com.example.ethernetconfig.storage.ConfigStorage
import com.example.ethernetconfig.viewmodel.EthernetConfigViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.radiobutton.MaterialRadioButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Main Ethernet configuration activity.
 *
 * Responsible for UI display and user interaction, managing state via ViewModel.
 * Includes network mode switching, static IP configuration form, interface enable/disable,
 * ethernet tethering, network status display, and configuration application.
 */
class EthernetConfigActivity : AppCompatActivity() {

    private lateinit var viewModel: EthernetConfigViewModel
    private lateinit var networkMonitor: NetworkMonitor

    // Mode switch
    private lateinit var radioGroupMode: RadioGroup
    private lateinit var radioDhcp: MaterialRadioButton
    private lateinit var radioStatic: MaterialRadioButton

    // Interface selection
    private lateinit var actvInterfaceName: AutoCompleteTextView
    private lateinit var btnRefreshInterfaces: MaterialButton
    private lateinit var switchInterfaceEnabled: MaterialSwitch
    private lateinit var tvInterfaceAvailable: TextView
    private lateinit var tvInterfaceMac: TextView

    // Static config form
    private lateinit var cardStaticConfig: MaterialCardView
    private lateinit var tilIpAddress: TextInputLayout
    private lateinit var tilSubnetMask: TextInputLayout
    private lateinit var tilGateway: TextInputLayout
    private lateinit var tilPrimaryDns: TextInputLayout
    private lateinit var tilSecondaryDns: TextInputLayout
    private lateinit var etIpAddress: TextInputEditText
    private lateinit var etSubnetMask: TextInputEditText
    private lateinit var etGateway: TextInputEditText
    private lateinit var etPrimaryDns: TextInputEditText
    private lateinit var etSecondaryDns: TextInputEditText

    // Apply button + progress
    private lateinit var btnApplyConfig: MaterialButton
    private lateinit var progressIndicator: LinearProgressIndicator

    // Ethernet tethering
    private lateinit var switchTetherEnabled: MaterialSwitch
    private lateinit var tvTetherStatus: TextView
    private lateinit var tilTetherLocalIpv4: TextInputLayout
    private lateinit var tilTetherClientIpv4: TextInputLayout
    private lateinit var etTetherLocalIpv4: TextInputEditText
    private lateinit var etTetherClientIpv4: TextInputEditText

    // Network status panel
    private lateinit var viewConnectionIndicator: View
    private lateinit var tvConnectionStatus: TextView
    private lateinit var tvCurrentMode: TextView
    private lateinit var tvCurrentIp: TextView
    private lateinit var tvCurrentMask: TextView
    private lateinit var tvCurrentGateway: TextView
    private lateinit var tvCurrentDns: TextView

    /** Flag to suppress TextWatcher callbacks during programmatic updates. */
    private var suppressTextWatchers = false

    /** Flag to suppress switch listeners during programmatic updates. */
    private var suppressSwitchCallbacks = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Handle window decoration for freeform windows
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        }

        setContentView(R.layout.activity_ethernet_config)

        // --- Dependency injection ---
        val ethernetManager = EthernetManagerWrapper(applicationContext)
        networkMonitor = NetworkMonitor(applicationContext)
        val configStorage = ConfigStorage(applicationContext)
        val repository = EthernetConfigRepository(
            applicationContext,
            ethernetManager,
            networkMonitor,
            configStorage
        )
        val factory = EthernetConfigViewModel.Factory(application, repository)
        viewModel = ViewModelProvider(this, factory)[EthernetConfigViewModel::class.java]

        bindViews()
        setupInterfaceSelector()
        setupInterfaceEnableSwitch()
        setupModeSwitch()
        setupFormInputListeners()
        setupApplyButton()
        setupTetheringControls()
        observeViewModel()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Manage NetworkMonitor lifecycle
        networkMonitor.stopMonitoring()
    }

    // ---- View binding ----

    private fun bindViews() {
        radioGroupMode = findViewById(R.id.radioGroupMode)!!
        radioDhcp = findViewById(R.id.radioDhcp)!!
        radioStatic = findViewById(R.id.radioStatic)!!

        actvInterfaceName = findViewById(R.id.actvInterfaceName)!!
        btnRefreshInterfaces = findViewById(R.id.btnRefreshInterfaces)!!
        switchInterfaceEnabled = findViewById(R.id.switchInterfaceEnabled)!!
        tvInterfaceAvailable = findViewById(R.id.tvInterfaceAvailable)!!
        tvInterfaceMac = findViewById(R.id.tvInterfaceMac)!!

        cardStaticConfig = findViewById(R.id.cardStaticConfig)!!
        tilIpAddress = findViewById(R.id.tilIpAddress)!!
        tilSubnetMask = findViewById(R.id.tilSubnetMask)!!
        tilGateway = findViewById(R.id.tilGateway)!!
        tilPrimaryDns = findViewById(R.id.tilPrimaryDns)!!
        tilSecondaryDns = findViewById(R.id.tilSecondaryDns)!!
        etIpAddress = findViewById(R.id.etIpAddress)!!
        etSubnetMask = findViewById(R.id.etSubnetMask)!!
        etGateway = findViewById(R.id.etGateway)!!
        etPrimaryDns = findViewById(R.id.etPrimaryDns)!!
        etSecondaryDns = findViewById(R.id.etSecondaryDns)!!

        btnApplyConfig = findViewById(R.id.btnApplyConfig)!!
        progressIndicator = findViewById(R.id.progressIndicator)!!

        switchTetherEnabled = findViewById(R.id.switchTetherEnabled)!!
        tvTetherStatus = findViewById(R.id.tvTetherStatus)!!
        tilTetherLocalIpv4 = findViewById(R.id.tilTetherLocalIpv4)!!
        tilTetherClientIpv4 = findViewById(R.id.tilTetherClientIpv4)!!
        etTetherLocalIpv4 = findViewById(R.id.etTetherLocalIpv4)!!
        etTetherClientIpv4 = findViewById(R.id.etTetherClientIpv4)!!

        viewConnectionIndicator = findViewById(R.id.viewConnectionIndicator)!!
        tvConnectionStatus = findViewById(R.id.tvConnectionStatus)!!
        tvCurrentMode = findViewById(R.id.tvCurrentMode)!!
        tvCurrentIp = findViewById(R.id.tvCurrentIp)!!
        tvCurrentMask = findViewById(R.id.tvCurrentMask)!!
        tvCurrentGateway = findViewById(R.id.tvCurrentGateway)!!
        tvCurrentDns = findViewById(R.id.tvCurrentDns)!!
    }

    // ---- Interface selector ----

    private fun setupInterfaceSelector() {
        btnRefreshInterfaces.setOnClickListener {
            viewModel.refreshInterfaces()
            viewModel.refreshTetherStatus()
        }

        // Update ViewModel after manual user input or selection
        actvInterfaceName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val name = s?.toString()?.trim() ?: ""
                if (name.isNotEmpty()) {
                    viewModel.selectInterface(name)
                }
            }
        })

        // Observe available interfaces list, update dropdown suggestions
        viewModel.availableInterfaces.observe(this) { interfaces ->
            val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, interfaces)
            actvInterfaceName.setAdapter(adapter)

            // If current input is empty or default, and interfaces are enumerated, automatically fill the first one
            val current = actvInterfaceName.text.toString().trim()
            if (interfaces.isNotEmpty() && (current.isEmpty() || current == "eth0")) {
                val selected = viewModel.selectedInterface.value ?: interfaces[0]
                if (selected != current) {
                    actvInterfaceName.setText(selected, false)
                }
            }
        }
    }

    private fun setupInterfaceEnableSwitch() {
        switchInterfaceEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            viewModel.setInterfaceEnabled(isChecked)
        }
    }

    // ---- Mode switch ----

    private fun setupModeSwitch() {
        radioGroupMode.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == R.id.radioStatic) ConfigMode.STATIC else ConfigMode.DHCP
            suppressTextWatchers = true
            viewModel.setConfigMode(mode)
            suppressTextWatchers = false
        }
    }

    // ---- Form input listeners with real-time validation ----

    private fun setupFormInputListeners() {
        addFieldWatcher(etIpAddress, Field.IP_ADDRESS)
        addFieldWatcher(etSubnetMask, Field.SUBNET_MASK)
        addFieldWatcher(etGateway, Field.GATEWAY)
        addFieldWatcher(etPrimaryDns, Field.PRIMARY_DNS)
        addFieldWatcher(etSecondaryDns, Field.SECONDARY_DNS)
    }

    private fun addFieldWatcher(editText: TextInputEditText, field: Field) {
        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (suppressTextWatchers) return
                val value = s?.toString() ?: ""
                // Update ViewModel field value
                when (field) {
                    Field.IP_ADDRESS -> viewModel.ipAddress.value = value
                    Field.SUBNET_MASK -> viewModel.subnetMask.value = value
                    Field.GATEWAY -> viewModel.gateway.value = value
                    Field.PRIMARY_DNS -> viewModel.primaryDns.value = value
                    Field.SECONDARY_DNS -> viewModel.secondaryDns.value = value
                }
                // Trigger real-time validation
                if (value.isNotEmpty()) {
                    viewModel.validateField(field, value)
                }
            }
        })
    }

    // ---- Apply button ----

    private fun setupApplyButton() {
        btnApplyConfig.setOnClickListener {
            // Check for gateway subnet warning before applying
            val gw = viewModel.gateway.value ?: ""
            val ip = viewModel.ipAddress.value ?: ""
            val mask = viewModel.subnetMask.value ?: ""
            if (viewModel.configMode.value == ConfigMode.STATIC && gw.isNotEmpty()) {
                val gwResult = viewModel.validateField(Field.GATEWAY, gw)
                if (gwResult is ValidationResult.Warning) {
                    showGatewayWarningDialog()
                    return@setOnClickListener
                }
            }
            viewModel.applyConfiguration()
        }
    }

    // ---- Ethernet tethering ----

    private fun setupTetheringControls() {
        switchTetherEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            if (isChecked) {
                showTetherConfirmDialog()
            } else {
                viewModel.stopEthernetTethering()
            }
        }

        etTetherLocalIpv4.addTextChangedListener(simpleWatcher { value ->
            if (!suppressTextWatchers) {
                viewModel.tetherLocalIpv4.value = value
            }
        })
        etTetherClientIpv4.addTextChangedListener(simpleWatcher { value ->
            if (!suppressTextWatchers) {
                viewModel.tetherClientIpv4.value = value
            }
        })
    }

    private fun simpleWatcher(onChanged: (String) -> Unit): TextWatcher {
        return object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                onChanged(s?.toString() ?: "")
            }
        }
    }

    // ---- Observe ViewModel ----

    private fun observeViewModel() {
        // Observe config mode
        viewModel.configMode.observe(this) { mode ->
            when (mode) {
                ConfigMode.DHCP -> {
                    radioDhcp.isChecked = true
                    cardStaticConfig.visibility = View.GONE
                }
                ConfigMode.STATIC -> {
                    radioStatic.isChecked = true
                    cardStaticConfig.visibility = View.VISIBLE
                }
                null -> { /* no-op */ }
            }
            // Sync form fields from ViewModel
            syncFormFields()
        }

        // Observe validation errors
        viewModel.validationErrors.observe(this) { errors ->
            tilIpAddress.error = errors[Field.IP_ADDRESS]
            tilSubnetMask.error = errors[Field.SUBNET_MASK]
            tilGateway.error = errors[Field.GATEWAY]
            tilPrimaryDns.error = errors[Field.PRIMARY_DNS]
            tilSecondaryDns.error = errors[Field.SECONDARY_DNS]
        }

        // Observe form validity
        viewModel.isFormValid.observe(this) { isValid ->
            btnApplyConfig.isEnabled = isValid == true
        }

        // Observe config result
        viewModel.configResult.observe(this) { result ->
            when (result) {
                is ConfigResult.Loading -> {
                    progressIndicator.visibility = View.VISIBLE
                    btnApplyConfig.isEnabled = false
                }
                is ConfigResult.Success -> {
                    progressIndicator.visibility = View.GONE
                    btnApplyConfig.isEnabled = viewModel.isFormValid.value == true
                    Toast.makeText(this, R.string.msg_config_success, Toast.LENGTH_SHORT).show()
                }
                is ConfigResult.Failure -> {
                    progressIndicator.visibility = View.GONE
                    btnApplyConfig.isEnabled = viewModel.isFormValid.value == true
                    showErrorDialog(result.reason)
                }
                null -> { /* no-op */ }
            }
        }

        viewModel.interfaceEnabled.observe(this) { enabled ->
            if (switchInterfaceEnabled.isChecked != enabled) {
                suppressSwitchCallbacks = true
                switchInterfaceEnabled.isChecked = enabled == true
                suppressSwitchCallbacks = false
            }
        }

        viewModel.interfaceAvailable.observe(this) { available ->
            val value = if (available == true) {
                getString(R.string.value_yes)
            } else {
                getString(R.string.value_no)
            }
            tvInterfaceAvailable.text = getString(R.string.format_interface_available, value)
        }

        viewModel.interfaceMac.observe(this) { mac ->
            val display = mac?.takeIf { it.isNotBlank() } ?: getString(R.string.value_not_available)
            tvInterfaceMac.text = getString(R.string.format_interface_mac, display)
        }

        viewModel.interfaceActionResult.observe(this) { result ->
            when (result) {
                is ConfigResult.Success -> {
                    val enabled = viewModel.interfaceEnabled.value == true
                    Toast.makeText(
                        this,
                        if (enabled) R.string.msg_interface_enabled else R.string.msg_interface_disabled,
                        Toast.LENGTH_SHORT
                    ).show()
                }
                is ConfigResult.Failure -> showErrorDialog(result.reason)
                else -> { /* Loading / null */ }
            }
        }

        viewModel.tetherActive.observe(this) { active ->
            val isActive = active == true
            if (switchTetherEnabled.isChecked != isActive) {
                suppressSwitchCallbacks = true
                switchTetherEnabled.isChecked = isActive
                suppressSwitchCallbacks = false
            }
            tvTetherStatus.text = getString(
                if (isActive) R.string.tether_status_active else R.string.tether_status_inactive
            )
            etTetherLocalIpv4.isEnabled = !isActive
            etTetherClientIpv4.isEnabled = !isActive
        }

        viewModel.tetherLocalIpv4.observe(this) { value ->
            if (etTetherLocalIpv4.text?.toString() != value) {
                suppressTextWatchers = true
                etTetherLocalIpv4.setText(value ?: "")
                suppressTextWatchers = false
            }
        }

        viewModel.tetherClientIpv4.observe(this) { value ->
            if (etTetherClientIpv4.text?.toString() != value) {
                suppressTextWatchers = true
                etTetherClientIpv4.setText(value ?: "")
                suppressTextWatchers = false
            }
        }

        viewModel.tetherResult.observe(this) { result ->
            when (result) {
                is ConfigResult.Success -> {
                    val active = viewModel.tetherActive.value == true
                    Toast.makeText(
                        this,
                        if (active) R.string.msg_tether_started else R.string.msg_tether_stopped,
                        Toast.LENGTH_SHORT
                    ).show()
                }
                is ConfigResult.Failure -> {
                    // Revert switch to actual state on failure
                    suppressSwitchCallbacks = true
                    switchTetherEnabled.isChecked = viewModel.tetherActive.value == true
                    suppressSwitchCallbacks = false
                    showErrorDialog(result.reason)
                }
                else -> { /* Loading / null */ }
            }
        }

        // Observe network status
        viewModel.networkStatus.observe(this) { status ->
            updateNetworkStatusPanel(status)
            updateConfigEnabledState(status)

            // Automatically update interface name input box after connecting
            if (status != null && status.isConnected && status.interfaceName != null) {
                val current = actvInterfaceName.text.toString().trim()
                if (current != status.interfaceName) {
                    actvInterfaceName.setText(status.interfaceName, false)
                }
            }
        }

        // Observe network status read by root (complements cases the system cannot detect, like no DHCP)
        viewModel.rootNetworkStatus.observe(this) { status ->
            // Use root status only when system NetworkMonitor hasn't detected it
            val systemStatus = viewModel.networkStatus.value
            if (systemStatus == null || !systemStatus.isConnected) {
                updateNetworkStatusPanel(status)
            }
        }

        // Observe selected interface changes, sync to input box
        viewModel.selectedInterface.observe(this) { name ->
            if (name != null && name != actvInterfaceName.text.toString().trim()) {
                actvInterfaceName.setText(name, false)
            }
        }
    }

    // ---- Sync form fields from ViewModel (for mode switch pre-fill) ----

    private fun syncFormFields() {
        suppressTextWatchers = true
        etIpAddress.setText(viewModel.ipAddress.value ?: "")
        etSubnetMask.setText(viewModel.subnetMask.value ?: "")
        etGateway.setText(viewModel.gateway.value ?: "")
        etPrimaryDns.setText(viewModel.primaryDns.value ?: "")
        etSecondaryDns.setText(viewModel.secondaryDns.value ?: "")
        suppressTextWatchers = false
    }

    // ---- Network status panel update ----

    private fun updateNetworkStatusPanel(status: NetworkStatus?) {
        if (status == null) return

        val na = getString(R.string.value_not_available)

        if (status.isConnected) {
            setConnectionIndicatorColor(android.R.color.holo_green_dark)
            val ifaceName = status.interfaceName ?: ""
            tvConnectionStatus.text = if (ifaceName.isNotEmpty()) {
                "${getString(R.string.status_connected)} ($ifaceName)"
            } else {
                getString(R.string.status_connected)
            }
            tvCurrentMode.text = when (status.currentMode) {
                ConfigMode.DHCP -> getString(R.string.mode_dhcp)
                ConfigMode.STATIC -> getString(R.string.mode_static)
                null -> na
            }
            tvCurrentIp.text = status.currentIpAddress ?: na
            tvCurrentMask.text = status.currentSubnetMask ?: na
            tvCurrentGateway.text = status.currentGateway ?: na
            tvCurrentDns.text = status.currentDns?.joinToString(", ") ?: na
        } else {
            setConnectionIndicatorColor(android.R.color.holo_red_dark)
            tvConnectionStatus.text = getString(R.string.status_disconnected)
            tvCurrentMode.text = na
            tvCurrentIp.text = na
            tvCurrentMask.text = na
            tvCurrentGateway.text = na
            tvCurrentDns.text = na
        }
    }

    private fun setConnectionIndicatorColor(colorRes: Int) {
        val color = ContextCompat.getColor(this, colorRes)
        val bg = viewConnectionIndicator.background
        if (bg is GradientDrawable) {
            bg.setColor(color)
        } else {
            val drawable = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
            viewConnectionIndicator.background = drawable
        }
    }

    // ---- Disable config when network not connected ----

    private fun updateConfigEnabledState(status: NetworkStatus?) {
        // All controls are always available — users can preset DHCP or static IP configuration when not connected
        // The configuration takes effect automatically after the cable is plugged in
        val formValid = viewModel.isFormValid.value == true
        btnApplyConfig.isEnabled = formValid
    }

    // ---- Dialogs ----

    private fun showErrorDialog(reason: String) {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_error_title)
            .setMessage(reason)
            .setPositiveButton(R.string.dialog_btn_ok, null)
            .show()
    }

    private fun showGatewayWarningDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_gateway_warning_title)
            .setMessage(R.string.dialog_gateway_warning_message)
            .setPositiveButton(R.string.dialog_btn_continue) { _, _ ->
                viewModel.applyConfiguration()
            }
            .setNegativeButton(R.string.dialog_btn_cancel, null)
            .show()
    }

    private fun showTetherConfirmDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_tether_title)
            .setMessage(R.string.dialog_tether_message)
            .setPositiveButton(R.string.dialog_btn_continue) { _, _ ->
                viewModel.startEthernetTethering()
            }
            .setNegativeButton(R.string.dialog_btn_cancel) { _, _ ->
                suppressSwitchCallbacks = true
                switchTetherEnabled.isChecked = false
                suppressSwitchCallbacks = false
            }
            .setOnCancelListener {
                suppressSwitchCallbacks = true
                switchTetherEnabled.isChecked = false
                suppressSwitchCallbacks = false
            }
            .show()
    }
}
