package run.thespot.grrauto.core.network

import de.jensklingenberg.ktorfit.http.GET
import io.ktor.client.HttpClient
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.expectSuccess
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.serialization.json.*

interface FirmwareApi {
    @GET("version")
    suspend fun version(): String
}

internal expect fun firmware(http: HttpClient, base: String): FirmwareApi
internal expect fun wifiClient(): HttpClient
internal expect suspend fun logTail(response: HttpResponse, file: String): String
internal expect fun epochMs(): Long

fun JsonObject.str(key: String) = get(key)?.jsonPrimitive?.contentOrNull.orEmpty()
data class Snapshot(
    val version: JsonObject, val config: JsonObject, val overlay: JsonObject,
    val overlayExists: Boolean = true, val overlayEnabled: Boolean = true,
    val overlayReconnectRequired: Boolean = false, val overlayPath: String = "",
)
class Changed : Exception()
/** No Wi-Fi network with a 10.0.0.x address: the phone is not on the board network. */
class NoDongleWifi : Exception("No dongle Wi-Fi")
/** Board answered /version but is not the verified firmware. */
class IncompatibleFirmware(val board: String, val firmware: String) : Exception("Incompatible firmware: $board $firmware")
/** Board answered with a non-2xx status. */
class DongleHttp(val status: Int, val path: String) : Exception("Dongle HTTP $status on $path")
/** Transport failure: timeout, refused, reset — board unreachable or rebooting. */
class DongleUnreachable(cause: Throwable?) : Exception("Dongle unreachable", cause)
class FramePending : Exception()
class ProjectedFrame(val png: ByteArray, val tag: String?, val age: Long?, val channel: Int)

class WeftNetworkClient internal constructor(private val base: String, private val open: () -> HttpClient) {
    constructor() : this("http://10.0.0.1/", ::wifiClient)
    private suspend fun <T> session(block: suspend (HttpClient, JsonObject) -> T): T {
        val http = open()
        try {
            val api = firmware(http, base)
            val version = Json.parseToJsonElement(api.version()).jsonObject
            if (version.str("board") != "radxa03w" || version.str("version") != "1.3.0")
                throw IncompatibleFirmware(version.str("board"), version.str("version"))
            return block(http, version)
        } catch (e: NoDongleWifi) { throw e
        } catch (e: IncompatibleFirmware) { throw e
        } catch (e: Changed) { throw e
        } catch (e: FramePending) { throw e
        } catch (e: ClientRequestException) {
            throw DongleHttp(e.response.status.value, e.response.call.request.url.encodedPath)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            // Timeout / refused / reset / malformed body: distinguishable from the
            // cases above so the UI can say "board not answering" instead of guessing.
            if (e is IllegalStateException && e.message?.startsWith("No dongle Wi-Fi") == true) throw NoDongleWifi()
            throw DongleUnreachable(e)
        } finally { http.close() }
    }

    /** Liveness probe for status polling: version gate only, no config read. */
    suspend fun ping(): JsonObject = session { _, version -> version }

    /**
     * Best-effort clock sync. The board has no RTC and its AP has no internet, so it
     * boots at 1970 and certificate validation (MITM) can fail. aa-proxy-rs v1.3.0 has
     * no documented time endpoint; this posts the phone epoch to /time and reports
     * whether the firmware accepted it, so a future firmware endpoint lights up
     * without an app change. Never throws for a missing endpoint.
     */
    suspend fun syncTime(): Boolean = try {
        session { http, _ ->
            http.post(base + "time") {
                expectSuccess = false
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("epoch_ms", epochMs()) }.toString())
            }.status.isSuccess()
        }
    } catch (e: kotlinx.coroutines.CancellationException) { throw e
    } catch (e: Exception) { false }

    /** Re-apply an overlay body (e.g. after reboot wiped /dev/shm). Verified by re-read. */
    suspend fun applyOverlay(style: JsonObject, enabled: Boolean) = session { http, _ ->
        http.put(base + "overlay") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("enabled", enabled); put("overlay", style) }.toString())
        }
        val saved = http.fetch("overlay")
        check(saved["exists"]?.jsonPrimitive?.booleanOrNull != false)
        check(style.all { saved.getValue("overlay").jsonObject[it.key] == it.value })
    }
    private suspend fun HttpClient.fetch(path: String) =
        Json.parseToJsonElement(get(base + path).bodyAsText()).jsonObject

    // The SDR service ID is the media channel. Display IDs and TCP offsets are unrelated.
    suspend fun preview(previous: ProjectedFrame?): ProjectedFrame = session { http, _ ->
        try {
            val current = http.fetch("sdr-ui/current")
            val channel = current["displays"]?.jsonArray?.firstOrNull {
                it.jsonObject.str("display_type") == "DISPLAY_TYPE_MAIN"
            }?.jsonObject?.str("service_id")?.toIntOrNull()?.takeIf { it in 0..255 }
                ?: throw FramePending()
            val cached = previous?.takeIf { it.channel == channel }
            http.prepareGet(base + "sdr-ui/preview/$channel") {
                expectSuccess = false
                cached?.tag?.let { header(HttpHeaders.IfNoneMatch, it) }
            }.execute { response ->
                when (response.status) {
                    HttpStatusCode.NotModified -> cached ?: throw FramePending()
                    HttpStatusCode.NotFound -> throw FramePending()
                    HttpStatusCode.OK -> {
                        check(response.contentType()?.match(ContentType.Image.PNG) == true)
                        val limit = 4L * 1024 * 1024
                        val png = response.bodyAsChannel().readBuffer(limit + 1).readByteArray()
                        check(png.size in 1..limit.toInt())
                        ProjectedFrame(png, response.headers[HttpHeaders.ETag],
                            response.headers["X-Frame-Age-Secs"]?.toLongOrNull()?.coerceAtLeast(0), channel)
                    }
                    else -> error("Preview request failed")
                }
            }
        } catch (e: ClientRequestException) {
            if (e.response.status == HttpStatusCode.NotFound) throw FramePending()
            throw e
        }
    }

    suspend fun load() = session { http, version ->
        val envelope = http.fetch("overlay")
        Snapshot(
            version, http.fetch("config"), envelope.getValue("overlay").jsonObject,
            overlayExists = envelope["exists"]?.jsonPrimitive?.booleanOrNull ?: true,
            overlayEnabled = envelope["enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
            overlayReconnectRequired =
                envelope["reconnect_required_for_enable_change"]?.jsonPrimitive?.booleanOrNull ?: false,
            overlayPath = envelope.str("text_path"),
        )
    }
    suspend fun save(previous: Snapshot, changes: JsonObject, style: JsonObject?) = session { http, _ ->
        val live = http.fetch("config")
        if (live["ssid"] != previous.config["ssid"] || changes.keys.any { live[it] != previous.config[it] }) throw Changed()
        if (style != null && http.fetch("overlay")["overlay"] != previous.overlay) throw Changed()
        val merged = JsonObject(live + changes)
        if (changes.isNotEmpty()) {
            http.post(base + "config") {
                contentType(ContentType.Application.Json)
                setBody(merged.toString())
            }
            // 1.3.0 skips absent optional ports on a full save. Clear its existing TOML entry too.
            if (changes["media_dump_base_port"] == JsonNull) {
                http.post(base + "config-entry") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"key":"media_dump_base_port","value":null}""")
                }
            }
            val saved = http.fetch("config")
            check(changes.all { saved[it.key] == it.value })
        }
        if (style != null) {
            http.put(base + "overlay") {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("enabled", merged.getValue("overlay_enabled"))
                    put("overlay", style)
                }.toString())
            }
            val saved = http.fetch("overlay").getValue("overlay").jsonObject
            check(style.all { saved[it.key] == it.value })
        }
    }
    suspend fun reboot() = session { http, _ -> http.post(base + "reboot").bodyAsText() }
    suspend fun logs() = session { http, _ ->
        val name = http.fetch("config").str("logfile").substringAfterLast('/')
        http.prepareGet(base + "download").execute { logTail(it, name) }
    }
}
