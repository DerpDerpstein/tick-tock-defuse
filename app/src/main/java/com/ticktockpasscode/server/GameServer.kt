package com.ticktockpasscode.server

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.net.ssl.KeyManagerFactory

interface GameServerListener {
    fun onClientConnected(clientId: String)
    fun onClientDisconnected(clientId: String)
    fun onClientMessage(clientId: String, type: String, payload: JSONObject)
}

/**
 * Embedded HTTP/HTTPS + WebSocket server using NanoWSD.
 * Serves the zero-install phone web controller and maintains
 * real-time low-latency WebSocket connections with up to 6 phones.
 */
class GameServer(
    private val context: Context,
    port: Int = 8080,
    private val useHttps: Boolean = false,
    private val listener: GameServerListener
) : NanoWSD(port) {

    private val controllerHtmlBytes: ByteArray =
        context.assets.open("web/index.html").use { it.readBytes() }

    private val sockets = ConcurrentHashMap<String, ClientSocket>()
    private val sendExecutor = Executors.newSingleThreadExecutor()

    override fun useGzipWhenAccepted(r: Response?): Boolean = false

    override fun serveHttp(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        val response = when {
            uri == "/favicon.ico" -> {
                newFixedLengthResponse(Response.Status.NO_CONTENT, "image/x-icon", "")
            }
            uri == "/health" -> {
                newFixedLengthResponse(Response.Status.OK, "application/json", """{"status":"ok"}""")
            }
            else -> {
                newFixedLengthResponse(
                    Response.Status.OK,
                    "text/html; charset=utf-8",
                    ByteArrayInputStream(controllerHtmlBytes),
                    controllerHtmlBytes.size.toLong()
                ).apply {
                    addHeader("Cache-Control", "no-store, no-cache, must-revalidate")
                    addHeader("Pragma", "no-cache")
                }
            }
        }
        // Serve exact fixed-length uncompressed bytes and close cleanly (avoids NanoHTTPD 2.3.1 GZIP/keep-alive aborts in Chrome)
        response.setGzipEncoding(false)
        response.setChunkedTransfer(false)
        response.setKeepAlive(false)
        return response
    }

    override fun openWebSocket(handshake: IHTTPSession): WebSocket {
        val clientId = UUID.randomUUID().toString().substring(0, 8)
        return ClientSocket(handshake, clientId)
    }

    fun startServer() {
        if (useHttps) {
            val keyStore = KeyStore.getInstance("PKCS12")
            context.assets.open("server.p12").use { stream ->
                keyStore.load(stream, "ticktock".toCharArray())
            }
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            kmf.init(keyStore, "ticktock".toCharArray())
            makeSecure(NanoHTTPD.makeSSLSocketFactory(keyStore, kmf), null)
        } else {
            setServerSocketFactory {
                java.net.ServerSocket().apply {
                    reuseAddress = true
                }
            }
        }
        // Timeout = 0 keeps WebSocket connections alive without 5-second read timeouts.
        // Retry briefly in case the OS is still releasing the port after an app update/restart.
        var lastError: Throwable? = null
        for (attempt in 1..4) {
            try {
                start(0, false)
                return
            } catch (t: Throwable) {
                lastError = t
                try {
                    Thread.sleep(250L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
        lastError?.let { throw it }
    }

    fun stopServer() {
        for (socket in sockets.values) {
            try {
                socket.close(WebSocketFrame.CloseCode.GoingAway, "Server stopping", false)
            } catch (_: Throwable) {
            }
        }
        sockets.clear()
        sendExecutor.shutdownNow()
        stop()
    }

    fun broadcast(message: JSONObject) {
        val text = message.toString()
        sendExecutor.execute {
            for ((id, socket) in sockets.entries) {
                try {
                    if (socket.isOpen) {
                        socket.send(text)
                    }
                } catch (_: Throwable) {
                    sockets.remove(id)
                }
            }
        }
    }

    fun sendTo(clientId: String, message: JSONObject) {
        val text = message.toString()
        sendExecutor.execute {
            val socket = sockets[clientId] ?: return@execute
            try {
                if (socket.isOpen) {
                    socket.send(text)
                }
            } catch (_: Throwable) {
                sockets.remove(clientId)
            }
        }
    }

    private inner class ClientSocket(
        handshake: IHTTPSession,
        private val clientId: String
    ) : WebSocket(handshake) {

        override fun onOpen() {
            sockets[clientId] = this
            listener.onClientConnected(clientId)
        }

        override fun onClose(
            code: WebSocketFrame.CloseCode?,
            reason: String?,
            initiatedByRemote: Boolean
        ) {
            sockets.remove(clientId)
            listener.onClientDisconnected(clientId)
        }

        override fun onMessage(message: WebSocketFrame?) {
            val payloadStr = message?.textPayload ?: return
            try {
                val json = JSONObject(payloadStr)
                val type = json.optString("type", "")
                if (type == "PING") {
                    sendTo(clientId, JSONObject().put("type", "PONG"))
                    return
                }
                if (type.isNotBlank()) {
                    listener.onClientMessage(clientId, type, json)
                }
            } catch (_: Throwable) {
                // Ignore malformed payloads
            }
        }

        override fun onPong(pong: WebSocketFrame?) {
            // Keep-alive acknowledged
        }

        override fun onException(exception: IOException?) {
            sockets.remove(clientId)
            listener.onClientDisconnected(clientId)
        }
    }
}
