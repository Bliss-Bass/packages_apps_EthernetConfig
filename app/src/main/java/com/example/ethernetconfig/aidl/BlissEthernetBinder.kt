package com.example.ethernetconfig.aidl

import android.content.Context
import org.blissos.ethernet.IBlissEthernet
import org.blissos.ethernet.IBlissEthernetServiceListener

class BlissEthernetBinder(
    context: Context
) : IBlissEthernet.Stub() {

    private val accessPolicy = BlissEthernetAccessPolicy(context.applicationContext)
    private val controller = BlissEthernetController(context.applicationContext)

    override fun getAvailableInterfaces(): Array<String> {
        accessPolicy.enforceCaller()
        return controller.getAvailableInterfaces()
    }

    override fun isAvailable(iface: String): Boolean {
        accessPolicy.enforceCaller()
        return controller.isAvailable(iface)
    }

    override fun setListener(listener: IBlissEthernetServiceListener?) {
        accessPolicy.enforceCaller()
        controller.setListener(listener)
    }

    fun startAvailabilityMonitoring() {
        controller.startAvailabilityMonitoring()
    }

    fun stopAvailabilityMonitoring() {
        controller.stopAvailabilityMonitoring()
    }

    override fun setInterfaceUp(iface: String) {
        accessPolicy.enforceCaller()
        controller.setInterfaceUp(iface)
    }

    override fun setInterfaceDown(iface: String) {
        accessPolicy.enforceCaller()
        controller.setInterfaceDown(iface)
    }

    override fun getEthernetMacAddress(ifname: String): String {
        accessPolicy.enforceCaller()
        return controller.getEthernetMacAddress(ifname)
    }

    override fun getIpAssignment(iface: String): Int {
        accessPolicy.enforceCaller()
        return controller.getIpAssignment(iface)
    }

    override fun setIpAssignment(iface: String, assignment: Int) {
        accessPolicy.enforceCaller()
        controller.setIpAssignment(iface, assignment)
    }

    override fun getIpAddress(iface: String): String {
        accessPolicy.enforceCaller()
        return controller.getIpAddress(iface)
    }

    override fun setIpAddress(iface: String, ipAddress: String) {
        accessPolicy.enforceCaller()
        controller.setIpAddress(iface, ipAddress)
    }

    override fun getGateway(iface: String): String {
        accessPolicy.enforceCaller()
        return controller.getGateway(iface)
    }

    override fun setGateway(iface: String, gateway: String) {
        accessPolicy.enforceCaller()
        controller.setGateway(iface, gateway)
    }

    override fun getDnses(iface: String): Array<String> {
        accessPolicy.enforceCaller()
        return controller.getDnses(iface)
    }

    override fun setDnses(iface: String, dnses: Array<String>) {
        accessPolicy.enforceCaller()
        controller.setDnses(iface, dnses)
    }

    override fun startEthernetTethering(localIpv4: String?, clientIpv4: String?) {
        accessPolicy.enforceCaller()
        controller.startEthernetTethering(localIpv4, clientIpv4)
    }

    override fun stopEthernetTethering() {
        accessPolicy.enforceCaller()
        controller.stopEthernetTethering()
    }

    override fun isEthernetTetheringActive(): Boolean {
        accessPolicy.enforceCaller()
        return controller.isEthernetTetheringActive()
    }

    override fun getEthernetTetherLocalIpv4(): String {
        accessPolicy.enforceCaller()
        return controller.getEthernetTetherLocalIpv4()
    }

    override fun getEthernetTetherClientIpv4(): String {
        accessPolicy.enforceCaller()
        return controller.getEthernetTetherClientIpv4()
    }
}
