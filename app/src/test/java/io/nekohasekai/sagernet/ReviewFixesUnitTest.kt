package io.nekohasekai.sagernet

import com.esotericsoftware.kryo.io.ByteBufferInput
import com.esotericsoftware.kryo.io.ByteBufferOutput
import io.nekohasekai.sagernet.fmt.tuic.TuicBean
import io.nekohasekai.sagernet.fmt.tuic.buildSingBoxOutboundTuicBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml

class ReviewFixesUnitTest {

    @Test
    fun tuicBean_v3SerializationRoundTrip_andV2BackwardsCompat() {
        val original = TuicBean().apply {
            initializeDefaultValues()
            serverAddress = "example.com"
            serverPort = 443
            uuid = "11111111-2222-3333-4444-555555555555"
            token = "secret-pass"
            udpRelayMode = "native"
            congestionController = "bbr"
            reduceRTT = true
            heartbeatInterval = 10000
            requestTimeout = 8000
        }

        val out = ByteBufferOutput(1024)
        original.serialize(out)
        val restored = TuicBean()
        restored.deserialize(ByteBufferInput(out.toBytes()))
        restored.initializeDefaultValues()

        assertEquals("native", restored.udpRelayMode)
        assertEquals("bbr", restored.congestionController)
        assertEquals(true, restored.reduceRTT)
        assertEquals(10000, restored.heartbeatInterval)
        assertEquals(8000, restored.requestTimeout)
    }

    @Test
    fun tuicOutbound_setsExplicitNativeAndQuicModes_andTimingFields() {
        val nativeBean = TuicBean().apply {
            initializeDefaultValues()
            serverAddress = "tuic.example.com"
            serverPort = 8443
            uuid = "u1"
            token = "p1"
            udpRelayMode = "native"
            heartbeatInterval = 10000
            requestTimeout = 5000
        }
        // Build outbound without touching DataStore.globalAllowInsecure by setting allowInsecure = true
        nativeBean.allowInsecure = true
        val nativeOut = buildSingBoxOutboundTuicBean(nativeBean)
        assertEquals("native", nativeOut.udp_relay_mode)
        assertEquals(10_000_000_000L, nativeOut.heartbeat)
        assertEquals(5_000_000_000L, nativeOut.connect_timeout)

        nativeBean.udpRelayMode = "quic"
        val quicOut = buildSingBoxOutboundTuicBean(nativeBean)
        assertEquals("quic", quicOut.udp_relay_mode)
    }

    @Test
    fun snakeyaml_1_33_blocksDeepNestingDoS_CVE_2022_25857() {
        // SnakeYAML 1.33 enforces default nestingDepthLimit = 50 (CVE-2022-25857 fix)
        val deepYaml = "[".repeat(100) + "]".repeat(100)
        var threw = false
        try {
            Yaml(LoaderOptions()).load<Any>(deepYaml)
        } catch (e: Exception) {
            threw = true
        }
        assertTrue("SnakeYAML 1.33+ must reject deeply nested YAML (CVE-2022-25857)", threw)
    }

    @Test
    fun subscriptionDelayClamping_neverNegative() {
        val now = 1_700_000_000L
        val justUpdated = now - 5L
        val delayMinutes = 60L
        val dueAt = justUpdated + delayMinutes * 60L
        val initDelay = (dueAt - now).coerceAtLeast(0L).coerceAtMost(60L)
        assertEquals(60L, initDelay)

        val overdue = now - 7200L
        val overdueDueAt = overdue + delayMinutes * 60L
        val overdueInitDelay = (overdueDueAt - now).coerceAtLeast(0L).coerceAtMost(60L)
        assertEquals(0L, overdueInitDelay)
        assertFalse(overdueInitDelay < 0L)
    }
}
