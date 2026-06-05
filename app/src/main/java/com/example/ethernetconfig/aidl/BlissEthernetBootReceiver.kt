package com.example.ethernetconfig.aidl

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Starts [BlissEthernetService] at boot so `blissethernet` is registered in
 * [android.os.ServiceManager] before any client app or UI is opened.
 */
class BlissEthernetBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }

        Log.i(TAG, "Starting BlissEthernetService after $action")
        BlissEthernetServiceStarter.start(context)
    }

    companion object {
        private const val TAG = "BlissEthernetBootReceiver"
    }
}
