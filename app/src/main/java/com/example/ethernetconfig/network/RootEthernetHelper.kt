package com.example.ethernetconfig.network

import android.content.Context
import android.util.Log
import com.example.ethernetconfig.util.OperationOutcome

/**
 * Calls EthernetManager Java API with system identity via root privileges.
 *
 * Principle: Passes configuration parameters to a shell script, which uses app_process
 * to run our app's dex code with root identity, thereby obtaining the permission to call EthernetManager.
 */
object RootEthernetHelper {

    private const val TAG = "RootEthernetHelper"

    /**
     * Calls EthernetManager to set a static IP with system identity via root.
     */
    fun setStaticIp(
        context: Context,
        interfaceName: String,
        ip: String,
        prefixLength: Int,
        gateway: String,
        dns1: String,
        dns2: String
    ): OperationOutcome {
        return try {
            // Get our app's APK path as the classpath
            val apkPath = context.packageCodePath

            // Construct the app_process command to run EthernetConfigurator as root
            val args = listOf(
                "STATIC", interfaceName, ip, prefixLength.toString(),
                gateway.ifEmpty { "none" },
                dns1.ifEmpty { "none" },
                dns2.ifEmpty { "none" }
            ).joinToString(" ")

            val cmd = "CLASSPATH=$apkPath app_process / com.example.ethernetconfig.network.EthernetConfigurator $args"
            Log.d(TAG, "Executing: su -c '$cmd'")

            val output = execRoot(cmd)
            Log.i(TAG, "EthernetConfigurator output: $output")

            if (output.contains("SUCCESS")) {
                OperationOutcome.Success
            } else {
                OperationOutcome.Failure(RuntimeException(output.ifEmpty { "Unknown error from EthernetConfigurator" }))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set static IP via app_process", e)
            OperationOutcome.Failure(e)
        }
    }

    /**
     * Calls EthernetManager to set DHCP with system identity via root.
     */
    fun setDhcp(
        context: Context,
        interfaceName: String
    ): OperationOutcome {
        return try {
            val apkPath = context.packageCodePath
            val cmd = "CLASSPATH=$apkPath app_process / com.example.ethernetconfig.network.EthernetConfigurator DHCP $interfaceName"
            Log.d(TAG, "Executing: su -c '$cmd'")

            val output = execRoot(cmd)
            Log.i(TAG, "EthernetConfigurator output: $output")

            if (output.contains("SUCCESS")) {
                OperationOutcome.Success
            } else {
                OperationOutcome.Failure(RuntimeException(output.ifEmpty { "Unknown error from EthernetConfigurator" }))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set DHCP via app_process", e)
            OperationOutcome.Failure(e)
        }
    }

    private fun execRoot(command: String): String {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
        val output = process.inputStream.bufferedReader().readText()
        val error = process.errorStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        val combined = (output + "\n" + error).trim()
        if (exitCode != 0 && combined.isNotEmpty()) {
            throw RuntimeException("Exit $exitCode: $combined")
        }
        return combined
    }
}
