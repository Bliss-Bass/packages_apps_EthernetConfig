package org.blissos.ethernet

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class BlissEthernetAssignmentTest {

    @Test
    fun `normalize accepts canonical 0 1 2`() {
        assertEquals(BlissEthernetAssignment.UNASSIGNED, BlissEthernetAssignment.normalize(0))
        assertEquals(BlissEthernetAssignment.DHCP, BlissEthernetAssignment.normalize(1))
        assertEquals(BlissEthernetAssignment.STATIC, BlissEthernetAssignment.normalize(2))
    }

    @Test
    fun `normalize maps exclusive legacy -1 to UNASSIGNED`() {
        assertEquals(
            BlissEthernetAssignment.UNASSIGNED,
            BlissEthernetAssignment.normalize(BlissEthernetAssignment.LEGACY_UNASSIGNED)
        )
    }

    @Test
    fun `normalize rejects unknown values`() {
        assertThrows(IllegalArgumentException::class.java) {
            BlissEthernetAssignment.normalize(3)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BlissEthernetAssignment.normalize(-2)
        }
    }

    @Test
    fun `fromLegacy maps -1 0 1 to 0 1 2`() {
        assertEquals(0, BlissEthernetAssignment.fromLegacy(-1))
        assertEquals(1, BlissEthernetAssignment.fromLegacy(0))
        assertEquals(2, BlissEthernetAssignment.fromLegacy(1))
    }

    @Test
    fun `fromLegacy rejects unknown values`() {
        assertThrows(IllegalArgumentException::class.java) {
            BlissEthernetAssignment.fromLegacy(2)
        }
    }
}
