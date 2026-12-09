package com.ticktockpasscode.server

import android.content.Context
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

interface GameServerListener {
    fun onClientConnected(clientId: String)
    fun onClientDisconnected(clientId: String)
    fun onClientMessage(clientId: String, type: String, payload: JSONObject)
}

/**
 * Zero-dependency pure-Kotlin HTTP/1.1 + RFC 6455 WebSocket server.
 *
 * Designed specifically for Chromecast with Google TV reliability:
 * - Zero external server libraries (immune to R8 stripping / NanoHTTPD / Ktor crashes).
 * - Strict 10s HTTP idle timeouts so Chrome's speculative preconnect sockets close cleanly.
 * - Independent per-client async outgoing channels so a stalled or sleeping phone can
 *   NEVER block broadcasts or PONGs to other connected phones.
 * - Protocol-level 10s WebSocket PING heartbeats + 30s read timeout to reap zombie sockets.
 * - Optional HTTPS/WSS on port 8444 using the exact same handler for hands-free Auto-Mic.
 */
class GameServer(
    private val controllerHtmlBytes: ByteArray,
    private val httpPort: Int = 8080,
    private val httpsPort: Int = 8444,
    private val sslKeystoreProvider: (() -> InputStream)? = null,
    private val listener: GameServerListener
) {
    constructor(
        context: Context,
        httpPort: Int = 8080,
        httpsPort: Int = 8444,
        listener: GameServerListener
    ) : this(
        controllerHtmlBytes = context.assets.open("web/index.html").use { it.readBytes() },
        httpPort = httpPort,
        httpsPort = httpsPort,
        sslKeystoreProvider = { context.assets.open("server.p12") },
        listener = listener
    )

    private data class WsFrameOut(val opcode: Int, val payload: ByteArray)

    private val connections = ConcurrentHashMap<String, Channel<WsFrameOut>>()
    private val running = AtomicBoolean(false)
    private var serverScope: CoroutineScope? = null
    private var httpServerSocket: ServerSocket? = null
    private var httpsServerSocket: SSLServerSocket? = null

    val isRunning: Boolean
        get() = running.get()

    val actualHttpPort: Int
        get() = httpServerSocket?.localPort ?: httpPort

    fun startServer() {
        if (!running.compareAndSet(false, true)) return

        val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
        serverScope = scope

        var boundSocket: ServerSocket? = null
        var lastError: Throwable? = null
        for (attempt in 1..4) {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("0.0.0.0", httpPort), 128)
                boundSocket = ss
                break
            } catch (t: Throwable) {
                lastError = t
                try {
                    Thread.sleep(250L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }

        if (boundSocket == null) {
            running.set(false)
            scope.cancel()
            serverScope = null
            lastError?.let { throw it }
            return
        }

        httpServerSocket = boundSocket

        // HTTP + WS accept loop
        scope.launch {
            while (isActive && running.get()) {
                val clientSock = try {
                    boundSocket.accept()
                } catch (_: Throwable) {
                    break
                }
                launch {
                    handleClientSocket(clientSock, isTls = false)
                }
            }
        }

        // Optional HTTPS + WSS accept loop on port 8444
        if (httpsPort > 0 && sslKeystoreProvider != null) {
            scope.launch {
                startHttpsListener(scope)
            }
        }
    }

    private fun startHttpsListener(scope: CoroutineScope) {
        try {
            val provider = sslKeystoreProvider ?: return
            val keyStore = KeyStore.getInstance("PKCS12")
            provider().use { stream ->
                keyStore.load(stream, "ticktock".toCharArray())
            }
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            kmf.init(keyStore, "ticktock".toCharArray())
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(kmf.keyManagers, null, null)

            val ss = (sslContext.serverSocketFactory.createServerSocket() as SSLServerSocket).apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", httpsPort), 64)
            }
            httpsServerSocket = ss

            while (scope.isActive && running.get()) {
                val clientSock = try {
                    ss.accept() as SSLSocket
                } catch (_: Throwable) {
                    break
                }
                scope.launch {
                    handleClientSocket(clientSock, isTls = true)
                }
            }
        } catch (_: Throwable) {
            // Optional HTTPS listener failure never impacts primary HTTP port 8080
        }
    }

    fun stopServer() {
        running.set(false)
        try { httpServerSocket?.close() } catch (_: Throwable) {}
        httpServerSocket = null
        try { httpsServerSocket?.close() } catch (_: Throwable) {}
        httpsServerSocket = null

        for (ch in connections.values) {
            ch.close()
        }
        connections.clear()

        serverScope?.cancel()
        serverScope = null
    }

    fun broadcast(message: JSONObject) {
        broadcastText(message.toString())
    }

    fun broadcastText(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val frame = WsFrameOut(OPCODE_TEXT, bytes)
        for (ch in connections.values) {
            ch.trySend(frame)
        }
    }

    fun sendTo(clientId: String, message: JSONObject) {
        val bytes = message.toString().toByteArray(Charsets.UTF_8)
        connections[clientId]?.trySend(WsFrameOut(OPCODE_TEXT, bytes))
    }

    private suspend fun handleClientSocket(socket: Socket, isTls: Boolean) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = HTTP_IDLE_TIMEOUT_MS
            if (isTls && socket is SSLSocket) {
                socket.startHandshake()
            }

            val input = BufferedInputStream(socket.inputStream, 8192)
            val output = BufferedOutputStream(socket.outputStream, 16384)

            // Serve up to 16 pipelined/keep-alive HTTP requests or upgrade to WebSocket
            for (reqIndex in 0 until 16) {
                val req = readHttpRequest(input) ?: break

                val upgradeHeader = req.headers["upgrade"]?.lowercase()
                val wsKey = req.headers["sec-websocket-key"]
                if (upgradeHeader == "websocket" && !wsKey.isNullOrBlank()) {
                    val acceptKey = computeWebSocketAccept(wsKey.trim())
                    val handshake = buildString {
                        append("HTTP/1.1 101 Switching Protocols\r\n")
                        append("Upgrade: websocket\r\n")
                        append("Connection: Upgrade\r\n")
                        append("Sec-WebSocket-Accept: ").append(acceptKey).append("\r\n")
                        append("\r\n")
                    }
                    output.write(handshake.toByteArray(Charsets.US_ASCII))
                    output.flush()

                    handleWebSocketSession(socket, input, output)
                    return
                }

                val clientWantsClose = req.headers["connection"]?.lowercase()?.contains("close") == true ||
                    req.httpVersion == "HTTP/1.0"
                val keepAlive = !clientWantsClose

                val path = req.path.substringBefore('?')
                when (path) {
                    "/favicon.ico" -> {
                        writeHttpResponse(
                            output = output,
                            statusLine = "204 No Content",
                            contentType = "image/x-icon",
                            body = EMPTY_BYTES,
                            keepAlive = keepAlive
                        )
                    }
                    "/health" -> {
                        val healthBytes = """{"status":"ok","clients":${connections.size}}""".toByteArray(Charsets.UTF_8)
                        writeHttpResponse(
                            output = output,
                            statusLine = "200 OK",
                            contentType = "application/json; charset=utf-8",
                            body = healthBytes,
                            keepAlive = keepAlive
                        )
                    }
                    else -> {
                        writeHttpResponse(
                            output = output,
                            statusLine = "200 OK",
                            contentType = "text/html; charset=utf-8",
                            body = controllerHtmlBytes,
                            keepAlive = keepAlive,
                            noCache = true
                        )
                    }
                }

                if (!keepAlive) break
            }
        } catch (_: SocketTimeoutException) {
            // Normal idle timeout on speculative Chrome sockets
        } catch (_: Throwable) {
        } finally {
            try { socket.close() } catch (_: Throwable) {}
        }
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val httpVersion: String,
        val headers: Map<String, String>
    )

    private fun readHttpRequest(input: BufferedInputStream): HttpRequest? {
        val requestLine = readAsciiLine(input) ?: return null
        if (requestLine.isEmpty()) return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val method = parts[0]
        val path = parts[1]
        val version = if (parts.size >= 3) parts[2] else "HTTP/1.1"

        val headers = HashMap<String, String>()
        var headerCount = 0
        while (headerCount < 64) {
            val line = readAsciiLine(input) ?: return null
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                val name = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                headers[name] = value
            }
            headerCount++
        }

        // Discard any small request body if Content-Length > 0
        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 65536) ?: 0
        var remaining = contentLength
        while (remaining > 0) {
            val skipped = input.skip(remaining.toLong()).toInt()
            if (skipped <= 0) {
                if (input.read() < 0) break
                remaining--
            } else {
                remaining -= skipped
            }
        }

        return HttpRequest(method, path, version, headers)
    }

    private fun readAsciiLine(input: InputStream): String? {
        val sb = StringBuilder(128)
        var gotAny = false
        while (sb.length < 4096) {
            val b = input.read()
            if (b == -1) return if (gotAny) sb.toString() else null
            gotAny = true
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun writeHttpResponse(
        output: OutputStream,
        statusLine: String,
        contentType: String,
        body: ByteArray,
        keepAlive: Boolean,
        noCache: Boolean = false
    ) {
        val header = buildString {
            append("HTTP/1.1 ").append(statusLine).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            if (noCache) {
                append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                append("Pragma: no-cache\r\n")
            }
            if (keepAlive) {
                append("Connection: keep-alive\r\n")
                append("Keep-Alive: timeout=10, max=16\r\n")
            } else {
                append("Connection: close\r\n")
            }
            append("\r\n")
        }
        output.write(header.toByteArray(Charsets.US_ASCII))
        if (body.isNotEmpty()) {
            output.write(body)
        }
        output.flush()
    }

    private suspend fun handleWebSocketSession(
        socket: Socket,
        input: BufferedInputStream,
        output: BufferedOutputStream
    ) {
        val scope = serverScope ?: return
        val clientId = UUID.randomUUID().toString().substring(0, 8)
        val outgoing = Channel<WsFrameOut>(
            capacity = 48,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        connections[clientId] = outgoing

        // 30s read timeout; server sends Ping every 10s so healthy clients always stay active
        socket.soTimeout = WS_READ_TIMEOUT_MS

        val writerJob = scope.launch {
            try {
                for (frame in outgoing) {
                    writeWsFrame(output, frame.opcode, frame.payload)
                }
            } catch (_: Throwable) {
                try { socket.close() } catch (_: Throwable) {}
            }
        }

        val pingJob = scope.launch {
            while (isActive && running.get()) {
                delay(WS_PING_INTERVAL_MS)
                outgoing.trySend(WsFrameOut(OPCODE_PING, EMPTY_BYTES))
            }
        }

        try {
            listener.onClientConnected(clientId)

            val fragmentBuffer = ByteArrayOutputStream()
            var fragmentedOpcode = -1

            while (running.get() && !socket.isClosed) {
                val frame = readWsFrame(input) ?: break
                when (frame.opcode) {
                    OPCODE_CONTINUATION -> {
                        if (fragmentedOpcode == OPCODE_TEXT && fragmentBuffer.size() + frame.payload.size <= MAX_WS_PAYLOAD) {
                            fragmentBuffer.write(frame.payload)
                            if (frame.fin) {
                                val fullText = fragmentBuffer.toByteArray().toString(Charsets.UTF_8)
                                fragmentBuffer.reset()
                                fragmentedOpcode = -1
                                dispatchWsText(clientId, outgoing, fullText)
                            }
                        }
                    }
                    OPCODE_TEXT -> {
                        if (frame.fin) {
                            dispatchWsText(clientId, outgoing, frame.payload.toString(Charsets.UTF_8))
                        } else {
                            fragmentBuffer.reset()
                            fragmentBuffer.write(frame.payload)
                            fragmentedOpcode = OPCODE_TEXT
                        }
                    }
                    OPCODE_PING -> {
                        outgoing.trySend(WsFrameOut(OPCODE_PONG, frame.payload))
                    }
                    OPCODE_PONG -> {
                        // Keepalive acknowledged
                    }
                    OPCODE_CLOSE -> {
                        outgoing.trySend(WsFrameOut(OPCODE_CLOSE, EMPTY_BYTES))
                        break
                    }
                }
            }
        } catch (_: Throwable) {
            // Normal disconnect or 30s dead-socket timeout
        } finally {
            connections.remove(clientId)
            pingJob.cancel()
            outgoing.close()
            writerJob.cancel()
            try { socket.close() } catch (_: Throwable) {}
            listener.onClientDisconnected(clientId)
        }
    }

    private fun dispatchWsText(clientId: String, outgoing: Channel<WsFrameOut>, text: String) {
        if (text.contains("\"PING\"")) {
            val compact = text.replace(" ", "").replace("\t", "").replace("\r", "").replace("\n", "")
            if (compact == """{"type":"PING"}""") {
                outgoing.trySend(WsFrameOut(OPCODE_TEXT, PONG_JSON_BYTES))
                return
            }
        }
        try {
            val json = JSONObject(text)
            val type = json.optString("type", "")
            if (type == "PING") {
                outgoing.trySend(WsFrameOut(OPCODE_TEXT, PONG_JSON_BYTES))
            } else if (type.isNotBlank()) {
                listener.onClientMessage(clientId, type, json)
            }
        } catch (_: Throwable) {
            // Ignore malformed JSON
        }
    }

    private data class WsFrameIn(val fin: Boolean, val opcode: Int, val payload: ByteArray)

    private fun readWsFrame(input: InputStream): WsFrameIn? {
        val b0 = input.read()
        if (b0 == -1) return null
        val b1 = input.read()
        if (b1 == -1) return null

        val fin = (b0 and 0x80) != 0
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var payloadLen = (b1 and 0x7F).toLong()

        if (payloadLen == 126L) {
            val hi = readByteOrEof(input)
            val lo = readByteOrEof(input)
            payloadLen = ((hi shl 8) or lo).toLong()
        } else if (payloadLen == 127L) {
            var len = 0L
            for (i in 0 until 8) {
                len = (len shl 8) or readByteOrEof(input).toLong()
            }
            payloadLen = len
        }

        if (payloadLen < 0L || payloadLen > MAX_WS_PAYLOAD) {
            throw IllegalStateException("WebSocket frame too large: $payloadLen")
        }

        val maskKey = if (masked) {
            byteArrayOf(
                readByteOrEof(input).toByte(),
                readByteOrEof(input).toByte(),
                readByteOrEof(input).toByte(),
                readByteOrEof(input).toByte()
            )
        } else null

        val payload = ByteArray(payloadLen.toInt())
        readFully(input, payload)

        if (maskKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i and 3].toInt()).toByte()
            }
        }

        return WsFrameIn(fin = fin, opcode = opcode, payload = payload)
    }

    private fun readByteOrEof(input: InputStream): Int {
        val b = input.read()
        if (b == -1) throw EOFException("Unexpected EOF in WebSocket frame")
        return b
    }

    private fun readFully(input: InputStream, buf: ByteArray) {
        var offset = 0
        while (offset < buf.size) {
            val n = input.read(buf, offset, buf.size - offset)
            if (n < 0) throw EOFException("Unexpected EOF reading payload")
            offset += n
        }
    }

    private fun writeWsFrame(output: OutputStream, opcode: Int, payload: ByteArray) {
        val len = payload.size
        output.write(0x80 or (opcode and 0x0F))
        when {
            len <= 125 -> output.write(len)
            len <= 65535 -> {
                output.write(126)
                output.write((len ushr 8) and 0xFF)
                output.write(len and 0xFF)
            }
            else -> {
                output.write(127)
                val lenLong = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    output.write(((lenLong ushr shift) and 0xFFL).toInt())
                }
            }
        }
        if (len > 0) {
            output.write(payload)
        }
        output.flush()
    }

    private fun computeWebSocketAccept(key: String): String {
        val sha1 = MessageDigest.getInstance("SHA-1")
        val digest = sha1.digest((key + WS_MAGIC_GUID).toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(digest)
    }

    companion object {
        private const val WS_MAGIC_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val HTTP_IDLE_TIMEOUT_MS = 10_000
        private const val WS_READ_TIMEOUT_MS = 30_000
        private const val WS_PING_INTERVAL_MS = 10_000L
        private const val MAX_WS_PAYLOAD = 65_536

        private const val OPCODE_CONTINUATION = 0x0
        private const val OPCODE_TEXT = 0x1
        private const val OPCODE_CLOSE = 0x8
        private const val OPCODE_PING = 0x9
        private const val OPCODE_PONG = 0xA

        private val EMPTY_BYTES = ByteArray(0)
        private val PONG_JSON_BYTES = """{"type":"PONG"}""".toByteArray(Charsets.UTF_8)
    }
}
