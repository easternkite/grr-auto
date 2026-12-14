package run.thespot.grrauto.feature.home

import kotlin.test.*
import kotlinx.serialization.json.JsonPrimitive
import run.thespot.grrauto.core.network.*

class ConsoleTest {
    @Test fun editsAreMinimalAndReversible() {
        val s = Console()
        s.receive(sample, true)
        s.set("channel", JsonPrimitive(44))
        assertEquals(setOf("channel"), s.edits.keys)
        s.set("channel", JsonPrimitive(36))
        assertFalse(s.dirty)
        s.paint("text", JsonPrimitive("test"))
        assertTrue(s.dirty)
        assertTrue(s.edits.isEmpty())
    }

    @Test fun validationProtectsWifiAndOverlay() {
        val s = Console()
        s.receive(sample, true)
        assertNull(s.validation())
        s.set("ssid", JsonPrimitive("가".repeat(11)))
        assertNotNull(s.validation())
        s.receive(sample, true)
        s.set("wpa_passphrase", JsonPrimitive("short"))
        assertNotNull(s.validation())
        s.receive(sample, true)
        s.set("mitm", JsonPrimitive(false))
        assertNotNull(s.validation())
    }

    @Test fun sharingIsOptInAndRetainsAnExistingCustomPort() {
        val state = Console()
        state.receive(sample, true)
        assertNull(state.port)
        state.setPreview(true)
        assertEquals(12345,state.port)
        state.setPreview(false)
        assertFalse(state.dirty)
        state.set("media_dump_base_port", JsonPrimitive(22000))
        state.receive(sample.copy(config=state.config),true)
        state.setPreview(false)
        assertNull(state.port)
        state.setPreview(true)
        assertEquals(22000,state.port)
    }

    @Test fun errorsAreSpecific() {
        val s = Console()
        assertTrue(s.describe(NoDongleWifi(), "reload").contains("Wi-Fi"))
        assertTrue(s.describe(IncompatibleFirmware("radxa03w", "1.2.0"), "reload").contains("1.2.0"))
        assertTrue(s.describe(DongleHttp(500, "/config"), "reload").contains("500"))
        assertTrue(s.describe(DongleUnreachable(null), "reload").contains("응답하지 않습니다"))
    }

    @Test fun overlayToggleOnlyStillSavesOverlay() {
        val s = Console()
        s.receive(sample, true)
        assertNull(s.overlayToSave)
        s.set("overlay_enabled", JsonPrimitive(false))
        assertEquals(sample.overlay, s.overlayToSave)
    }

    @Test fun previewMessagesAreReasonSpecific() {
        val s = Console()
        assertTrue(s.previewMessage(FramePending(PreviewReason.NoMediaSink, 8, 404)).contains("미디어 수신 채널"))
        assertTrue(s.previewMessage(FramePending(PreviewReason.NoMediaSink, 8, 404)).contains("채널 8"))
        assertTrue(s.previewMessage(FramePending(PreviewReason.NoCodecConfig, 8, 404)).contains("코덱"))
        assertTrue(s.previewMessage(FramePending(PreviewReason.NoIdrFrame, 8, 404)).contains("IDR"))
        assertTrue(s.previewMessage(FramePending(PreviewReason.WrongChannel, 9, 404)).contains("다른 채널"))
        assertTrue(s.previewMessage(FramePending(PreviewReason.NoServiceDiscovery, null, 404)).contains("화면 정보"))
        assertTrue(s.previewMessage(FramePending(PreviewReason.Unknown, 8, 404, "boom")).contains("boom"))
    }

    @Test fun reconnectKeysNeedAaReconnectNotReboot() {
        assertTrue("media_dump_base_port" in Console.reconnectKeys)
        assertTrue("mitm" in Console.reconnectKeys)
        assertTrue("overlay_enabled" in Console.reconnectKeys)
        assertFalse(Console.reconnectKeys.any { it in Console.rebootKeys })
        val s = Console()
        s.receive(sample, true)
        s.reconnectRequired = true
        s.markReconnected()
        assertFalse(s.reconnectRequired)
    }
}
