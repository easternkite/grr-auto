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
internal expect fun rfc3339Now(): String
internal expect fun localTimeLabel(): String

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
/** Why a preview frame is not available yet; the UI wording differs per reason. */
enum class PreviewReason {
    /** /sdr-ui/current 404: no ServiceDiscoveryResponse observed (AA not connected yet). */
    NoServiceDiscovery,
    /** SDR exists but has no usable DISPLAY_TYPE_MAIN service_id. */
    NoMainDisplay,
    /** No media sink for the channel: media_dump_base_port/mitm were not set before the session SDR. */
    NoMediaSink,
    /** Sink exists but no codec config cached yet. */
    NoCodecConfig,
    /** Sink exists but no IDR keyframe burst cached yet. */
    NoIdrFrame,
    /** The board answered for a different channel than the one requested. */
    WrongChannel,
    /** Any other 404 body from the preview endpoint; [FramePending.detail] carries it. */
    Unknown,
}
class FramePending(
    val reason: PreviewReason = PreviewReason.Unknown,
    val channel: Int? = null,
    val status: Int? = null,
    val detail: String = "",
) : Exception("Preview pending: $reason channel=$channel status=$status $detail")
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
        } catch (e: DongleHttp) { throw e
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
     * boots at 1970 and certificate validation (MITM) can fail. aa-proxy-rs v1.3.0
     * src/web.rs accepts POST /set-time with a plain-text RFC3339 body and sets the
     * clock via clock_settime. Sync before starting an AA session: a session that
     * already fell back to passthrough stays passthrough until reconnect. Never throws.
     */
    /** Phone wall-clock label (HH:mm:ss) for the last-sync readout. */
    fun nowLabel(): String = localTimeLabel()

    suspend fun syncTime(): Boolean = try {
        session { http, _ ->
            http.post(base + "set-time") {
                expectSuccess = false
                contentType(ContentType.Text.Plain)
                setBody(rfc3339Now())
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
        // expectSuccess=false: a 404 here is a normal state (no AA session yet),
        // and its body says which state — do not collapse it into a generic error.
        val currentResponse = http.get(base + "sdr-ui/current") { expectSuccess = false }
        if (currentResponse.status == HttpStatusCode.NotFound) throw FramePending(
            PreviewReason.NoServiceDiscovery, status = 404, detail = currentResponse.bodyAsText().take(200))
        if (!currentResponse.status.isSuccess()) throw DongleHttp(
            currentResponse.status.value, currentResponse.call.request.url.encodedPath)
        val current = Json.parseToJsonElement(currentResponse.bodyAsText()).jsonObject
        val channel = current["displays"]?.jsonArray?.firstOrNull {
            it.jsonObject.str("display_type") == "DISPLAY_TYPE_MAIN"
        }?.jsonObject?.str("service_id")?.toIntOrNull()?.takeIf { it in 0..255 }
            ?: throw FramePending(PreviewReason.NoMainDisplay, status = 200,
                detail = "displays=" + (current["displays"]?.jsonArray?.size ?: 0))
        val cached = previous?.takeIf { it.channel == channel }
        http.prepareGet(base + "sdr-ui/preview/$channel") {
            expectSuccess = false
            cached?.tag?.let { header(HttpHeaders.IfNoneMatch, it) }
        }.execute { response ->
            when (response.status) {
                HttpStatusCode.NotModified -> cached ?: throw FramePending(
                    PreviewReason.NoIdrFrame, channel, 304)
                HttpStatusCode.NotFound -> throw previewPending(channel, response.bodyAsText())
                HttpStatusCode.OK -> {
                    check(response.contentType()?.match(ContentType.Image.PNG) == true)
                    val limit = 4L * 1024 * 1024
                    val png = response.bodyAsChannel().readBuffer(limit + 1).readByteArray()
                    check(png.size in 1..limit.toInt())
                    ProjectedFrame(png, response.headers[HttpHeaders.ETag],
                        response.headers["X-Frame-Age-Secs"]?.toLongOrNull()?.coerceAtLeast(0), channel)
                }
                else -> throw DongleHttp(response.status.value, response.call.request.url.encodedPath)
            }
        }
    }

    /**
     * Map an aa-proxy-rs v1.3.0 preview 404 body to a reason. Bodies (src/web.rs,
     * src/sdr_ui_preview.rs): "no media sink for this channel yet (is
     * media_dump_base_port configured?)", "no preview frame available yet: ch 0x08:
     * no codec config cached yet for this channel", "...: no IDR frame cached yet...".
     */
    private fun previewPending(channel: Int, body: String): FramePending {
        val detail = body.trim().take(200)
        val answered = Regex("""ch 0x([0-9a-fA-F]+)""").find(detail)?.groupValues?.get(1)?.toIntOrNull(16)
        val reason = when {
            answered != null && answered != channel -> PreviewReason.WrongChannel
            "no media sink" in detail -> PreviewReason.NoMediaSink
            "no codec config" in detail -> PreviewReason.NoCodecConfig
            "no IDR" in detail || "IDR burst was empty" in detail -> PreviewReason.NoIdrFrame
            else -> PreviewReason.Unknown
        }
        return FramePending(reason, answered ?: channel, 404, detail)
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
            val envelope = http.fetch("overlay")
            val saved = envelope.getValue("overlay").jsonObject
            check(style.all { saved[it.key] == it.value })
            // A toggle-only save (overlay_enabled changed, style unchanged) must
            // still land the enabled flag; verify it, not just the style body.
            check(envelope["enabled"]?.jsonPrimitive?.booleanOrNull ==
                merged["overlay_enabled"]?.jsonPrimitive?.booleanOrNull)
        }
    }
    suspend fun reboot() = session { http, _ -> http.post(base + "reboot").bodyAsText() }
    suspend fun logs() = session { http, _ ->
        val name = http.fetch("config").str("logfile").substringAfterLast('/')
        http.prepareGet(base + "download").execute { logTail(it, name) }
    }
}
