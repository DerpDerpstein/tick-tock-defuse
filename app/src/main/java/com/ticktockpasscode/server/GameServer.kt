package com.ticktockpasscode.server

import android.content.Context
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.time.Duration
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
 * Modern non-blocking HTTP + WebSocket server built on Ktor CIO.
 *
 * Key reliability improvements over legacy NanoHTTPD:
 * - True non-blocking Kotlin coroutine I/O with proper idle timeouts so Chrome's
 *   speculative preconnect sockets never stall server threads.
 * - Independent per-client buffered send channels with 5s write timeouts so one
 *   sleeping or disconnected phone can NEVER block broadcasts to other phones.
 * - Protocol-level WebSocket ping/pong heartbeats (10s ping, 25s timeout) plus
 *   app-level PING/PONG support.
 * - Lightweight async TLS bridge on port 8444 forwarding cleanly to localhost:8080
 *   so optional HTTPS Auto-Mic shares the exact same Ktor CIO engine.
 */
class GameServer(
    private val context: Context,
    private val httpPort: Int = 8080,
    private val httpsPort: Int = 8444,
    private val listener: GameServerListener
) {
    private val controllerHtmlBytes: ByteArray =
        context.assets.open("web/index.html").use { it.readBytes() }

    private val htmlContentType = ContentType.Text.Html.withParameter("charset", "utf-8")

    private val connections = ConcurrentHashMap<String, Channel<String>>()
    private val running = AtomicBoolean(false)
    private var serverScope: CoroutineScope? = null
    private var engine: ApplicationEngine? = null
    private var tlsServerSocket: SSLServerSocket? = null
    private var tlsAcceptJob: Job? = null

    val isRunning: Boolean
        get() = running.get()

    val connectedSocketCount: Int
        get() = connections.size

    fun startServer() {
        if (running.get()) return
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serverScope = scope

        var startedEngine: ApplicationEngine? = null
        var lastError: Throwable? = null
        for (attempt in 1..4) {
            try {
                val eng = embeddedServer(
                    factory = CIO,
                    port = httpPort,
                    host = "0.0.0.0",
                    configure = {
                        connectionIdleTimeoutSeconds = 15
                        reuseAddress = true
                    }
                ) {
                    install(WebSockets) {
                        pingPeriod = Duration.ofSeconds(10)
                        timeout = Duration.ofSeconds(25)
                        maxFrameSize = Long.MAX_VALUE
                        masking = false
                    }

                    routing {
                        get("/favicon.ico") {
                            call.respond(HttpStatusCode.NoContent)
                        }
                        get("/health") {
                            call.response.header(HttpHeaders.CacheControl, "no-store")
                            call.respondText(
                                """{"status":"ok","clients":${connections.size}}""",
                                ContentType.Application.Json
                            )
                        }
                        webSocket("/ws") {
                            val clientId = UUID.randomUUID().toString().substring(0, 8)
                            val outgoing = Channel<String>(
                                capacity = 32,
                                onBufferOverflow = BufferOverflow.DROP_OLDEST
                            )
                            connections[clientId] = outgoing

                            val writerJob = launch {
                                try {
                                    for (msg in outgoing) {
                                        withTimeout(5000L) {
                                            send(Frame.Text(msg))
                                        }
                                    }
                                } catch (_: Throwable) {
                                    try {
                                        close(CloseReason(CloseReason.Codes.GOING_AWAY, "Write stalled"))
                                    } catch (_: Throwable) {
                                    }
                                }
                            }

                            try {
                                listener.onClientConnected(clientId)
                                for (frame in incoming) {
                                    if (frame is Frame.Text) {
                                        val payloadStr = frame.readText()
                                        try {
                                            val json = JSONObject(payloadStr)
                                            val type = json.optString("type", "")
                                            if (type == "PING") {
                                                outgoing.trySend("""{"type":"PONG"}""")
                                            } else if (type.isNotBlank()) {
                                                listener.onClientMessage(clientId, type, json)
                                            }
                                        } catch (_: Throwable) {
                                            // Ignore malformed JSON payloads
                                        }
                                    }
                                }
                            } catch (_: Throwable) {
                                // Client disconnected or timed out
                            } finally {
                                connections.remove(clientId)
                                outgoing.close()
                                writerJob.cancel()
                                listener.onClientDisconnected(clientId)
                            }
                        }
                        get("/") {
                            call.response.header(HttpHeaders.CacheControl, "no-store, no-cache, must-revalidate")
                            call.response.header(HttpHeaders.Pragma, "no-cache")
                            call.respondBytes(controllerHtmlBytes, htmlContentType)
                        }
                        get("/{...}") {
                            call.response.header(HttpHeaders.CacheControl, "no-store, no-cache, must-revalidate")
                            call.response.header(HttpHeaders.Pragma, "no-cache")
                            call.respondBytes(controllerHtmlBytes, htmlContentType)
                        }
                    }
                }
                eng.start(wait = false)
                startedEngine = eng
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

        if (startedEngine == null) {
            scope.cancel()
            serverScope = null
            lastError?.let { throw it }
            return
        }

        engine = startedEngine
        running.set(true)
        startTlsBridge(scope)
    }

    private fun startTlsBridge(scope: CoroutineScope) {
        tlsAcceptJob = scope.launch {
            try {
                val keyStore = KeyStore.getInstance("PKCS12")
                context.assets.open("server.p12").use { stream ->
                    keyStore.load(stream, "ticktock".toCharArray())
                }
                val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                kmf.init(keyStore, "ticktock".toCharArray())
                val sslContext = SSLContext.getInstance("TLS")
                sslContext.init(kmf.keyManagers, null, null)

                val serverSock = (sslContext.serverSocketFactory.createServerSocket() as SSLServerSocket).apply {
                    reuseAddress = true
                    bind(InetSocketAddress("0.0.0.0", httpsPort), 64)
                }
                tlsServerSocket = serverSock

                while (isActive && running.get()) {
                    val clientSock = try {
                        serverSock.accept() as SSLSocket
                    } catch (_: Throwable) {
                        break
                    }
                    launch {
                        handleTlsTunnel(clientSock)
                    }
                }
            } catch (_: Throwable) {
                // HTTPS Auto-Mic bridge is optional; HTTP port 8080 continues uninterrupted
            }
        }
    }

    private suspend fun handleTlsTunnel(clientSock: SSLSocket) {
        var backendSock: Socket? = null
        try {
            clientSock.tcpNoDelay = true
            clientSock.soTimeout = 10_000
            clientSock.startHandshake()
            clientSock.soTimeout = 0

            backendSock = Socket().apply {
                tcpNoDelay = true
                connect(InetSocketAddress("127.0.0.1", httpPort), 3000)
            }

            val scope = serverScope ?: return
            val cIn = clientSock.inputStream
            val cOut = clientSock.outputStream
            val bIn = backendSock.inputStream
            val bOut = backendSock.outputStream

            val up = scope.launch {
                pipeStream(cIn, bOut)
                try { backendSock.shutdownOutput() } catch (_: Throwable) {}
            }
            val down = scope.launch {
                pipeStream(bIn, cOut)
                try { clientSock.close() } catch (_: Throwable) {}
            }
            up.join()
            down.join()
        } catch (_: Throwable) {
        } finally {
            try { clientSock.close() } catch (_: Throwable) {}
            try { backendSock?.close() } catch (_: Throwable) {}
        }
    }

    private fun pipeStream(input: InputStream, output: OutputStream) {
        val buf = ByteArray(8192)
        try {
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: Throwable) {
        }
    }

    fun stopServer() {
        running.set(false)
        try { tlsServerSocket?.close() } catch (_: Throwable) {}
        tlsServerSocket = null
        tlsAcceptJob?.cancel()
        tlsAcceptJob = null

        for (ch in connections.values) {
            ch.close()
        }
        connections.clear()

        try {
            engine?.stop(gracePeriodMillis = 200L, timeoutMillis = 600L)
        } catch (_: Throwable) {
        }
        engine = null
        serverScope?.cancel()
        serverScope = null
    }

    fun broadcast(message: JSONObject) {
        val text = message.toString()
        for (ch in connections.values) {
            ch.trySend(text)
        }
    }

    fun sendTo(clientId: String, message: JSONObject) {
        connections[clientId]?.trySend(message.toString())
    }
}
