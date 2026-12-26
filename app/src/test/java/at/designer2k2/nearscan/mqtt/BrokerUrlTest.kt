package at.designer2k2.nearscan.mqtt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrokerUrlTest {
    @Test
    fun `supported schemes pass through unchanged`() {
        listOf("tcp://192.168.0.5:1883", "ssl://broker.example.com:8883", "ws://h:80", "wss://h:443")
            .forEach { assertEquals(it, MqttClient.normalizeBrokerUrl(it)) }
    }

    @Test
    fun `a bare host or host-port gets tcp and is trimmed`() {
        assertEquals("tcp://homeassistant.local:1883", MqttClient.normalizeBrokerUrl(" homeassistant.local:1883 "))
        assertEquals("tcp://10.0.0.2", MqttClient.normalizeBrokerUrl("10.0.0.2"))
    }

    @Test
    fun `blank, empty host or unsupported scheme is rejected`() {
        assertNull(MqttClient.normalizeBrokerUrl(""))
        assertNull(MqttClient.normalizeBrokerUrl("   "))
        assertNull(MqttClient.normalizeBrokerUrl("tcp://"))
        assertNull(MqttClient.normalizeBrokerUrl("http://host:80"))
    }
}
