package org.blissos.ethernet

import android.content.Context
import android.os.IBinder
import android.util.Log

/**
 * Client API for the Bliss-compatible Ethernet configuration service.
 *
 * Connects to the system-registered binder `blissethernet`, matching the legacy
 * [Bliss Ethernet Manager](https://docs.blisscolabs.dev/applications/blissethernetmanager/#bliss-ethernet-manager-aidl-interface)
 * integration pattern (`BlissEthernetManager.getInstance(context)`).
 */
class BlissEthernetManager private constructor(
    private val service: IBlissEthernet
) {
    fun getAvailableInterfaces(): Array<String> = service.getAvailableInterfaces()

    fun isAvailable(iface: String): Boolean = service.isAvailable(iface)

    fun setListener(listener: IBlissEthernetServiceListener?) {
        service.setListener(listener)
    }

    fun setInterfaceUp(iface: String) = service.setInterfaceUp(iface)

    fun setInterfaceDown(iface: String) = service.setInterfaceDown(iface)

    fun getEthernetMacAddress(ifname: String): String = service.getEthernetMacAddress(ifname)

    fun getIpAssignment(iface: String): Int = service.getIpAssignment(iface)

    fun setIpAssignment(iface: String, assignment: Int) = service.setIpAssignment(iface, assignment)

    fun getIpAddress(iface: String): String = service.getIpAddress(iface)

    fun setIpAddress(iface: String, ipAddress: String) = service.setIpAddress(iface, ipAddress)

    fun getGateway(iface: String): String = service.getGateway(iface)

    fun setGateway(iface: String, gateway: String) = service.setGateway(iface, gateway)

    fun getDnses(iface: String): Array<String> = service.getDnses(iface)

    fun setDnses(iface: String, dnses: Array<String>) = service.setDnses(iface, dnses)

    companion object {
        private const val TAG = "BlissEthernetManager"
        private const val SERVICE_NAME = "blissethernet"

        @Volatile
        private var instance: BlissEthernetManager? = null

        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun getInstance(context: Context): BlissEthernetManager {
            return instance ?: synchronized(this) {
                instance ?: BlissEthernetManager(bindService()).also { instance = it }
            }
        }

        private fun bindService(): IBlissEthernet {
            val binder = getServiceBinder()
                ?: throw IllegalStateException("$SERVICE_NAME service is not registered")
            return IBlissEthernet.Stub.asInterface(binder)
        }

        private fun getServiceBinder(): IBinder? {
            return try {
                val smClass = Class.forName("android.os.ServiceManager")
                smClass.getMethod("getService", String::class.java)
                    .invoke(null, SERVICE_NAME) as? IBinder
            } catch (e: Exception) {
                Log.e(TAG, "Failed to get $SERVICE_NAME binder", e)
                null
            }
        }
    }
}
