package com.example.ethernetconfig.aidl

import android.content.Context
import android.net.LinkAddress
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.ethernetconfig.model.ConfigMode
import com.example.ethernetconfig.model.NetworkConfiguration
import com.example.ethernetconfig.network.EthernetManagerWrapper
import com.example.ethernetconfig.repository.EthernetConfigRepository
import com.example.ethernetconfig.storage.ConfigStorage
import com.example.ethernetconfig.util.OperationOutcome
import org.blissos.ethernet.BlissEthernetAssignment
import org.blissos.ethernet.IBlissEthernetServiceListener
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Maps Bliss AIDL calls to [EthernetManagerWrapper] / [EthernetConfigRepository]
 * and ethernet tethering via reflected [android.net.TetheringManager] APIs
 * (system/priv-app; not all symbols are in the public SDK compile classpath).
 */
class BlissEthernetController(context: Context) {

    private val appContext = context.applicationContext
    private val ethernetManager = EthernetManagerWrapper(appContext)
    private val repository = EthernetConfigRepository(
        context = appContext,
        ethernetManager = ethernetManager,
        networkMonitor = com.example.ethernetconfig.network.NetworkMonitor(appContext),
        configStorage = ConfigStorage(appContext)
    )

    private val availabilityMonitor = BlissEthernetAvailabilityMonitor(
        context = appContext,
        ethernetManager = ethernetManager,
        listenerProvider = { listener }
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { mainHandler.post(it) }

    private val tetherActive = AtomicBoolean(false)

    @Volatile
    private var lastTetherLocalIpv4: String = EthernetTetherAddresses.DEFAULT_LOCAL

    @Volatile
    private var lastTetherClientIpv4: String = EthernetTetherAddresses.DEFAULT_CLIENT

    @Volatile
    private var tetheringCallbackProxy: Any? = null

    @Volatile
    private var listener: IBlissEthernetServiceListener? = null

    fun startAvailabilityMonitoring() {
        availabilityMonitor.start()
        ensureTetheringCallback()
    }

    fun stopAvailabilityMonitoring() {
        availabilityMonitor.stop()
        unregisterTetheringCallback()
    }

    fun setListener(listener: IBlissEthernetServiceListener?) {
        this.listener = listener
        if (listener != null) {
            availabilityMonitor.snapshotToListener(listener)
        }
    }

    fun getAvailableInterfaces(): Array<String> {
        return repository.getAvailableInterfaces().toTypedArray()
    }

    fun isAvailable(iface: String): Boolean {
        return ethernetManager.isInterfaceAvailable(iface)
    }

    fun setInterfaceUp(iface: String) {
        ethernetManager.setInterfaceUp(iface)
    }

    fun setInterfaceDown(iface: String) {
        ethernetManager.setInterfaceDown(iface)
    }

    fun getEthernetMacAddress(ifname: String): String {
        return ethernetManager.getEthernetMacAddress(ifname)
    }

    fun getIpAssignment(iface: String): Int {
        val config = ethernetManager.getConfiguration(iface) ?: return BlissEthernetAssignment.UNASSIGNED
        return when (config.mode) {
            ConfigMode.DHCP -> BlissEthernetAssignment.DHCP
            ConfigMode.STATIC -> BlissEthernetAssignment.STATIC
        }
    }

    fun setIpAssignment(iface: String, assignment: Int) {
        when (BlissEthernetAssignment.normalize(assignment)) {
            BlissEthernetAssignment.DHCP ->
                apply(iface, NetworkConfiguration(mode = ConfigMode.DHCP, interfaceName = iface))
            BlissEthernetAssignment.STATIC -> {
                val current = ethernetManager.getConfiguration(iface)
                    ?: NetworkConfiguration(mode = ConfigMode.STATIC, interfaceName = iface)
                apply(iface, current.copy(mode = ConfigMode.STATIC, interfaceName = iface))
            }
            BlissEthernetAssignment.UNASSIGNED -> ethernetManager.setInterfaceDown(iface)
            else -> throw IllegalArgumentException("Unknown IP assignment: $assignment")
        }
    }

    fun getIpAddress(iface: String): String {
        val config = ethernetManager.getConfiguration(iface) ?: return ""
        if (config.mode != ConfigMode.STATIC || config.ipAddress.isEmpty()) {
            return ""
        }
        val prefix = ethernetManager.subnetMaskToPrefixLength(config.subnetMask)
        return "${config.ipAddress}/$prefix"
    }

    fun setIpAddress(iface: String, ipAddress: String) {
        val (ip, prefix) = EthernetTetherAddresses.parseIpCidr(ipAddress)
        val mask = ethernetManager.prefixLengthToSubnetMask(prefix)
        val current = ethernetManager.getConfiguration(iface)
            ?: NetworkConfiguration(mode = ConfigMode.STATIC, interfaceName = iface)
        apply(
            iface,
            current.copy(
                mode = ConfigMode.STATIC,
                ipAddress = ip,
                subnetMask = mask,
                interfaceName = iface
            )
        )
    }

    fun getGateway(iface: String): String {
        return ethernetManager.getConfiguration(iface)?.gateway ?: ""
    }

    fun setGateway(iface: String, gateway: String) {
        val current = ethernetManager.getConfiguration(iface)
            ?: NetworkConfiguration(mode = ConfigMode.STATIC, interfaceName = iface)
        apply(
            iface,
            current.copy(
                mode = ConfigMode.STATIC,
                gateway = gateway,
                interfaceName = iface
            )
        )
    }

    fun getDnses(iface: String): Array<String> {
        val config = ethernetManager.getConfiguration(iface) ?: return emptyArray()
        return listOfNotNull(
            config.primaryDns.takeIf { it.isNotEmpty() },
            config.secondaryDns.takeIf { it.isNotEmpty() }
        ).toTypedArray()
    }

    fun setDnses(iface: String, dnses: Array<String>) {
        val current = ethernetManager.getConfiguration(iface)
            ?: NetworkConfiguration(mode = ConfigMode.STATIC, interfaceName = iface)
        apply(
            iface,
            current.copy(
                mode = ConfigMode.STATIC,
                primaryDns = dnses.getOrElse(0) { "" },
                secondaryDns = dnses.getOrElse(1) { "" },
                interfaceName = iface
            )
        )
    }

    fun startEthernetTethering(localIpv4: String?, clientIpv4: String?) {
        val tm = getTetheringManager()
            ?: throw IllegalStateException("TetheringManager is unavailable")
        ensureTetheringCallback()

        val (local, client) = EthernetTetherAddresses.resolvePair(localIpv4, clientIpv4)
        val localAddr = linkAddressFromCidr(local)
        val clientAddr = linkAddressFromCidr(client)

        lastTetherLocalIpv4 = local
        lastTetherClientIpv4 = client

        try {
            val request = buildEthernetTetheringRequest(localAddr, clientAddr)
            val callbackClass = Class.forName("android.net.TetheringManager\$StartTetheringCallback")
            val callback = Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { _, method, args ->
                when (method.name) {
                    "onTetheringStarted" -> {
                        Log.i(TAG, "Ethernet tethering started ($local / $client)")
                        tetherActive.set(true)
                    }
                    "onTetheringFailed" -> {
                        val error = args?.getOrNull(0)
                        Log.e(TAG, "Ethernet tethering failed: error=$error")
                        tetherActive.set(false)
                    }
                }
                null
            }

            val startMethod = tm.javaClass.getMethod(
                "startTethering",
                Class.forName("android.net.TetheringManager\$TetheringRequest"),
                Executor::class.java,
                callbackClass
            )
            startMethod.invoke(tm, request, mainExecutor, callback)
        } catch (e: SecurityException) {
            throw IllegalStateException("Missing TETHER_PRIVILEGED for ethernet tethering", e)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            val cause = e.cause ?: e
            if (cause is IllegalArgumentException) throw cause
            if (cause is SecurityException) {
                throw IllegalStateException("Missing TETHER_PRIVILEGED for ethernet tethering", cause)
            }
            throw IllegalStateException("Failed to start ethernet tethering: ${cause.message}", cause)
        }
    }

    fun stopEthernetTethering() {
        val tm = getTetheringManager()
            ?: throw IllegalStateException("TetheringManager is unavailable")
        try {
            val stopMethod = tm.javaClass.getMethod("stopTethering", Int::class.javaPrimitiveType)
            stopMethod.invoke(tm, TETHERING_ETHERNET)
            tetherActive.set(false)
            Log.i(TAG, "Ethernet tethering stopped")
        } catch (e: Exception) {
            val cause = e.cause ?: e
            throw IllegalStateException("Failed to stop ethernet tethering: ${cause.message}", cause)
        }
    }

    fun isEthernetTetheringActive(): Boolean = tetherActive.get()

    fun getEthernetTetherLocalIpv4(): String = lastTetherLocalIpv4

    fun getEthernetTetherClientIpv4(): String = lastTetherClientIpv4

    private fun getTetheringManager(): Any? {
        return try {
            val clazz = Class.forName("android.net.TetheringManager")
            appContext.getSystemService(clazz)
        } catch (e: Exception) {
            Log.w(TAG, "TetheringManager unavailable: ${e.message}")
            null
        }
    }

    private fun buildEthernetTetheringRequest(localAddr: Any, clientAddr: Any): Any {
        val builderClass = Class.forName("android.net.TetheringManager\$TetheringRequest\$Builder")
        val builder = builderClass.getConstructor(Int::class.javaPrimitiveType)
            .newInstance(TETHERING_ETHERNET)
        builderClass.getMethod("setStaticIpv4Addresses", LinkAddress::class.java, LinkAddress::class.java)
            .invoke(builder, localAddr, clientAddr)
        builderClass.getMethod("setShouldShowEntitlementUi", Boolean::class.javaPrimitiveType)
            .invoke(builder, false)
        builderClass.getMethod("setExemptFromEntitlementCheck", Boolean::class.javaPrimitiveType)
            .invoke(builder, true)
        return builderClass.getMethod("build").invoke(builder)
            ?: throw IllegalStateException("TetheringRequest.Builder.build() returned null")
    }

    private fun ensureTetheringCallback() {
        if (tetheringCallbackProxy != null) return
        val tm = getTetheringManager() ?: return
        try {
            val callbackClass = Class.forName("android.net.TetheringManager\$TetheringEventCallback")
            val proxy = Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { _, method, args ->
                if (method.name == "onTetheredInterfacesChanged") {
                    @Suppress("UNCHECKED_CAST")
                    val interfaces = args?.getOrNull(0) as? List<*>
                    if (interfaces != null && interfaces.isEmpty()) {
                        tetherActive.set(false)
                    }
                }
                null
            }
            tm.javaClass.getMethod(
                "registerTetheringEventCallback",
                Executor::class.java,
                callbackClass
            ).invoke(tm, mainExecutor, proxy)
            tetheringCallbackProxy = proxy
        } catch (e: Exception) {
            Log.w(TAG, "registerTetheringEventCallback failed: ${e.message}")
        }
    }

    private fun unregisterTetheringCallback() {
        val proxy = tetheringCallbackProxy ?: return
        val tm = getTetheringManager() ?: return
        try {
            val callbackClass = Class.forName("android.net.TetheringManager\$TetheringEventCallback")
            tm.javaClass.getMethod("unregisterTetheringEventCallback", callbackClass)
                .invoke(tm, proxy)
        } catch (e: Exception) {
            Log.w(TAG, "unregisterTetheringEventCallback failed: ${e.message}")
        }
        tetheringCallbackProxy = null
    }

    private fun linkAddressFromCidr(cidr: String): Any {
        val (ip, prefix) = EthernetTetherAddresses.parseIpCidr(cidr)
        val inet = InetAddress.getByName(ip)
        return try {
            // Public in platform; may be hidden in app SDK stubs — use reflection.
            val ctor = LinkAddress::class.java.getConstructor(
                InetAddress::class.java,
                Int::class.javaPrimitiveType
            )
            ctor.isAccessible = true
            ctor.newInstance(inet, prefix)
        } catch (e: Exception) {
            // Fallback: string constructor (system API)
            val ctor = LinkAddress::class.java.getConstructor(String::class.java)
            ctor.isAccessible = true
            ctor.newInstance(cidr)
        }
    }

    private fun apply(iface: String, config: NetworkConfiguration) {
        val outcome = if (config.mode == ConfigMode.DHCP) {
            ethernetManager.setDhcpMode(iface)
        } else {
            ethernetManager.setConfiguration(config, iface)
        }
        if (outcome is OperationOutcome.Failure) {
            throw IllegalStateException(
                outcome.throwable.message ?: "Failed to apply ethernet configuration on $iface",
                outcome.throwable
            )
        }
    }

    companion object {
        private const val TAG = "BlissEthernetCtrl"
        /** [android.net.TetheringManager.TETHERING_ETHERNET] */
        private const val TETHERING_ETHERNET = 5
    }
}
