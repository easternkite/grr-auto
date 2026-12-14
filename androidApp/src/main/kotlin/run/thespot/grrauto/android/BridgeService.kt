package run.thespot.grrauto.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Phone-side endpoints the dongle's reverse TCP bridge dials (9999 HTTP, 9998 WS,
 * 9997 SWUPDATE in aa-proxy-rs logs). The bridge protocol beyond the port names is
 * not documented in this repository, so this is a minimal, honest listener: it
 * accepts the connection (instead of connection-refused), answers plain HTTP on
 * 9999 with a JSON identity + phone epoch, and holds other ports briefly without
 * inventing a protocol. It keeps the process alive as a foreground service so the
 * ports stay open while Android Auto runs in the background.
 */
class BridgeService : Service() {
    private val pool = Executors.newCachedThreadPool()
    @Volatile private var running = false
    private val sockets = mutableListOf<ServerSocket>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "GRR Auto 동글 연결", NotificationManager.IMPORTANCE_LOW)
        )
        val notification: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("GRR Auto")
            .setContentText("동글 연결 대기 중")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(1, notification)
        }
        if (!running) {
            running = true
            for (port in PORTS) pool.execute { listen(port) }
        }
        return START_STICKY
    }

    private fun listen(port: Int) {
        try {
            val server = ServerSocket(port)
            synchronized(sockets) { sockets.add(server) }
            while (running) {
                val client = server.accept()
                pool.execute { handle(port, client) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "bridge port $port unavailable: ${e.message}")
        }
    }

    private fun handle(port: Int, client: Socket) {
        client.use { socket ->
            socket.soTimeout = 3000
            try {
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val first = reader.readLine().orEmpty()
                Log.i(TAG, "bridge $port from ${socket.inetAddress.hostAddress}: ${first.take(80)}")
                if (port == 9999) {
                    val body = """{"status":"ok","service":"grr-auto","epoch_ms":${System.currentTimeMillis()}}"""
                    val response = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                        "Content-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n" + body
                    socket.getOutputStream().write(response.toByteArray())
                    socket.getOutputStream().flush()
                }
                // 9998/9997: protocol undocumented here; accept and close cleanly
                // rather than refusing, and leave the log line as the diagnostic.
            } catch (e: Exception) {
                Log.w(TAG, "bridge $port session ended: ${e.message}")
            }
        }
    }

    override fun onDestroy() {
        running = false
        synchronized(sockets) { sockets.forEach { runCatching { it.close() } } }
        pool.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "GrrBridge"
        private const val CHANNEL = "grr-bridge"
        private val PORTS = listOf(9999, 9998, 9997)
    }
}
