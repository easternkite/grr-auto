package run.thespot.grrauto.core.network

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.statement.*
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Proxy
import java.util.zip.GZIPInputStream

object Wifi {
    lateinit var manager: ConnectivityManager
}

@Suppress("DEPRECATION")
internal actual fun wifiClient(): HttpClient {
    val manager = Wifi.manager
    val wifi = manager.allNetworks.firstOrNull { network ->
        manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
            manager.getLinkProperties(network)?.linkAddresses?.any { it.address.hostAddress?.startsWith("10.0.0.") == true } == true
    } ?: throw NoDongleWifi()
    return HttpClient(OkHttp) {
        followRedirects = false
        expectSuccess = true
        install(HttpTimeout) { connectTimeoutMillis = 3000; requestTimeoutMillis = 12000 }
        engine { config {
            socketFactory(wifi.socketFactory)
            proxy(Proxy.NO_PROXY)
            retryOnConnectionFailure(false)
        } }
    }
}

internal actual suspend fun logTail(response: HttpResponse, file: String): String = withContext(Dispatchers.IO) {
    GZIPInputStream(response.bodyAsChannel().toInputStream()).use { stream ->
        readTar(stream, file)
    }
}

// Read only regular log members, never extract filesystem paths. Bound decompression and memory.
internal fun readTar(stream: java.io.InputStream, file: String): String {
    val header = ByteArray(512)
    val buffer = ByteArray(8192)
    var total = 0L
    var last = ""
    val input = java.io.DataInputStream(stream)
    while (total < 64L * 1024 * 1024) {
        input.readFully(header)
        if (header[0] == 0.toByte()) break
        val name = header.decodeToString(0, 100).substringBefore('\u0000').substringAfterLast('/')
        val size = header.decodeToString(124, 136).trim(' ', '\u0000').toInt(8)
        require(size in 0..(64 * 1024 * 1024))
        val length = (size + 511) / 512 * 512
        total += length + 512
        val keep = if (name == file || name.endsWith(".log")) minOf(size, 65536) else 0
        var skipped = size - keep
        while (skipped > 0) {
            val count = minOf(buffer.size, skipped)
            input.readFully(buffer, 0, count)
            skipped -= count
        }
        val bytes = ByteArray(keep)
        input.readFully(bytes)
        input.readFully(buffer, 0, length - size)
        if (keep > 0) {
            last = bytes.decodeToString().lines().takeLast(100)
                .filterNot { Regex("(?i)password|passphrase|token|secret|authorization").containsMatchIn(it) }
                .joinToString("\n")
            if (name == file) break
        }
    }
    return last.ifBlank { "표시할 로그가 없습니다." }
}
internal actual fun firmware(http: HttpClient, base: String) = de.jensklingenberg.ktorfit.Ktorfit.Builder().baseUrl(base).httpClient(http).build().createFirmwareApi()

internal actual fun rfc3339Now(): String =
    java.time.OffsetDateTime.now().format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME)

internal actual fun localTimeLabel(): String =
    java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
