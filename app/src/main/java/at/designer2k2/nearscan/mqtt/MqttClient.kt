package at.designer2k2.nearscan.mqtt

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence

/**
 * Thin wrapper around the Eclipse Paho v3 [org.eclipse.paho.client.mqttv3.MqttClient] managing a
 * single persistent connection. All operations are exception-safe and logged.
 */
@Singleton
class MqttClient @Inject constructor() {
    private var client: org.eclipse.paho.client.mqttv3.MqttClient? = null
    private var currentBroker: String = ""
    private var currentCredentials: Pair<String, String> = "" to ""

    /**
     * Connects to [brokerUrl] (`tcp://host:1883`, or `ssl://host:8883` for TLS). Credentials are
     * optional; blank means anonymous. No-op if already connected with the same settings.
     */
    fun connect(rawBrokerUrl: String, username: String = "", password: String = "") {
        val brokerUrl = normalizeBrokerUrl(rawBrokerUrl)
        if (brokerUrl == null) {
            Log.e(TAG, "Unsupported or empty broker URL: $rawBrokerUrl (use tcp://host:1883 or ssl://host:8883)")
            return
        }
        if (isConnected() && currentBroker == brokerUrl && currentCredentials == (username to password)) return

        // Tear down any existing connection before opening a new one.
        disconnect()

        try {
            val clientId = "nearscan-${System.currentTimeMillis()}"
            val c = org.eclipse.paho.client.mqttv3.MqttClient(
                brokerUrl,
                clientId,
                MemoryPersistence(),
            )
            val options = MqttConnectOptions().apply {
                isCleanSession = true
                connectionTimeout = 10
                keepAliveInterval = 30
                // A session can run for hours/days; without this, the very first network blip
                // (Doze maintenance window, WiFi roam, broker restart) permanently kills
                // publishing until the user manually toggles MQTT off and on again.
                isAutomaticReconnect = true
                if (username.isNotBlank()) {
                    userName = username
                    this.password = password.toCharArray()
                }
            }
            try {
                c.connect(options)
            } catch (e: MqttException) {
                runCatching { c.close() }
                throw e
            }
            client = c
            currentBroker = brokerUrl
            currentCredentials = username to password
        } catch (e: MqttException) {
            Log.e(TAG, "Failed to connect to broker $brokerUrl", e)
            client = null
            currentBroker = ""
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Invalid broker URL $brokerUrl", e)
            client = null
            currentBroker = ""
        }
    }

    /**
     * Disconnects and releases the current client, if any. With automatic reconnect on, a client
     * that lost its connection keeps retrying in the background, and `disconnect()` throws when
     * it isn't connected — so a plain try/catch that just dropped the reference left that retry
     * running, and the app reconnected on its own once the broker came back even after MQTT had
     * been switched off. Force it down and close it so the reconnect thread really stops.
     */
    fun disconnect() {
        val c = client
        client = null
        currentBroker = ""
        currentCredentials = "" to ""
        if (c == null) return
        try {
            c.disconnect(DISCONNECT_QUIESCE_MS)
        } catch (e: MqttException) {
            Log.w(TAG, "Clean disconnect failed, forcing", e)
            runCatching { c.disconnectForcibly(DISCONNECT_QUIESCE_MS, DISCONNECT_QUIESCE_MS) }
        }
        runCatching { c.close() }
    }

    /** Publishes [payload] to [topic] at QoS 0, non-retained. No-op when not connected. */
    fun publish(topic: String, payload: String) {
        val c = client ?: return
        if (!c.isConnected) return
        try {
            val message = MqttMessage(payload.toByteArray()).apply {
                qos = 0
                isRetained = false
            }
            c.publish(topic, message)
        } catch (e: MqttException) {
            Log.e(TAG, "Failed to publish to $topic", e)
        }
    }

    fun isConnected(): Boolean = client?.isConnected == true

    companion object {
        private const val TAG = "MqttClient"
        private const val DISCONNECT_QUIESCE_MS = 1_000L
        private val SCHEMES = setOf("tcp", "ssl", "ws", "wss")

        /**
         * Paho needs a scheme and fails with an opaque error without one, which looked like
         * "nothing happens" to the user. A bare `host[:port]` is taken as `tcp://`. Returns null for
         * blank input or a scheme Paho doesn't support.
         */
        fun normalizeBrokerUrl(raw: String): String? {
            val url = raw.trim()
            if (url.isEmpty()) return null
            val scheme = url.substringBefore("://", missingDelimiterValue = "").lowercase()
            if (!url.contains("://")) return "tcp://$url"
            if (scheme !in SCHEMES) return null
            if (url.substringAfter("://").isBlank()) return null
            return url
        }
    }
}
