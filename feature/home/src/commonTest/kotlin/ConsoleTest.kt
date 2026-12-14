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
}
