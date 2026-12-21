package at.designer2k2.nearscan.mqtt

import org.junit.Assert.assertEquals
import org.junit.Test

class JsonFiniteTest {
    @Test
    fun `finite numbers pass through`() {
        assertEquals("1.5", jsonFinite(1.5))
        assertEquals("42", jsonFinite(42))
        assertEquals("-3.25", jsonFinite(-3.25f))
    }

    @Test
    fun `null NaN and infinity become JSON null so payloads stay parseable`() {
        assertEquals("null", jsonFinite(null))
        assertEquals("null", jsonFinite(Double.NaN))
        assertEquals("null", jsonFinite(Float.NaN))
        assertEquals("null", jsonFinite(Double.POSITIVE_INFINITY))
        assertEquals("null", jsonFinite(Float.NEGATIVE_INFINITY))
    }
}
