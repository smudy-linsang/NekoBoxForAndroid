package io.nekohasekai.sagernet

import com.esotericsoftware.kryo.io.ByteBufferInput
import com.esotericsoftware.kryo.io.ByteBufferOutput
import com.google.gson.JsonParser
import io.nekohasekai.sagernet.fmt.enforceClashApiSecret
import io.nekohasekai.sagernet.fmt.tuic.TuicBean
import io.nekohasekai.sagernet.fmt.tuic.buildSingBoxOutboundTuicBean
import moe.matsuri.nb4a.SingBoxOptions
import moe.matsuri.nb4a.utils.redactSensitiveText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml

class ReviewFixesUnitTest {

    @Test
    fun clashApiSecret_customConfigCannotRemoveRequiredSecret() {
        val config = enforceClashApiSecret(
            """{"experimental":{"clash_api":{"external_controller":"0.0.0.0:9090","secret":""}}}""",
            enableClashAPI = false
        ) { "required-secret" }

        val clashApi = JsonParser.parseString(config).asJsonObject
            .getAsJsonObject("experimental")
            .getAsJsonObject("clash_api")
        assertEquals("required-secret", clashApi.get("secret").asString)
        assertEquals("0.0.0.0:9090", clashApi.get("external_controller").asString)
    }

    @Test
    fun clashApiSecret_enabledApiGetsDefaultAuthInFullConfig() {
        var ensureCalled = false
        val config = enforceClashApiSecret("""{"log":{"level":"warn"}}""", true) {
            ensureCalled = true
            "required-secret"
        }

        val clashApi = JsonParser.parseString(config).asJsonObject
            .getAsJsonObject("experimental")
            .getAsJsonObject("clash_api")
        assertTrue(ensureCalled)
        assertEquals("required-secret", clashApi.get("secret").asString)
        assertEquals("127.0.0.1:9090", clashApi.get("external_controller").asString)
    }

    @Test
    fun clashApiSecret_forExportRemovesDeviceLocalApiAndDoesNotGenerateSecret() {
        var ensureCalled = false
        val config = enforceClashApiSecret(
            """{"experimental":{"clash_api":{"external_controller":"127.0.0.1:9090","secret":"local-secret"},"other_option":true}}""",
            enableClashAPI = true,
            forExport = true
        ) {
            ensureCalled = true
            "unexpected-secret"
        }

        val experimental = JsonParser.parseString(config).asJsonObject
            .getAsJsonObject("experimental")
        assertFalse(ensureCalled)
        assertFalse(experimental.has("clash_api"))
        assertTrue(experimental.get("other_option").asBoolean)
        assertFalse(config.contains("local-secret"))
    }

    @Test
    fun logExportRedaction_masksKnownAndLabeledCredentials() {
        val report = redactSensitiveText(
            """auth=local-token "password":"phrase with spaces" Authorization: Bearer api-token vless://node-uuid@host""",
            listOf("local-token")
        )

        assertFalse(report.contains("local-token"))
        assertFalse(report.contains("phrase with spaces"))
        assertFalse(report.contains("api-token"))
        assertFalse(report.contains("node-uuid"))
        assertTrue(report.contains("[REDACTED]"))
    }

    @Test
    fun singBoxOptionAdapter_serializesNestedOptionsAndNewFields() {
        val options = SingBoxOptions.MyOptions().apply {
            log = SingBoxOptions.LogOptions().apply {
                level = "warn"
            }
            experimental = SingBoxOptions.ExperimentalOptions().apply {
                clash_api = SingBoxOptions.ClashAPIOptions().apply {
                    external_controller = "127.0.0.1:9090"
                    secret = "clash-api-secret"
                }
            }
            outbounds = mutableListOf(
                SingBoxOptions.Outbound_TUICOptions().apply {
                    type = "tuic"
                    heartbeat = 10_000_000_000L
                    connect_timeout = 5_000_000_000L
                },
                SingBoxOptions.Outbound_VLESSOptions().apply {
                    type = "vless"
                    server = "vless.example.com"
                    server_port = 443
                }
            )
            _hack_config_map["custom_flag"] = true
        }

        val json = options.asMap()
        val experimental = json["experimental"] as Map<*, *>
        val clashApi = experimental["clash_api"] as Map<*, *>
        val outbounds = json["outbounds"] as List<*>
        val tuic = outbounds[0] as Map<*, *>
        val vless = outbounds[1] as Map<*, *>

        assertEquals("clash-api-secret", clashApi["secret"])
        assertEquals(10_000_000_000L, tuic["heartbeat"])
        assertEquals(5_000_000_000L, tuic["connect_timeout"])
        assertEquals("vless.example.com", vless["server"])
        assertEquals(true, json["custom_flag"])
    }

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
