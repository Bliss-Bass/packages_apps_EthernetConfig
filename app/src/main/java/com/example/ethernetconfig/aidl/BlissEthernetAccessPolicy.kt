package com.example.ethernetconfig.aidl

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Process
import com.example.ethernetconfig.R

/**
 * Restricts [org.blissos.ethernet.IBlissEthernet] access to authorized callers.
 */
class BlissEthernetAccessPolicy(private val context: Context) {

    fun enforceCaller() {
        val uid = Binder.getCallingUid()
        if (uid == Process.SYSTEM_UID || uid == Process.SHELL_UID) {
            return
        }

        if (Binder.getCallingPid() == Process.myPid()) {
            return
        }

        if (context.checkCallingOrSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            return
        }

        val packageName = callingPackageName(uid)
        if (packageName != null && isPackageAuthorized(packageName)) {
            return
        }

        throw SecurityException("Caller is not authorized to use Bliss Ethernet ($packageName)")
    }

    private fun callingPackageName(uid: Int): String? {
        val packages = context.packageManager.getPackagesForUid(uid) ?: return null
        return packages.firstOrNull()
    }

    private fun isPackageAuthorized(packageName: String): Boolean {
        if (packageName == context.packageName) {
            return true
        }
        if (allowsAllPackages()) {
            return true
        }
        val authorized = context.resources.getStringArray(R.array.bliss_ethernet_authorized_packages)
        return authorized.contains(packageName)
    }

    private fun allowsAllPackages(): Boolean {
        if (context.resources.getBoolean(R.bool.bliss_ethernet_allow_all_packages)) {
            return true
        }
        val authorized = context.resources.getStringArray(R.array.bliss_ethernet_authorized_packages)
        return authorized.any { it == ALLOW_ALL_PACKAGES_SENTINEL }
    }

    companion object {
        const val PERMISSION = "org.blissos.ethernet.permission.ACCESS_ETHERNET_MANAGER"

        /** Include alone in [R.array.bliss_ethernet_authorized_packages] to allow any caller package. */
        const val ALLOW_ALL_PACKAGES_SENTINEL = "*"
    }
}
