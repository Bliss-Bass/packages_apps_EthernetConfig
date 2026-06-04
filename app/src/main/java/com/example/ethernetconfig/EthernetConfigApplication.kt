package com.example.ethernetconfig

import android.app.Application
import android.content.Intent
import com.example.ethernetconfig.aidl.BlissEthernetService

class EthernetConfigApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        startBlissEthernetService()
    }

    private fun startBlissEthernetService() {
        val intent = Intent(this, BlissEthernetService::class.java)
        startService(intent)
    }
}
