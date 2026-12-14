package run.thespot.grrauto.feature.home

import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import run.thespot.grrauto.core.network.*

internal val sample = Snapshot(
    Json.parseToJsonElement("""{"model":"Radxa ZERO 3W","version":"1.3.0"}""").jsonObject,
    Json.parseToJsonElement("""{"ssid":"GRR-AA","country_code":"KR","band":"5","channel":36,"media_dump_base_port":null,"external_antenna":false,"enable_ssh":false,"mitm":true,"dpi":130,"overlay_enabled":true,"collect_location":false,"logfile":"/data/aa-proxy-rs.log"}""").jsonObject,
    Json.parseToJsonElement("""{"text":"{{speed_kmh:0}} km/h   •   {{time}}","anchor_horizontal":"right","anchor_vertical":"top","text_scale":2,"box_opacity_percent":75,"text_rgb":[92,255,201]}""").jsonObject
)

internal class Console(val client: WeftNetworkClient = WeftNetworkClient()) {
    var original by mutableStateOf<Snapshot?>(null)
    var config by mutableStateOf(sample.config)
    var style by mutableStateOf(sample.overlay)
    var demo by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var message by mutableStateOf("")
    var logs by mutableStateOf("")
    var tab by mutableStateOf(0)
    var confirm by mutableStateOf("")
    var filter by mutableStateOf("")
    /** Real link state from polling, not just "a snapshot was loaded once". */
    var online by mutableStateOf(false)
    var pollFailures by mutableStateOf(0)
    /** null = not tried, true = firmware accepted /set-time, false = sync failed. */
    var timeSynced by mutableStateOf<Boolean?>(null)
    var awaitingReboot by mutableStateOf(false)
    /**
     * True after saving media/mitm/overlay changes: the preview sink and the
     * overlay latch are fixed at AA session start (SDR), so the preview stays
     * gated until the user disconnects and reconnects Android Auto. A dongle
     * reboot is NOT required for these keys.
     */
    var reconnectRequired by mutableStateOf(false)
    private var rememberedOverlay: JsonObject? = null
    private var rememberedOverlayEnabled = true
    private var repairNote = ""
    val edits get() = JsonObject(config.filter { original?.config?.get(it.key) != it.value })
    val dirty get() = original != null && (edits.isNotEmpty() || style != original?.overlay)
    /**
     * Overlay body to PUT on save, or null. An overlay_enabled toggle with an
     * unchanged style must still PUT /overlay: POST /config alone never moves
     * the session-latched enabled flag the firmware reads.
     */
    val overlayToSave get() = style.takeIf { it != original?.overlay || "overlay_enabled" in edits }
    fun markReconnected() { reconnectRequired = false }
    fun set(key: String, value: JsonElement) { config = JsonObject(config + (key to value)) }
    fun paint(key: String, value: JsonElement) { style = JsonObject(style + (key to value)) }
    fun receive(data: Snapshot?, simulation: Boolean = false) {
        original = data
        config = data?.config ?: sample.config
        style = data?.overlay ?: sample.overlay
        demo = simulation
        message = ""
        logs = ""
        online = data != null
        if (data != null) {
            pollFailures = 0
            if (data.overlayExists) {
                rememberedOverlay = data.overlay
                rememberedOverlayEnabled = data.overlayEnabled
            }
        }
        if (data == null) { tab = 0; reconnectRequired = false }
    }

    /**
     * Load with bounded retry/backoff for transient transport failures, then repair
     * state that a reboot destroys: a /dev/shm overlay file that no longer exists is
     * re-applied from the last body this app saw, and the phone clock is offered to
     * the board (best effort; v1.3.0 firmware has no time endpoint yet).
     */
    private suspend fun loadFresh(): Snapshot {
        var last: Exception? = null
        for (attempt in 0..2) {
            try {
                var data = client.load()
                val remembered = rememberedOverlay
                if (!data.overlayExists && remembered != null) {
                    client.applyOverlay(remembered, rememberedOverlayEnabled)
                    data = client.load()
                    repairNote = "재부팅으로 사라진 오버레이를 다시 적용했습니다. Android Auto를 다시 연결하세요."
                }
                if (timeSynced != true) timeSynced = client.syncTime()
                awaitingReboot = false
                return data
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                last = e
                val transient = e is DongleUnreachable || e is NoDongleWifi ||
                    (e is DongleHttp && e.status >= 500)
                if (!transient || attempt == 2) throw e
                delay(500L shl attempt)
            }
        }
        throw last ?: IllegalStateException("load failed")
    }

    /** One status-poll tick. Never overwrites the draft; only link state changes. */
    suspend fun poll() {
        if (demo || busy) return
        if (original == null) {
            if (!awaitingReboot) return
            try { receive(loadFresh()); message = repairNote; repairNote = "" } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                pollFailures++
            }
            return
        }
        try {
            client.ping()
            online = true
            pollFailures = 0
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            pollFailures++
            if (pollFailures >= 2) online = false
        }
    }

    fun describe(e: Exception, action: String): String = when {
        e is Changed -> "동글 설정이 바뀌었습니다. 다시 불러오세요."
        e is NoDongleWifi -> "동글 Wi-Fi에 연결돼 있지 않습니다. Wi-Fi 설정에서 동글 네트워크를 선택하세요."
        e is IncompatibleFirmware ->
            "지원하지 않는 동글 펌웨어입니다 (${e.board} ${e.firmware}). aa-proxy-rs 1.3.0이 필요합니다."
        e is DongleHttp -> "동글이 오류를 반환했습니다 (HTTP ${e.status}). 잠시 후 다시 시도하세요."
        e is DongleUnreachable && action == "save" ->
            "동글 응답이 없습니다. 일부 설정이 저장됐을 수 있으니 다시 불러와 확인하세요."
        e is DongleUnreachable ->
            "동글이 응답하지 않습니다. 전원과 Wi-Fi 연결을 확인하세요. 재부팅 중이면 잠시 기다리세요."
        action == "save" -> "일부 설정이 저장됐을 수 있습니다. 다시 불러와 확인하세요."
        action == "logs" -> "로그를 읽지 못했습니다. 연결과 로그 경로를 확인하세요."
        else -> "GRR-AA Wi-Fi와 동글 전원을 확인한 뒤 다시 시도하세요."
    }
    /** Korean, reason-specific preview failure text (status/channel/detail kept). */
    fun previewMessage(e: FramePending): String {
        val ch = e.channel?.let { " (채널 $it)" } ?: ""
        return when (e.reason) {
            PreviewReason.NoServiceDiscovery ->
                "아직 Android Auto 화면 정보가 없습니다. AA 연결을 끊고 다시 연결한 뒤 불러오세요."
            PreviewReason.NoMainDisplay ->
                "메인 화면 채널을 찾지 못했습니다. AA 연결을 끊고 다시 연결한 뒤 불러오세요."
            PreviewReason.NoMediaSink ->
                "미디어 수신 채널이 없습니다$ch. 미디어 공유와 MITM을 켜서 저장한 뒤, AA 연결을 끊고 다시 연결하세요. 동글 재부팅은 필요 없습니다."
            PreviewReason.NoCodecConfig ->
                "코덱 설정이 아직 없습니다$ch. AA 화면이 뜬 뒤 잠시 후 다시 불러오세요. 계속되면 AA를 다시 연결하세요."
            PreviewReason.NoIdrFrame ->
                "키프레임(IDR)이 아직 없습니다$ch. AA 화면이 바뀐 뒤 다시 불러오세요. 계속되면 AA를 다시 연결하세요."
            PreviewReason.WrongChannel ->
                "동글이 다른 채널로 응답했습니다$ch. AA 연결을 끊고 다시 연결한 뒤 불러오세요."
            PreviewReason.Unknown ->
                "미리보기를 만들지 못했습니다 (HTTP ${e.status ?: "?"}$ch): ${e.detail.ifBlank { "응답 본문 없음" }}"
        }
    }
    val port get() = config.str("media_dump_base_port").toIntOrNull()?.takeIf { it > 0 }
    fun setPreview(enabled: Boolean) {
        val oldPort = original?.config?.get("media_dump_base_port") ?: JsonNull
        set("media_dump_base_port", if (enabled) oldPort.takeIf {
            it.jsonPrimitive.intOrNull?.let { port -> port > 0 } == true
        } ?: JsonPrimitive(12345) else JsonNull)
        if (enabled) set("mitm", JsonPrimitive(true))
    }
    fun validation(): String? {
        val ssid = config.str("ssid")
        val password = edits.str("wpa_passphrase")
        return when {
            ssid.isBlank() || ssid.encodeToByteArray().size > 32 || ssid.any { it.isISOControl() } -> "Wi-Fi 이름은 1~32바이트로 입력하세요."
            "wpa_passphrase" in edits && (password.length !in 8..63 || password.any { it.code !in 32..126 }) -> "비밀번호는 영문, 숫자, 기호로 8~63자까지 가능합니다."
            port != null && config.str("mitm") != "true" -> "미리보기를 끄거나 MITM을 켜세요."
            config.str("overlay_enabled") == "true" && config.str("mitm") != "true" -> "오버레이를 쓰려면 화면 탭에서 MITM을 켜세요."
            style.str("text").encodeToByteArray().size > 8192 -> "오버레이 문구가 너무 깁니다."
            else -> null
        }
    }
    suspend fun run(action: String) {
        if (busy) return
        busy = true
        message = ""
        try {
            if (demo && action != "exit") {
                when (action) {
                    "logs" -> logs = "[DEMO] Wi-Fi 5 GHz · CH 36\n[DEMO] Android Auto connected\n[DEMO] Video stream started"
                    "save" -> {
                        validation()?.let { message = it; return }
                        reconnectRequired = edits.keys.any { it in reconnectKeys }
                        original = Snapshot(sample.version, config, style)
                        message = "체험 화면에만 반영했습니다."
                    }
                    "reload" -> receive(sample, true)
                }
                return
            }
            when (action) {
                "exit" -> { awaitingReboot = false; receive(null) }
                "reload" -> { receive(loadFresh()); message = repairNote; repairNote = "" }
                "save" -> {
                    validation()?.let { message = it; return }
                    val before = original ?: return
                    val savedKeys = edits.keys
                    val needsReboot = savedKeys.any { it in rebootKeys }
                    val needsReconnect = savedKeys.any { it in reconnectKeys }
                    client.save(before, edits, overlayToSave)
                    if (overlayToSave != null) {
                        rememberedOverlay = style
                        rememberedOverlayEnabled = config.str("overlay_enabled") == "true"
                    }
                    receive(loadFresh())
                    // Set after receive(): a plain reload must not clear the gate.
                    reconnectRequired = needsReconnect || needsReboot
                    message = (when {
                        needsReboot -> "저장 완료 · 기기 탭에서 동글을 재부팅한 뒤 AA를 다시 연결하세요."
                        needsReconnect -> "저장 완료 · AA 연결을 끊고 다시 연결하세요. 동글 재부팅은 필요 없습니다. 다시 연결한 뒤 미리보기를 불러오세요."
                        else -> "저장 완료 · Android Auto를 다시 연결하세요."
                    }) + if (repairNote.isNotBlank()) " " + repairNote else ""
                    repairNote = ""
                }
                "logs" -> logs = client.logs()
                "reboot" -> {
                    rememberedOverlay = original?.overlay ?: rememberedOverlay
                    rememberedOverlayEnabled = original?.overlayEnabled ?: rememberedOverlayEnabled
                    client.reboot()
                    receive(null)
                    awaitingReboot = true
                    timeSynced = null
                    message = "재부팅을 요청했습니다. 동글이 돌아오면 자동으로 다시 연결합니다."
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            message = describe(e, action)
            if (e is DongleUnreachable || e is NoDongleWifi) online = false
        } finally { busy = false }
    }
    companion object {
        /** Wi-Fi identity: only re-read at board start, so these need a reboot. */
        val rebootKeys = setOf("band","channel","ssid","wpa_passphrase","country_code","external_antenna")
        /** Latched at AA session start (SDR): need an AA reconnect, not a reboot. */
        val reconnectKeys = setOf("media_dump_base_port","mitm","overlay_enabled")
    }
}
