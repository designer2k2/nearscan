package at.designer2k2.nearscan.service

import at.designer2k2.nearscan.db.CellScanEntity
import at.designer2k2.nearscan.db.cellIdentityKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UniqueCounterTest {

    @Test
    fun `repeat sightings do not grow the count`() {
        val c = UniqueCounter()
        assertEquals(2, c.addAll(listOf("a", "b")))
        assertEquals(2, c.addAll(listOf("a", "b", "a")))
        assertEquals(3, c.addAll(listOf("c")))
    }

    @Test
    fun `seed replaces previous contents and clear empties`() {
        val c = UniqueCounter()
        c.addAll(listOf("x", "y", "z"))
        assertEquals(1, c.seed(listOf("a", "a")))
        c.clear()
        assertEquals(0, c.size)
    }

    private fun cell(cid: Long?, tech: String? = "LTE", lac: Int? = 1) = CellScanEntity(
        timestamp = 0, latitude = null, longitude = null, altitude = null,
        mcc = 232, mnc = 1, lac = lac, cid = cid, rssi = -90, technology = tech,
    )

    @Test
    fun `cell identity distinguishes cid, area and technology`() {
        assertEquals(cell(5).cellIdentityKey(), cell(5).cellIdentityKey())
        assertNotEquals(cell(5).cellIdentityKey(), cell(6).cellIdentityKey())
        assertNotEquals(cell(5).cellIdentityKey(), cell(5, lac = 2).cellIdentityKey())
        assertNotEquals(cell(5).cellIdentityKey(), cell(5, tech = "NR").cellIdentityKey())
        assertEquals("232-1-1--LTE", cell(null).cellIdentityKey())
    }
}
