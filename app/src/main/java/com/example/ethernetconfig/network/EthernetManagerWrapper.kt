package com.example.ethernetconfig.network

import android.content.Context
import android.util.Log
import com.example.ethernetconfig.model.ConfigMode
import com.example.ethernetconfig.model.NetworkConfiguration
import com.example.ethernetconfig.model.NetworkStatus
import com.example.ethernetconfig.util.OperationOutcome
import java.net.InetAddress
import java.lang.reflect.Method

/**
 * EthernetManager reflection call wrapper.
 *
 * EthernetManager is a hidden Android API and cannot be directly accessed by normal applications.
 * This class uses reflection to obtain an EthernetManager instance and call its methods,
 * implementing DHCP / static IP configuration switching for Ethernet interfaces.
 *
 * Requires android.permission.CONNECTIVITY_INTERNAL or system signature permissions.
 *
 * @param context Android context, used to obtain system services
 */
class EthernetManagerWrapper(private val context: Context) {

    private val ethernetManager: Any? = try {
        context.getSystemService("ethernet")
    } catch (e: Exception) {
        Log.w(TAG, "Failed to get EthernetManager service", e)
        null
    }

    /**
     * Read the current Ethernet configuration.
     *
     * Calls EthernetManager.getConfiguration() via reflection to get the current
     * IpConfiguration, then parses the IP address, subnet mask, gateway, and DNS information.
     *
     * @return Current network configuration, or null if EthernetManager is unavailable or reading fails
     */
    fun getConfiguration(): NetworkConfiguration? {
        val iface = getAvailableInterfaces().firstOrNull() ?: "eth0"
        return getConfiguration(iface)
    }

    /**
     * Read the current configuration for a specific Ethernet interface.
     */
    fun getConfiguration(interfaceName: String): NetworkConfiguration? {
        val manager = ethernetManager
        if (manager != null) {
            try {
                val getConfigMethod = try {
                    manager.javaClass.getMethod("getConfiguration", String::class.java)
                } catch (e: NoSuchMethodException) {
                    try {
                        manager.javaClass.getMethod("getConfiguration")
                    } catch (e2: NoSuchMethodException) {
                        manager.javaClass.getDeclaredMethod("getConfiguration")
                    }
                }
                getConfigMethod.isAccessible = true
                val ipConfiguration = if (getConfigMethod.parameterCount == 1) {
                    getConfigMethod.invoke(manager, interfaceName)
                } else {
                    getConfigMethod.invoke(manager)
                }

                if (ipConfiguration != null) {
                    return parseIpConfiguration(ipConfiguration).copy(interfaceName = interfaceName)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to get config via EthernetManager for $interfaceName", e)
            }
        }

        if (hasRootAccess()) {
            return getConfigurationViaRoot(interfaceName)
        }

        return null
    }

    /**
     * Returns whether the given interface is available to the system Ethernet stack.
     */
    fun isInterfaceAvailable(iface: String): Boolean {
        val manager = ethernetManager
        if (manager != null) {
            try {
                val method = manager.javaClass.getMethod("isAvailable", String::class.java)
                return method.invoke(manager, iface) as? Boolean ?: false
            } catch (_: Exception) {
                // Fall through to interface list check
            }
        }
        return getAvailableInterfaces().contains(iface)
    }

    fun setInterfaceUp(iface: String) {
        setInterfaceLinkState(iface, up = true)
    }

    fun setInterfaceDown(iface: String) {
        setInterfaceLinkState(iface, up = false)
    }

    /**
     * Whether the interface is administratively up (IFF_UP), independent of carrier.
     * Reads `/sys/class/net/<iface>/flags` when possible.
     */
    fun isInterfaceUp(iface: String): Boolean {
        try {
            val flagsFile = java.io.File("/sys/class/net/$iface/flags")
            if (flagsFile.canRead()) {
                val flagsText = flagsFile.readText().trim()
                val flags = flagsText.removePrefix("0x").toLongOrNull(16)
                    ?: flagsText.toLongOrNull()
                if (flags != null) {
                    // IFF_UP = 0x1
                    return (flags and 0x1L) != 0L
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read flags for $iface", e)
        }

        return try {
            val networkInterface = java.net.NetworkInterface.getByName(iface)
            networkInterface != null && networkInterface.isUp
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read isUp via NetworkInterface for $iface", e)
            false
        }
    }

    fun getEthernetMacAddress(ifname: String): String {
        try {
            val addressFile = java.io.File("/sys/class/net/$ifname/address")
            if (addressFile.canRead()) {
                return addressFile.readText().trim()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read MAC from sysfs for $ifname", e)
        }

        return try {
            val networkInterface = java.net.NetworkInterface.getByName(ifname)
            networkInterface?.hardwareAddress
                ?.joinToString(":") { byte -> "%02x".format(byte) }
                ?: ""
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read MAC via NetworkInterface for $ifname", e)
            ""
        }
    }

    private fun setInterfaceLinkState(iface: String, up: Boolean) {
        val state = if (up) "up" else "down"
        if (hasRootAccess()) {
            execRoot("ip link set $iface $state")
            return
        }

        val manager = ethernetManager
        if (manager != null) {
            try {
                val methodName = if (up) "enableEthernet" else "disableEthernet"
                val method = manager.javaClass.getMethod(methodName, String::class.java)
                method.invoke(manager, iface)
                return
            } catch (e: Exception) {
                Log.w(TAG, "EthernetManager $state failed for $iface", e)
            }
        }

        try {
            Runtime.getRuntime().exec(arrayOf("ip", "link", "set", iface, state)).waitFor()
        } catch (e: Exception) {
            throw IllegalStateException("Failed to set $iface $state", e)
        }
    }

    /**
     * Read the network status of a specified interface via root privileges (independent of system NetworkCallback).
     * Even if there is no DHCP server, the link state can be read as long as there is a physical connection.
     */
    fun getInterfaceStatusViaRoot(interfaceName: String): NetworkStatus? {
        if (!hasRootAccess()) return null
        return try {
            val linkOutput = execRoot("ip link show $interfaceName")

            // Check if interface exists
            if (linkOutput.isEmpty() || linkOutput.contains("does not exist")) return null

            // Check physical connection status: LOWER_UP indicates the cable is plugged in
            val isPhysicallyConnected = linkOutput.contains("LOWER_UP")
            // UP indicates the interface is enabled
            val isUp = linkOutput.contains(",UP") || linkOutput.contains("<UP")

            // Read IP address
            val addrOutput = try { execRoot("ip -4 addr show $interfaceName") } catch (_: Exception) { "" }
            val inetRegex = Regex("""inet (\d+\.\d+\.\d+\.\d+)/(\d+)""")
            val inetMatch = inetRegex.find(addrOutput)

            val ipAddress = inetMatch?.groupValues?.get(1)
            val prefix = inetMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val subnetMask = if (prefix > 0) prefixLengthToSubnetMask(prefix) else null

            // Read gateway
            val routeOutput = try { execRoot("ip route show default dev $interfaceName") } catch (_: Exception) { "" }
            val gwRegex = Regex("""default via (\d+\.\d+\.\d+\.\d+)""")
            val gateway = gwRegex.find(routeOutput)?.groupValues?.get(1)

            // Read DNS
            val dnsOutput = try { execRoot("getprop net.dns1") } catch (_: Exception) { "" }
            val dns = if (dnsOutput.isNotEmpty()) listOf(dnsOutput) else null

            NetworkStatus(
                isConnected = isPhysicallyConnected || ipAddress != null,
                currentMode = if (ipAddress != null) ConfigMode.STATIC else null,
                currentIpAddress = ipAddress,
                currentSubnetMask = subnetMask,
                currentGateway = gateway,
                currentDns = dns,
                interfaceName = interfaceName
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to get interface status via root", e)
            null
        }
    }

    /**
     * Read the current network configuration via root privileges.
     */
    private fun getConfigurationViaRoot(interfaceName: String): NetworkConfiguration? {
        return try {
            val iface = interfaceName

            val addrOutput = execRoot("ip addr show $iface")

            // Parse IP address: inet 192.168.1.100/24
            val inetRegex = Regex("""inet (\d+\.\d+\.\d+\.\d+)/(\d+)""")
            val inetMatch = inetRegex.find(addrOutput)

            if (inetMatch != null) {
                val ip = inetMatch.groupValues[1]
                val prefix = inetMatch.groupValues[2].toInt()
                val mask = prefixLengthToSubnetMask(prefix)

                // Parse gateway
                val routeOutput = try { execRoot("ip route show default dev $iface") } catch (_: Exception) { "" }
                val gwRegex = Regex("""default via (\d+\.\d+\.\d+\.\d+)""")
                val gateway = routeOutput.let { gwRegex.find(it)?.groupValues?.get(1) } ?: ""

                NetworkConfiguration(
                    mode = ConfigMode.STATIC,
                    ipAddress = ip,
                    subnetMask = mask,
                    gateway = gateway,
                    interfaceName = iface
                )
            } else {
                NetworkConfiguration(mode = ConfigMode.DHCP, interfaceName = iface)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to get config via root", e)
            null
        }
    }

    /**
     * Apply static IP configuration to the Ethernet interface (default interface).
     */
    fun setConfiguration(config: NetworkConfiguration): OperationOutcome {
        val iface = config.interfaceName.takeIf { it.isNotEmpty() } ?: "eth0"
        return setConfiguration(config, iface)
    }

    /**
     * Switch the Ethernet interface to DHCP mode (default interface).
     */
    fun setDhcpMode(): OperationOutcome {
        return setDhcpMode("eth0")
    }

    /**
     * Check if there is root access.
     */
    fun hasRootAccess(): Boolean {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor()
            output.contains("uid=0")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Check if EthernetManager is available.
     *
     * @return true if EthernetManager instance was successfully obtained, false otherwise
     */
    fun isAvailable(): Boolean = ethernetManager != null

    /**
     * Get a list of all available Ethernet interface names.
     *
     * Prioritize calling EthernetManager.getAvailableInterfaces() via reflection,
     * if unavailable, enumerate Ethernet interfaces via NetworkInterface.
     *
     * @return List of Ethernet interface names (e.g., ["eth0", "eth1"]), returns empty list if no interfaces are available
     */
    fun getAvailableInterfaces(): List<String> {
        // Merge results from all methods, deduplicate and sort
        val all = mutableSetOf<String>()
        all.addAll(getInterfacesFromEthernetManager())
        // Prioritize executing ip link with root (can see all interfaces, including those without DHCP)
        all.addAll(getInterfacesFromIpCommandRoot())
        all.addAll(getInterfacesFromIpCommand())
        all.addAll(getInterfacesFromSysfs())
        all.addAll(getInterfacesFromNetworkInterface())
        return all.sorted()
    }

    /** Method 1: Obtain via EthernetManager reflection */
    private fun getInterfacesFromEthernetManager(): List<String> {
        val manager = ethernetManager ?: return emptyList()
        return try {
            val method = manager.javaClass.getMethod("getAvailableInterfaces")
            @Suppress("UNCHECKED_CAST")
            val interfaces = method.invoke(manager) as? Array<String>
            interfaces?.toList() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Method 2: Enumerate all interfaces by executing "ip link show" via root.
     * Can see interfaces without DHCP or IP (visible as long as physically connected).
     */
    private fun getInterfacesFromIpCommandRoot(): List<String> {
        if (!hasRootAccess()) return emptyList()
        return try {
            val output = execRoot("ip link show")
            val regex = Regex("""^\d+:\s+(\S+):""", RegexOption.MULTILINE)
            regex.findAll(output)
                .map { it.groupValues[1] }
                .filter { name ->
                    val lower = name.toLowerCase()
                    lower.startsWith("eth") || lower.startsWith("en") || lower.startsWith("usb")
                }
                .toList()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enumerate interfaces via root ip command", e)
            emptyList()
        }
    }

    /**
     * Method 3: Via standard permission "ip link show" command.
     */
    private fun getInterfacesFromIpCommand(): List<String> {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("ip", "link", "show"))
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor()

            // Parse ip link show output, format like:
            // 1: lo: <LOOPBACK,UP,LOWER_UP> ...
            // 2: eth0: <BROADCAST,MULTICAST> ...
            // 3: wlan0: <BROADCAST,MULTICAST,UP,LOWER_UP> ...
            val regex = Regex("""^\d+:\s+(\S+):""", RegexOption.MULTILINE)
            regex.findAll(output)
                .map { it.groupValues[1] }
                .filter { name ->
                    val lower = name.toLowerCase()
                    lower.startsWith("eth") || lower.startsWith("en") || lower.startsWith("usb")
                }
                .toList()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enumerate interfaces via ip command", e)
            emptyList()
        }
    }

    /** Method 3: Read via /sys/class/net/ (may be restricted by SELinux) */
    private fun getInterfacesFromSysfs(): List<String> {
        return try {
            val netDir = java.io.File("/sys/class/net")
            if (netDir.exists() && netDir.isDirectory) {
                netDir.listFiles()
                    ?.map { it.name }
                    ?.filter { name ->
                        val lower = name.toLowerCase()
                        lower.startsWith("eth") || lower.startsWith("en") || lower.startsWith("usb")
                    }
                    ?.filter { name ->
                        val typeFile = java.io.File("/sys/class/net/$name/type")
                        try {
                            typeFile.readText().trim() == "1" // ARPHRD_ETHER
                        } catch (_: Exception) {
                            true
                        }
                    }
                    ?: emptyList()
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enumerate interfaces from /sys/class/net", e)
            emptyList()
        }
    }

    /** Method 4: Via NetworkInterface (can only see UP interfaces) */
    private fun getInterfacesFromNetworkInterface(): List<String> {
        return try {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { iface ->
                    val name = iface.name.toLowerCase()
                    !iface.isLoopback && !iface.isVirtual &&
                    (name.startsWith("eth") || name.startsWith("en") || name.startsWith("usb"))
                }
                ?.map { iface -> iface.name }
                ?: emptyList()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enumerate network interfaces", e)
            emptyList()
        }
    }

    /**
     * Apply static IP configuration to the specified Ethernet interface.
     *
     * @param config Network configuration to apply
     * @param interfaceName Target interface name (e.g., "eth0")
     * @return Result.success on success, Result.failure with exception on failure
     */
    fun setConfiguration(config: NetworkConfiguration, interfaceName: String): OperationOutcome {
        // Option 1: Configure via root + ip command (most reliable)
        if (hasRootAccess()) {
            return setConfigurationViaRoot(config, interfaceName)
        }

        // Option 2: Via EthernetManager API/reflection
        val manager = ethernetManager
            ?: return OperationOutcome.Failure(IllegalStateException("EthernetManager is not available and no root access"))
        return try {
            val ipConfiguration = buildStaticIpConfiguration(config)

            // Android 13+ (API 33): Prioritize using official updateConfiguration API
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                try {
                    val updateRequestClass = Class.forName("android.net.EthernetNetworkUpdateRequest")
                    val builderClass = Class.forName("android.net.EthernetNetworkUpdateRequest\$Builder")
                    val builder = builderClass.getDeclaredConstructor().newInstance()

                    val setIpConfig = builderClass.getMethod("setIpConfiguration", ipConfiguration.javaClass)
                    setIpConfig.invoke(builder, ipConfiguration)

                    val buildMethod = builderClass.getMethod("build")
                    val request = buildMethod.invoke(builder)

                    val updateMethod = manager.javaClass.getMethod(
                        "updateConfiguration",
                        String::class.java,
                        updateRequestClass,
                        java.util.concurrent.Executor::class.java,
                        Class.forName("android.os.OutcomeReceiver")
                    )
                    // Using synchronous way: pass null callback, use try-catch to capture
                    updateMethod.invoke(manager, interfaceName, request,
                        context.mainExecutor, null)
                    return OperationOutcome.Success
                } catch (e: Exception) {
                    Log.d(TAG, "updateConfiguration failed: ${e.message}, trying setConfiguration")
                }
            }

            // Fallback: setConfiguration(String, IpConfiguration)
            try {
                val setConfigMethod = try {
                    manager.javaClass.getMethod("setConfiguration", String::class.java, ipConfiguration.javaClass)
                } catch (e: NoSuchMethodException) {
                    manager.javaClass.getDeclaredMethod("setConfiguration", String::class.java, ipConfiguration.javaClass)
                }
                setConfigMethod.isAccessible = true
                setConfigMethod.invoke(manager, interfaceName, ipConfiguration)
            } catch (e: NoSuchMethodException) {
                val setConfigMethod = try {
                    manager.javaClass.getMethod("setConfiguration", ipConfiguration.javaClass)
                } catch (e: NoSuchMethodException) {
                    manager.javaClass.getDeclaredMethod("setConfiguration", ipConfiguration.javaClass)
                }
                setConfigMethod.isAccessible = true
                setConfigMethod.invoke(manager, ipConfiguration)
            }
            OperationOutcome.Success
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set ethernet configuration on $interfaceName", e)
            OperationOutcome.Failure(e)
        }
    }

    /**
     * Switch the specified Ethernet interface to DHCP mode.
     *
     * @param interfaceName Target interface name (e.g., "eth0")
     * @return Result.success on success, Result.failure with exception on failure
     */
    fun setDhcpMode(interfaceName: String): OperationOutcome {
        // Option 1: Via root + dhcpcd/ip command
        if (hasRootAccess()) {
            return setDhcpViaRoot(interfaceName)
        }

        // Option 2: Via EthernetManager API/reflection
        val manager = ethernetManager
            ?: return OperationOutcome.Failure(IllegalStateException("EthernetManager is not available and no root access"))
        return try {
            val ipConfiguration = buildDhcpIpConfiguration()

            // Android 13+ (API 33): Prioritize using official updateConfiguration API
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                try {
                    val updateRequestClass = Class.forName("android.net.EthernetNetworkUpdateRequest")
                    val builderClass = Class.forName("android.net.EthernetNetworkUpdateRequest\$Builder")
                    val builder = builderClass.getDeclaredConstructor().newInstance()

                    val setIpConfig = builderClass.getMethod("setIpConfiguration", ipConfiguration.javaClass)
                    setIpConfig.invoke(builder, ipConfiguration)

                    val buildMethod = builderClass.getMethod("build")
                    val request = buildMethod.invoke(builder)

                    val updateMethod = manager.javaClass.getMethod(
                        "updateConfiguration",
                        String::class.java,
                        updateRequestClass,
                        java.util.concurrent.Executor::class.java,
                        Class.forName("android.os.OutcomeReceiver")
                    )
                    updateMethod.invoke(manager, interfaceName, request,
                        context.mainExecutor, null)
                    return OperationOutcome.Success
                } catch (e: Exception) {
                    Log.d(TAG, "updateConfiguration DHCP failed: ${e.message}, trying setConfiguration")
                }
            }

            // Fallback
            try {
                val setConfigMethod = try {
                    manager.javaClass.getMethod("setConfiguration", String::class.java, ipConfiguration.javaClass)
                } catch (e: NoSuchMethodException) {
                    manager.javaClass.getDeclaredMethod("setConfiguration", String::class.java, ipConfiguration.javaClass)
                }
                setConfigMethod.isAccessible = true
                setConfigMethod.invoke(manager, interfaceName, ipConfiguration)
            } catch (e: NoSuchMethodException) {
                val setConfigMethod = try {
                    manager.javaClass.getMethod("setConfiguration", ipConfiguration.javaClass)
                } catch (e: NoSuchMethodException) {
                    manager.javaClass.getDeclaredMethod("setConfiguration", ipConfiguration.javaClass)
                }
                setConfigMethod.isAccessible = true
                setConfigMethod.invoke(manager, ipConfiguration)
            }
            OperationOutcome.Success
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set DHCP mode on $interfaceName", e)
            OperationOutcome.Failure(e)
        }
    }

    // ---- Private helpers ----

    /**
     * Parse IpConfiguration object and extract network configuration parameters.
     */
    private fun parseIpConfiguration(ipConfiguration: Any): NetworkConfiguration {
        val ipAssignment = getIpAssignment(ipConfiguration)
        val mode = if (ipAssignment == "STATIC") ConfigMode.STATIC else ConfigMode.DHCP

        if (mode == ConfigMode.DHCP) {
            return NetworkConfiguration(mode = ConfigMode.DHCP)
        }

        val staticConfig = getStaticIpConfiguration(ipConfiguration)
            ?: return NetworkConfiguration(mode = ConfigMode.STATIC)

        val ipAddress = extractIpAddress(staticConfig)
        val prefixLength = extractPrefixLength(staticConfig)
        val subnetMask = prefixLengthToSubnetMask(prefixLength)
        val gateway = extractGateway(staticConfig)
        val dnsServers = extractDnsServers(staticConfig)

        return NetworkConfiguration(
            mode = ConfigMode.STATIC,
            ipAddress = ipAddress,
            subnetMask = subnetMask,
            gateway = gateway,
            primaryDns = dnsServers.getOrElse(0) { "" },
            secondaryDns = dnsServers.getOrElse(1) { "" }
        )
    }

    /**
     * Get the ipAssignment field value from IpConfiguration.
     */
    private fun getIpAssignment(ipConfiguration: Any): String {
        return try {
            val field = ipConfiguration.javaClass.getField("ipAssignment")
            field.get(ipConfiguration)?.toString() ?: "DHCP"
        } catch (_: NoSuchFieldException) {
            try {
                val field = ipConfiguration.javaClass.getDeclaredField("ipAssignment")
                field.isAccessible = true
                field.get(ipConfiguration)?.toString() ?: "DHCP"
            } catch (_: Exception) {
                "DHCP"
            }
        } catch (_: Exception) {
            "DHCP"
        }
    }

    /**
     * Get the staticIpConfiguration field from IpConfiguration.
     */
    private fun getStaticIpConfiguration(ipConfiguration: Any): Any? {
        return try {
            val method = ipConfiguration.javaClass.getMethod("getStaticIpConfiguration")
            method.invoke(ipConfiguration)
        } catch (e: NoSuchMethodException) {
            try {
                val field = ipConfiguration.javaClass.getField("staticIpConfiguration")
                field.get(ipConfiguration)
            } catch (e2: Exception) {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Extract IP address string from StaticIpConfiguration.
     */
    private fun extractIpAddress(staticConfig: Any): String {
        return try {
            val ipAddressField = staticConfig.javaClass.getField("ipAddress")
            val linkAddress = ipAddressField.get(staticConfig) ?: return ""
            val getAddressMethod = linkAddress.javaClass.getMethod("getAddress")
            val inetAddress = getAddressMethod.invoke(linkAddress) as? InetAddress
            inetAddress?.hostAddress ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Extract prefix length from StaticIpConfiguration.
     */
    private fun extractPrefixLength(staticConfig: Any): Int {
        return try {
            val ipAddressField = staticConfig.javaClass.getField("ipAddress")
            val linkAddress = ipAddressField.get(staticConfig) ?: return 24
            val getPrefixLengthMethod = linkAddress.javaClass.getMethod("getPrefixLength")
            getPrefixLengthMethod.invoke(linkAddress) as? Int ?: 24
        } catch (e: Exception) {
            24
        }
    }

    /**
     * Extract gateway address from StaticIpConfiguration.
     */
    private fun extractGateway(staticConfig: Any): String {
        return try {
            val gatewayField = staticConfig.javaClass.getField("gateway")
            val inetAddress = gatewayField.get(staticConfig) as? InetAddress
            inetAddress?.hostAddress ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Extract DNS server list from StaticIpConfiguration.
     */
    @Suppress("UNCHECKED_CAST")
    private fun extractDnsServers(staticConfig: Any): List<String> {
        return try {
            val dnsServersField = staticConfig.javaClass.getField("dnsServers")
            val dnsList = dnsServersField.get(staticConfig) as? List<InetAddress>
                ?: return emptyList()
            dnsList.mapNotNull { it.hostAddress }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Construct IpConfiguration object for static IP mode.
     * Android 13+: Use official Builder API
     * Android 12-: Use reflection
     */
    private fun buildStaticIpConfiguration(config: NetworkConfiguration): Any {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            return buildStaticIpConfigurationWithBuilder(config)
        }
        return buildStaticIpConfigurationWithReflection(config)
    }

    /** Android 13+ uses official Builder API to construct IpConfiguration */
    private fun buildStaticIpConfigurationWithBuilder(config: NetworkConfiguration): Any {
        val prefixLength = subnetMaskToPrefixLength(config.subnetMask)
        val ipAddress = parseIpv4Address(config.ipAddress)

        // StaticIpConfiguration.Builder
        val staticBuilderClass = Class.forName("android.net.StaticIpConfiguration\$Builder")
        val staticBuilder = staticBuilderClass.getDeclaredConstructor().newInstance()

        // setIpAddress(LinkAddress)
        val linkAddressClass = Class.forName("android.net.LinkAddress")
        val linkAddress = linkAddressClass
            .getConstructor(InetAddress::class.java, Int::class.javaPrimitiveType)
            .newInstance(ipAddress, prefixLength)
        staticBuilderClass.getMethod("setIpAddress", linkAddressClass)
            .invoke(staticBuilder, linkAddress)

        // setGateway(InetAddress)
        if (config.gateway.isNotEmpty()) {
            staticBuilderClass.getMethod("setGateway", InetAddress::class.java)
                .invoke(staticBuilder, parseIpv4Address(config.gateway))
        }

        // setDnsServers(List<InetAddress>)
        val dnsList = mutableListOf<InetAddress>()
        if (config.primaryDns.isNotEmpty()) dnsList.add(parseIpv4Address(config.primaryDns))
        if (config.secondaryDns.isNotEmpty()) dnsList.add(parseIpv4Address(config.secondaryDns))
        
        // Reflectively invoke setDnsServers, trying Iterable and List
        try {
            staticBuilderClass.getMethod("setDnsServers", Iterable::class.java).invoke(staticBuilder, dnsList)
        } catch (e: NoSuchMethodException) {
            staticBuilderClass.getMethod("setDnsServers", List::class.java).invoke(staticBuilder, dnsList)
        }

        val staticIpConfig = staticBuilderClass.getMethod("build").invoke(staticBuilder)

        // IpConfiguration.Builder
        val ipConfigBuilderClass = Class.forName("android.net.IpConfiguration\$Builder")
        val ipConfigBuilder = ipConfigBuilderClass.getDeclaredConstructor().newInstance()

        val staticIpConfigClass = Class.forName("android.net.StaticIpConfiguration")
        ipConfigBuilderClass.getMethod("setStaticIpConfiguration", staticIpConfigClass)
            .invoke(ipConfigBuilder, staticIpConfig)

        return ipConfigBuilderClass.getMethod("build").invoke(ipConfigBuilder)!!
    }

    /** Android 12- uses reflection to construct IpConfiguration */
    private fun buildStaticIpConfigurationWithReflection(config: NetworkConfiguration): Any {
        // Create StaticIpConfiguration instance
        val staticIpConfigClass = Class.forName("android.net.StaticIpConfiguration")
        val staticIpConfig = staticIpConfigClass.getDeclaredConstructor().newInstance()

        // Set IP address and prefix length (via LinkAddress)
        val prefixLength = subnetMaskToPrefixLength(config.subnetMask)
        val ipAddress = parseIpv4Address(config.ipAddress)
        val linkAddressClass = Class.forName("android.net.LinkAddress")
        val linkAddress = linkAddressClass
            .getConstructor(InetAddress::class.java, Int::class.javaPrimitiveType)
            .newInstance(ipAddress, prefixLength)
        staticIpConfigClass.getField("ipAddress").set(staticIpConfig, linkAddress)

        // Set gateway
        if (config.gateway.isNotEmpty()) {
            val gateway = parseIpv4Address(config.gateway)
            staticIpConfigClass.getField("gateway").set(staticIpConfig, gateway)
        }

        // Set DNS servers
        @Suppress("UNCHECKED_CAST")
        val dnsServers = staticIpConfigClass.getField("dnsServers")
            .get(staticIpConfig) as ArrayList<InetAddress>
        if (config.primaryDns.isNotEmpty()) {
            dnsServers.add(parseIpv4Address(config.primaryDns))
        }
        if (config.secondaryDns.isNotEmpty()) {
            dnsServers.add(parseIpv4Address(config.secondaryDns))
        }

        // Create IpConfiguration and set to STATIC mode
        val ipConfigClass = Class.forName("android.net.IpConfiguration")
        val ipConfig = createIpConfiguration(ipConfigClass, "STATIC", staticIpConfig)

        return ipConfig
    }

    /**
     * Construct IpConfiguration object for DHCP mode.
     */
    private fun buildDhcpIpConfiguration(): Any {
        // Android 13+: Use IpConfiguration.Builder (defaulting to DHCP if staticIpConfiguration is not set)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            try {
                val ipConfigBuilderClass = Class.forName("android.net.IpConfiguration\$Builder")
                val builder = ipConfigBuilderClass.getDeclaredConstructor().newInstance()
                return ipConfigBuilderClass.getMethod("build").invoke(builder)!!
            } catch (e: Exception) {
                Log.d(TAG, "IpConfiguration.Builder for DHCP failed: ${e.message}")
            }
        }

        // Fallback: reflection
        val ipConfigClass = Class.forName("android.net.IpConfiguration")
        return createIpConfiguration(ipConfigClass, "DHCP", null)
    }

    /**
     * Create IpConfiguration instance.
     * Prioritize using the 4-argument constructor (most reliable across versions), fallback to no-arg constructor + setter/field.
     */
    private fun createIpConfiguration(
        ipConfigClass: Class<*>,
        assignmentName: String,
        staticIpConfig: Any?
    ): Any {
        val enumMap = getIpConfigurationEnumMap(ipConfigClass)
        val ipAssignmentValue = enumMap["IpAssignment.$assignmentName"]
            ?: throw IllegalStateException("Cannot find IpAssignment.$assignmentName")
        val proxyNoneValue = enumMap["ProxySettings.NONE"]
            ?: enumMap["ProxySettings.UNASSIGNED"]

        // Method 1: 4-argument constructor IpConfiguration(IpAssignment, ProxySettings, StaticIpConfiguration, ProxyInfo)
        try {
            val staticIpConfigClass = Class.forName("android.net.StaticIpConfiguration")
            val proxyInfoClass = Class.forName("android.net.ProxyInfo")

            if (proxyNoneValue != null) {
                val constructor = ipConfigClass.getConstructor(
                    ipAssignmentValue.javaClass, proxyNoneValue.javaClass,
                    staticIpConfigClass, proxyInfoClass
                )
                return constructor.newInstance(ipAssignmentValue, proxyNoneValue, staticIpConfig, null)
            }
        } catch (e: Exception) {
            Log.d(TAG, "4-arg constructor failed: ${e.message}, trying setter approach")
        }

        // Method 2: No-arg constructor + setter/field
        val ipConfig = ipConfigClass.getDeclaredConstructor().newInstance()
        setIpAssignment(ipConfig, ipConfigClass, assignmentName)
        if (staticIpConfig != null) {
            setStaticIpConfig(ipConfig, ipConfigClass,
                Class.forName("android.net.StaticIpConfiguration"), staticIpConfig)
        }
        return ipConfig
    }

    /**
     * Set the ipAssignment field of IpConfiguration.
     * Obtain enum values by traversing IpConfiguration internal enum classes, compatible with all Android versions.
     * Reference: https://juejin.cn/post/7122626970596638734
     */
    private fun setIpAssignment(ipConfig: Any, ipConfigClass: Class<*>, assignmentName: String) {
        // Traverse all internal classes of IpConfiguration to find enum values
        val enumMap = getIpConfigurationEnumMap(ipConfigClass)

        // Set ipAssignment
        val ipAssignmentValue = enumMap["IpAssignment.$assignmentName"]
            ?: throw IllegalStateException("Cannot find IpAssignment.$assignmentName")

        try {
            val field = ipConfigClass.getField("ipAssignment")
            field.set(ipConfig, ipAssignmentValue)
        } catch (_: NoSuchFieldException) {
            // Try private field
            val field = ipConfigClass.getDeclaredField("ipAssignment")
            field.isAccessible = true
            field.set(ipConfig, ipAssignmentValue)
        }

        // Also set proxySettings to NONE (required by some ROMs)
        val proxyNone = enumMap["ProxySettings.NONE"]
        if (proxyNone != null) {
            try {
                val proxyField = ipConfigClass.getField("proxySettings")
                proxyField.set(ipConfig, proxyNone)
            } catch (_: Exception) {
                try {
                    val proxyField = ipConfigClass.getDeclaredField("proxySettings")
                    proxyField.isAccessible = true
                    proxyField.set(ipConfig, proxyNone)
                } catch (_: Exception) { /* Ignore, not available in all versions */ }
            }
        }
    }

    /**
     * Traverse all internal enum classes of IpConfiguration to build a "ClassName.EnumValue" -> EnumObject mapping.
     * Example: {"IpAssignment.DHCP" -> DHCP, "IpAssignment.STATIC" -> STATIC, "ProxySettings.NONE" -> NONE, ...}
     */
    private fun getIpConfigurationEnumMap(ipConfigClass: Class<*>): Map<String, Any> {
        val enumMap = mutableMapOf<String, Any>()
        for (innerClass in ipConfigClass.declaredClasses) {
            val enumConstants = innerClass.enumConstants ?: continue
            for (enumValue in enumConstants) {
                enumMap["${innerClass.simpleName}.$enumValue"] = enumValue
            }
        }
        return enumMap
    }

    /**
     * Set the staticIpConfiguration of IpConfiguration.
     * Compatible with different Android versions.
     */
    private fun setStaticIpConfig(
        ipConfig: Any,
        ipConfigClass: Class<*>,
        @Suppress("UNUSED_PARAMETER") staticIpConfigClass: Class<*>,
        staticIpConfig: Any
    ) {
        // Method 1: Public field
        try {
            val field = ipConfigClass.getField("staticIpConfiguration")
            field.set(ipConfig, staticIpConfig)
            return
        } catch (_: Exception) { }

        // Method 2: setter method
        try {
            val setter = ipConfigClass.getDeclaredMethod("setStaticIpConfiguration",
                Class.forName("android.net.StaticIpConfiguration"))
            setter.invoke(ipConfig, staticIpConfig)
            return
        } catch (_: Exception) { }

        // Method 3: Private field mStaticIpConfiguration
        try {
            val field = ipConfigClass.getDeclaredField("mStaticIpConfiguration")
            field.isAccessible = true
            field.set(ipConfig, staticIpConfig)
            return
        } catch (_: Exception) { }

        Log.w(TAG, "Cannot set staticIpConfiguration, config may not work correctly")
    }

    /**
     * Convert subnet mask string to prefix length.
     * Example: "255.255.255.0" -> 24
     */
    internal fun subnetMaskToPrefixLength(mask: String): Int {
        if (mask.isEmpty()) return 24
        return try {
            val parts = mask.split(".")
            if (parts.size != 4) return 24
            parts.sumOf { Integer.bitCount(it.toInt()) }
        } catch (e: Exception) {
            24
        }
    }

    /**
     * Convert prefix length to subnet mask string.
     * Example: 24 -> "255.255.255.0"
     */
    internal fun prefixLengthToSubnetMask(prefixLength: Int): String {
        val mask = if (prefixLength == 0) {
            0
        } else {
            -1 shl (32 - prefixLength)
        }
        return "${(mask shr 24) and 0xFF}.${(mask shr 16) and 0xFF}" +
            ".${(mask shr 8) and 0xFF}.${mask and 0xFF}"
    }

    /**
     * Parse IPv4 address string to InetAddress without DNS resolution.
     * Use InetAddress.getByAddress() to construct directly from byte array,
     * avoiding DNS lookup failure triggered by InetAddress.getByName() in non-network environments.
     *
     * @param ip IPv4 address string (e.g., "192.168.1.100")
     * @return InetAddress instance
     * @throws IllegalArgumentException if IP format is invalid
     */
    private fun parseIpv4Address(ip: String): InetAddress {
        val parts = ip.split(".")
        if (parts.size != 4) {
            throw IllegalArgumentException("Invalid IPv4 address: $ip")
        }
        val bytes = ByteArray(4) { i ->
            val value = parts[i].toIntOrNull()
                ?: throw IllegalArgumentException("Invalid IPv4 address: $ip")
            if (value < 0 || value > 255) {
                throw IllegalArgumentException("Invalid IPv4 address: $ip")
            }
            value.toByte()
        }
        return InetAddress.getByAddress(bytes)
    }

    // ---- Root-based configuration (most reliable, does not depend on EthernetManager) ----

    /**
     * Configure static IP using ip command via root privileges.
     * Also write configuration via settings so that the system EthernetService knows it's in static mode.
     */
    private fun setConfigurationViaRoot(config: NetworkConfiguration, interfaceName: String): OperationOutcome {
        val prefixLength = subnetMaskToPrefixLength(config.subnetMask)
        return RootEthernetHelper.setStaticIp(
            context = context,
            interfaceName = interfaceName,
            ip = config.ipAddress,
            prefixLength = prefixLength,
            gateway = config.gateway,
            dns1 = config.primaryDns,
            dns2 = config.secondaryDns
        )
    }

    private fun setDhcpViaRoot(interfaceName: String): OperationOutcome {
        return RootEthernetHelper.setDhcp(context, interfaceName)
    }

    /**
     * Execute shell command with root privileges.
     */
    private fun execRoot(command: String): String {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
        val output = process.inputStream.bufferedReader().readText()
        val error = process.errorStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        if (exitCode != 0 && error.isNotEmpty()) {
            throw RuntimeException("Command failed ($exitCode): $command\n$error")
        }
        return output.trim()
    }

    companion object {
        private const val TAG = "EthernetManagerWrapper"
    }
}
