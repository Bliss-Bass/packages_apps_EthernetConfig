package org.blissos.ethernet

/**
 * IP assignment values for [IBlissEthernet].
 *
 * Canonical (Ethernet Config): [UNASSIGNED]=0, [DHCP]=1, [STATIC]=2.
 *
 * Legacy Bliss Ethernet Manager JAR used -1 / 0 / 1. [normalize] accepts the
 * exclusive legacy value `-1` plus canonical `0/1/2`. Use [fromLegacy] when
 * migrating old client constants (`0` DHCP → `1`, `1` STATIC → `2`).
 */
object BlissEthernetAssignment {
    const val UNASSIGNED = 0
    const val DHCP = 1
    const val STATIC = 2

    /** Legacy JAR: Unassigned. */
    const val LEGACY_UNASSIGNED = -1
    /** Legacy JAR: DHCP. */
    const val LEGACY_DHCP = 0
    /** Legacy JAR: Static. */
    const val LEGACY_STATIC = 1

    /**
     * Normalize a setIpAssignment argument to a canonical value.
     *
     * Accepts canonical `0/1/2` and exclusive legacy `-1` (→ UNASSIGNED).
     * Ambiguous legacy `0` (DHCP) and `1` (STATIC) collide with canonical
     * UNASSIGNED/DHCP — callers must migrate those via [fromLegacy].
     */
    @JvmStatic
    fun normalize(assignment: Int): Int {
        return when (assignment) {
            LEGACY_UNASSIGNED -> UNASSIGNED
            UNASSIGNED, DHCP, STATIC -> assignment
            else -> throw IllegalArgumentException("Unknown IP assignment: $assignment")
        }
    }

    /** Map legacy JAR values (-1/0/1) to canonical (0/1/2). */
    @JvmStatic
    fun fromLegacy(legacyAssignment: Int): Int {
        return when (legacyAssignment) {
            LEGACY_UNASSIGNED -> UNASSIGNED
            LEGACY_DHCP -> DHCP
            LEGACY_STATIC -> STATIC
            else -> throw IllegalArgumentException("Unknown legacy IP assignment: $legacyAssignment")
        }
    }
}
