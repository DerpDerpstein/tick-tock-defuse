package com.ticktockpasscode

import com.ticktockpasscode.server.GameServer
import com.ticktockpasscode.server.GameServerListener
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GameServerTest {

    @Test
    fun servesHttpAndMultipleConcurrentWebSockets() {
        val sampleHtml = "<!doctype html><html><body>Tick Tock Defuse Test</body></html>"
        val connectedIds = CopyOnWriteArrayList<String>()
        val receivedMessages = CopyOnWriteArrayList<String>()
        val threeConnected = CountDownLatch(3)
        val threeBuzzes = CountDownLatch(3)

        val listener = object : GameServerListener {
            override fun onClientConnected(clientId: String) {
                connectedIds.add(clientId)
                threeConnected.countDown()
            }

            override fun onClientDisconnected(clientId: String) {}

            override fun onClientMessage(clientId: String, type: String, payload: JSONObject) {
                receivedMessages.add("$clientId:$type")
                if (type == "BUZZ") threeBuzzes.countDown()
            }
        }

        val server = GameServer(
            controllerHtmlBytes = sampleHtml.toByteArray(Charsets.UTF_8),
            httpPort = 0,
            httpsPort = 0,
            sslKeystoreProvider = null,
            listener = listener
        )

        server.startServer()
        try {
            val port = server.actualHttpPort
            assertTrue("Server should bind a valid ephemeral port", port > 0)

            // 1. Verify GET / returns exact HTML
            val conn = (URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3000
            }
            assertEquals(200, conn.responseCode)
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            assertEquals(sampleHtml, body)
            conn.disconnect()

            // 2. Verify GET /favicon.ico returns 204
            val fav = (URL("http://127.0.0.1:$port/favicon.ico").openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3000
            }
            assertEquals(204, fav.responseCode)
            fav.disconnect()

            // 3. Connect 3 concurrent WebSocket clients
            val clients = (1..3).map { openTestWsClient(port) }
            try {
                assertTrue("All 3 WS clients should connect", threeConnected.await(5, TimeUnit.SECONDS))

                // Each client sends app-level PING and gets PONG back, then sends BUZZ
                for ((idx, c) in clients.withIndex()) {
                    sendMaskedWsText(c.second, """{"type":"PING"}""")
                    val pong = readServerWsText(c.third)
                    assertEquals("PONG", JSONObject(pong).getString("type"))
                    sendMaskedWsText(c.second, """{"type":"BUZZ","client":$idx}""")
                }

                assertTrue("Server should receive all 3 BUZZ messages", threeBuzzes.await(5, TimeUnit.SECONDS))

                // Broadcast from server and verify all 3 clients receive it
                server.broadcast(JSONObject().put("type", "STATE_SYNC").put("phase", "LOBBY"))
                for (c in clients) {
                    val sync = JSONObject(readServerWsText(c.third))
                    assertEquals("STATE_SYNC", sync.getString("type"))
                    assertEquals("LOBBY", sync.getString("phase"))
                }
            } finally {
                for (c in clients) {
                    try { c.first.close() } catch (_: Throwable) {}
                }
            }
        } finally {
            server.stopServer()
        }
    }

    private fun openTestWsClient(port: Int): Triple<Socket, OutputStream, BufferedInputStream> {
        val sock = Socket("127.0.0.1", port).apply {
            soTimeout = 5000
            tcpNoDelay = true
        }
        val out = sock.getOutputStream()
        val inp = BufferedInputStream(sock.getInputStream())
        val req = "GET /ws HTTP/1.1\r\n" +
            "Host: 127.0.0.1:$port\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n" +
            "Sec-WebSocket-Version: 13\r\n\r\n"
        out.write(req.toByteArray(Charsets.US_ASCII))
        out.flush()

        // Read until \r\n\r\n
        val sb = StringBuilder()
        while (!sb.endsWith("\r\n\r\n")) {
            val b = inp.read()
            if (b == -1) break
            sb.append(b.toChar())
        }
        assertTrue("Expected 101 Switching Protocols, got: $sb", sb.startsWith("HTTP/1.1 101"))
        return Triple(sock, out, inp)
    }

    private fun sendMaskedWsText(out: OutputStream, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        val mask = byteArrayOf(0x12, 0x34, 0x56, 0x78)
        out.write(0x81) // FIN + Text
        out.write(0x80 or payload.size)
        out.write(mask)
        for (i in payload.indices) {
            out.write((payload[i].toInt() xor mask[i and 3].toInt()) and 0xFF)
        }
        out.flush()
    }

    private fun readServerWsText(inp: InputStream): String {
        val b0 = inp.read()
        val b1 = inp.read()
        assertTrue("Expected text frame, got b0=$b0", (b0 and 0x0F) == 0x1)
        var len = b1 and 0x7F
        if (len == 126) {
            len = (inp.read() shl 8) or inp.read()
        }
        val data = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = inp.read(data, off, len - off)
            if (n < 0) break
            off += n
        }
        return data.toString(Charsets.UTF_8)
    }
}
