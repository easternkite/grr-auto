package run.thespot.grrauto.core.network

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import kotlin.test.*

class ProtocolTest {
    @Test fun readEditVerifyAndDetectConflict() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var config = """{"ssid":"TEST","channel":36,"overlay_enabled":true,"extra":42}"""
        var overlay = """{"enabled":true,"exists":false,"text_path":"/dev/shm/overlay.json","reconnect_required_for_enable_change":true,"overlay":{"text":"A"}}"""
        val writes = mutableListOf<String>()
        var setTimeBody = ""
        server.createContext("/") { request ->
            val path = request.requestURI.path
            if (request.requestMethod != "GET") writes.add(request.requestMethod + " " + path)
            val body = when (path) {
                "/version" -> """{"board":"radxa03w","version":"1.3.0"}"""
                "/overlay" -> {
                    if (request.requestMethod == "PUT") overlay = request.requestBody.bufferedReader().readText()
                    overlay
                }
                "/config" -> {
                    if (request.requestMethod == "POST") config = request.requestBody.bufferedReader().readText()
                    config
                }
                "/set-time" -> { setTimeBody = request.requestBody.bufferedReader().readText(); "ok" }
                else -> "ok"
            }.toByteArray()
            request.responseHeaders.add("Content-Type","application/json")
            request.sendResponseHeaders(200,body.size.toLong())
            request.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val client = WeftNetworkClient("http://127.0.0.1:${server.address.port}/") { HttpClient(OkHttp) }
            val initial = client.load()
            assertFalse(initial.overlayExists)
            assertTrue(initial.overlayEnabled)
            assertTrue(initial.overlayReconnectRequired)
            assertEquals("/dev/shm/overlay.json", initial.overlayPath)
            assertEquals("1.3.0", client.ping().str("version"))
            assertTrue(client.syncTime())
            assertTrue(Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?([+-]\d{2}:\d{2}|Z)$""").matches(setTimeBody), setTimeBody)
            client.applyOverlay(buildJsonObject { put("text","A") }, true)
            val diff = buildJsonObject { put("channel",44) }
            client.save(initial,diff,buildJsonObject { put("text","B") })
            val after = client.load()
            assertEquals("42",after.config.str("extra"))
            assertEquals("44",after.config.str("channel"))
            assertEquals("B",after.overlay.str("text"))
            assertFailsWith<Changed> { client.save(initial,diff,null) }
            client.reboot()
            assertEquals(listOf("POST /set-time","PUT /overlay","POST /config","PUT /overlay","POST /reboot"), writes)
        } finally { server.stop(0) }
    }

    @Test fun projectionSelectsMainServiceAndReusesUnchangedCapture() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var available = false
        server.createContext("/") { req ->
            val image = req.requestURI.path == "/sdr-ui/preview/8"
            val code = when {
                image && !available -> 404
                image && req.requestHeaders.getFirst("If-None-Match") == "tag" -> 304
                else -> 200
            }
            val body = when (req.requestURI.path) {
                "/version" -> """{"board":"radxa03w","version":"1.3.0"}"""
                "/sdr-ui/current" -> """{"displays":[{"display_type":"DISPLAY_TYPE_CLUSTER","service_id":1},{"display_type":"DISPLAY_TYPE_MAIN","display_id":0,"service_id":8}]}"""
                else -> "fixture"
            }.toByteArray()
            req.responseHeaders.add("Content-Type",if (image) "image/png" else "application/json")
            req.responseHeaders.add("X-Frame-Age-Secs","6")
            req.responseHeaders.add("ETag","tag")
            req.sendResponseHeaders(code,if (code == 304) -1L else body.size.toLong())
            req.responseBody.use { if (code != 304) it.write(body) }
        }
        server.start()
        try {
            val client = WeftNetworkClient("http://127.0.0.1:${server.address.port}/") { HttpClient(OkHttp) }
            assertFailsWith<FramePending> { client.preview(null) }
            available = true
            val frame = client.preview(null)
            assertEquals(8,frame.channel)
            assertEquals(6L,frame.age)
            assertSame(frame,client.preview(frame))
        } finally { server.stop(0) }
    }
}
