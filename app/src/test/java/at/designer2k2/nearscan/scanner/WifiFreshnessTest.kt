package at.designer2k2.nearscan.scanner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiFreshnessTest {
    @Test
    fun `everything counts after a real scan`() {
        assertTrue(WifiScanner.isNewScanResult(100, onlyNewerThanUs = null))
    }

    @Test
    fun `cached results from a throttled request are dropped`() {
        assertFalse(WifiScanner.isNewScanResult(100, onlyNewerThanUs = 100))
        assertFalse(WifiScanner.isNewScanResult(90, onlyNewerThanUs = 100))
        assertTrue(WifiScanner.isNewScanResult(101, onlyNewerThanUs = 100))
    }
}
