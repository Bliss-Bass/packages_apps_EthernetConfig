package com.example.ethernetconfig.aidl

import android.content.Context
import android.content.Intent

object BlissEthernetServiceStarter {

    fun start(context: Context) {
        val appContext = context.applicationContext
        val intent = Intent(appContext, BlissEthernetService::class.java)
        appContext.startService(intent)
    }
}
