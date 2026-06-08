package com.example.ethernetconfig.aidl

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log

/**
 * Hosts the Bliss-compatible [org.blissos.ethernet.IBlissEthernet] binder and registers it
 * as `blissethernet` for `adb shell service call blissethernet` compatibility.
 */
class BlissEthernetService : Service() {

    private lateinit var binder: BlissEthernetBinder

    override fun onBind(intent: Intent?): IBinder {
        if (!::binder.isInitialized) {
            binder = BlissEthernetBinder(this)
        }
        return binder
    }

    override fun onCreate() {
        super.onCreate()
        binder = BlissEthernetBinder(this)
        binder.startAvailabilityMonitoring()
        BlissEthernetServiceRegistrar.register(SERVICE_NAME, binder)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (::binder.isInitialized) {
            binder.startAvailabilityMonitoring()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (::binder.isInitialized) {
            binder.stopAvailabilityMonitoring()
        }
        BlissEthernetServiceRegistrar.unregister(SERVICE_NAME)
        super.onDestroy()
    }

    companion object {
        const val SERVICE_NAME = "blissethernet"
    }
}

object BlissEthernetServiceRegistrar {

    private const val TAG = "BlissEthernetRegistrar"

    fun register(name: String, binder: IBinder) {
        try {
            val smClass = Class.forName("android.os.ServiceManager")
            smClass.getMethod("addService", String::class.java, IBinder::class.java)
                .invoke(null, name, binder)
            Log.i(TAG, "Registered $name with ServiceManager")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register $name with ServiceManager", e)
        }
    }

    fun unregister(name: String) {
        try {
            val smClass = Class.forName("android.os.ServiceManager")
            smClass.getMethod("removeService", String::class.java)
                .invoke(null, name)
            Log.i(TAG, "Removed $name from ServiceManager")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to remove $name from ServiceManager", e)
        }
    }
}
