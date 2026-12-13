package run.thespot.grrauto.feature.home

import androidx.compose.runtime.*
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
    val edits get() = JsonObject(config.filter { original?.config?.get(it.key) != it.value })
    val dirty get() = original != null && (edits.isNotEmpty() || style != original?.overlay)
    fun set(key: String, value: JsonElement) { config = JsonObject(config + (key to value)) }
    fun paint(key: String, value: JsonElement) { style = JsonObject(style + (key to value)) }
    fun receive(data: Snapshot?, simulation: Boolean = false) {
        original = data
        config = data?.config ?: sample.config
        style = data?.overlay ?: sample.overlay
        demo = simulation
        message = ""
        logs = ""
        if (data == null) tab = 0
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
                        original = Snapshot(sample.version, config, style)
                        message = "체험 화면에만 반영했습니다."
                    }
                    "reload" -> receive(sample, true)
                }
                return
            }
            when (action) {
                "exit" -> receive(null)
                "reload" -> receive(client.load())
                "save" -> {
                    validation()?.let { message = it; return }
                    val before = original ?: return
                    val changeWifi = edits.keys.any { it in listOf("media_dump_base_port","mitm","band","channel","ssid","wpa_passphrase","country_code","external_antenna") }
                    client.save(before, edits, style.takeIf { it != before.overlay })
                    receive(client.load())
                    message = if (changeWifi) "저장 완료 · 기기 탭에서 재부팅한 뒤 다시 연결하세요." else "저장 완료 · Android Auto를 다시 연결하세요."
                }
                "logs" -> logs = client.logs()
                "reboot" -> {
                    client.reboot()
                    receive(null)
                    message = "재부팅을 요청했습니다. Wi-Fi가 다시 나타나면 연결하세요."
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            message = when {
                e is Changed -> "동글 설정이 바뀌었습니다. 다시 불러오세요."
                action == "save" -> "일부 설정이 저장됐을 수 있습니다. 다시 불러와 확인하세요."
                action == "logs" -> "로그를 읽지 못했습니다. 연결과 로그 경로를 확인하세요."
                else -> "GRR-AA Wi-Fi와 동글 전원을 확인한 뒤 다시 시도하세요."
            }
        } finally { busy = false }
    }
}
