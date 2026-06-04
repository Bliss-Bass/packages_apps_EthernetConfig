package org.blissos.ethernet

/**
 * IP assignment values exposed through [org.blissos.ethernet.IBlissEthernet].
 *
 * Matches the Bliss Ethernet Manager UI order: Unassigned, DHCP, Static.
 * See [Bliss Ethernet Manager AIDL](https://docs.blisscolabs.dev/applications/blissethernetmanager/#bliss-ethernet-manager-aidl-interface).
 */
object BlissEthernetAssignment {
    const val UNASSIGNED = 0
    const val DHCP = 1
    const val STATIC = 2
}
