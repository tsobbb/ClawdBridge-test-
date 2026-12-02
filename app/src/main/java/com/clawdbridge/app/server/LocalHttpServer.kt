package com.clawdbridge.app.server

import android.util.Log
import com.clawdbridge.app.lyrics.LyricsCatalogResolver
import com.clawdbridge.app.state.MediaBridgeStateHolder
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Native concurrent HTTP + SSE server running on 127.0.0.1:44444.
 * Uses cached thread pool so long-lived SSE /events connections never block
 * /now-playing, /artwork, or /lyrics requests.
 */
object LocalHttpServer {

    private const val TAG = "LocalHttpServer"
    const val PORT = 44444
    const val HOST = "127.0.0.1"
    private const val MAX_CLIENT_THREADS = 24
    private const val MAX_HEADER_LINES = 128

    private val isRunningFlag = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var serverThread: Thread? = null
    private var clientExecutor: ExecutorService? = null
    private val workerCounter = AtomicInteger(0)

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val sseClientCounter = AtomicInteger(0)
    private val _activeSseClients = MutableStateFlow(0)
    val activeSseClients: StateFlow<Int> = _activeSseClients.asStateFlow()

    private fun logD(msg: String) {
        try { Log.d(TAG, msg) } catch (_: Throwable) {}
    }

    private fun logI(msg: String) {
        try { Log.i(TAG, msg) } catch (_: Throwable) {}
    }

    private fun logW(msg: String) {
        try { Log.w(TAG, msg) } catch (_: Throwable) {}
    }

    private fun logE(msg: String, t: Throwable? = null) {
        try { Log.e(TAG, msg, t) } catch (_: Throwable) {}
    }

    @Synchronized
    fun start() {
        startOnPort(PORT)
    }

    @Synchronized
    internal fun startOnPort(port: Int): Int {
        if (isRunningFlag.get()) {
            val activePort = serverSocket?.localPort ?: port
            logD("Server already running on $HOST:$activePort")
            return activePort
        }

        return try {
            val bindAddress = InetAddress.getByName(HOST)
            val boundSocket = ServerSocket(port, 50, bindAddress).apply {
                reuseAddress = true
            }
            serverSocket = boundSocket
            val threadFactory = ThreadFactory { runnable ->
                Thread(runnable, "ClawdBridgeHttpWorker-${workerCounter.incrementAndGet()}").apply {
                    isDaemon = true
                }
            }
            clientExecutor = ThreadPoolExecutor(
                2,
                MAX_CLIENT_THREADS,
                60L,
                TimeUnit.SECONDS,
                SynchronousQueue(),
                threadFactory
            )
            isRunningFlag.set(true)
            _isRunning.value = true
            _lastError.value = null

            serverThread = Thread({ runServerLoop() }, "ClawdBridgeHttpDaemon").apply {
                isDaemon = true
                start()
            }
            logI("Clawd Bridge HTTP/SSE daemon started on http://$HOST:${boundSocket.localPort}")
            boundSocket.localPort
        } catch (e: Exception) {
            logE("Failed to start HTTP server: ${e.message}", e)
            _lastError.value = e.message
            isRunningFlag.set(false)
            _isRunning.value = false
            -1
        }
    }

    @Synchronized
    fun stop() {
        isRunningFlag.set(false)
        _isRunning.value = false
        try {
            serverSocket?.close()
        } catch (ignored: Exception) {}
        serverSocket = null
        serverThread?.interrupt()
        serverThread = null
        clientExecutor?.shutdownNow()
        clientExecutor = null
        sseClientCounter.set(0)
        _activeSseClients.value = 0
        logI("Clawd Bridge HTTP/SSE daemon stopped")
    }

    private fun runServerLoop() {
        while (isRunningFlag.get()) {
            try {
                val clientSocket = serverSocket?.accept() ?: break
                val exec = clientExecutor
                if (exec != null && !exec.isShutdown) {
                    try {
                        exec.execute { handleClientConnection(clientSocket) }
                    } catch (_: RejectedExecutionException) {
                        sendServiceUnavailableAndClose(clientSocket)
                    }
                } else {
                    sendServiceUnavailableAndClose(clientSocket)
                }
            } catch (e: Exception) {
                if (!isRunningFlag.get()) {
                    break
                }
                logW("Exception in client accept loop: ${e.message}")
            }
        }
        _isRunning.value = false
    }

    private fun sendServiceUnavailableAndClose(socket: Socket) {
        try {
            socket.soTimeout = 1000
            val body = """{"error":"Service Unavailable"}""".toByteArray(Charsets.UTF_8)
            val header = StringBuilder()
                .append("HTTP/1.1 503 Service Unavailable\r\n")
                .append("Content-Type: application/json; charset=utf-8\r\n")
                .append("Content-Length: ").append(body.size).append("\r\n")
                .append("Connection: close\r\n")
                .append("Access-Control-Allow-Origin: *\r\n")
                .append("\r\n")
            socket.getOutputStream().apply {
                write(header.toString().toByteArray(Charsets.US_ASCII))
                write(body)
                flush()
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {}
        }
    }

    private const val SSE_PLAYING_SYNC_MS = 2000L
    private const val SSE_KEEPALIVE_MS = 15000L

    private fun handleClientConnection(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 3000
            val input = BufferedReader(InputStreamReader(socket.getInputStream()))
            val output = socket.getOutputStream()

            val requestLine = input.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = if (parts.isNotEmpty()) parts[0] else "GET"
            val rawPath = if (parts.size > 1) parts[1] else "/"
            val path = rawPath.substringBefore("?")
            val query = rawPath.substringAfter("?", "")

            var headerLines = 0
            var line: String? = input.readLine()
            while (!line.isNullOrEmpty() && headerLines < MAX_HEADER_LINES) {
                headerLines++
                line = input.readLine()
            }

            when {
                method.equals("OPTIONS", ignoreCase = true) -> sendOptionsResponse(output)
                path == "/now-playing" || path == "/" -> sendNowPlayingResponse(output)
                path == "/artwork" -> sendArtworkResponse(output)
                path == "/lyrics" -> sendLyricsResponse(output, query)
                path == "/events" -> handleSseStream(socket, output)
                else -> sendNotFoundResponse(output, path)
            }
        } catch (e: Exception) {
            logW("Error handling client request: ${e.message}")
        } finally {
            try {
                socket.close()
            } catch (ignored: Exception) {}
        }
    }

    private fun sendLyricsResponse(output: OutputStream, query: String) {
        val params = parseQueryParams(query)
        val snap = MediaBridgeStateHolder.getCurrentSnapshot()
        val artist = params["artist"].orEmpty().ifBlank { snap.artist }
        val title = params["title"].orEmpty().ifBlank { snap.title }
        val trackDurationMs = resolveEffectiveLyricsDurationMs(
            rawDurationParam = params["duration"],
            snapshot = snap,
            retainedTrack = MediaBridgeStateHolder.playerUiState.value,
            artist = artist,
            title = title
        )

        val result = LyricsCatalogResolver.resolveLyrics(
            rawArtist = artist,
            rawTitle = title,
            trackDurationMs = trackDurationMs
        )
        val bodyBytes = result.toJsonString().toByteArray(Charsets.UTF_8)

        val header = StringBuilder()
            .append("HTTP/1.1 200 OK\r\n")
            .append("Content-Type: application/json; charset=utf-8\r\n")
            .append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            .append("Connection: close\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("Access-Control-Allow-Methods: GET, OPTIONS\r\n")
            .append("Cache-Control: no-cache, no-store, must-revalidate\r\n")
            .append("\r\n")

        output.write(header.toString().toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    internal fun parseDurationParamMs(rawDuration: String?): Long {
        val parsed = rawDuration?.trim()?.toLongOrNull() ?: return 0L
        if (parsed <= 0L) return 0L
        // Nuance 3: values > 3600 are milliseconds; <= 3600 are seconds
        return if (parsed > 3600L) parsed else parsed * 1000L
    }

    private fun resolveEffectiveLyricsDurationMs(
        rawDurationParam: String?,
        snapshot: com.clawdbridge.app.model.NowPlayingData,
        retainedTrack: com.clawdbridge.app.model.NowPlayingData,
        artist: String,
        title: String
    ): Long {
        val explicitMs = parseDurationParamMs(rawDurationParam)
        if (explicitMs > 0L) return explicitMs
        if (snapshot.hasMedia &&
            snapshot.durationMs > 0L &&
            snapshot.artist.equals(artist, ignoreCase = true) &&
            snapshot.title.equals(title, ignoreCase = true)
        ) {
            return snapshot.durationMs
        }
        if (retainedTrack.hasMedia &&
            retainedTrack.durationMs > 0L &&
            retainedTrack.artist.equals(artist, ignoreCase = true) &&
            retainedTrack.title.equals(title, ignoreCase = true)
        ) {
            return retainedTrack.durationMs
        }
        return 0L
    }

    internal fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        query.split("&").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = tryDecodeUrl(pair.substring(0, idx))
                val value = tryDecodeUrl(pair.substring(idx + 1))
                result[key] = value
            }
        }
        return result
    }

    private fun tryDecodeUrl(s: String): String {
        return try {
            URLDecoder.decode(s, "UTF-8")
        } catch (_: Throwable) {
            s
        }
    }

    private fun sendNowPlayingResponse(output: OutputStream) {
        MediaBridgeStateHolder.recordHttpRequest()
        val data = MediaBridgeStateHolder.getCurrentSnapshot()
        val jsonPayload = data.toJsonString()
        val bodyBytes = jsonPayload.toByteArray(Charsets.UTF_8)

        val header = StringBuilder()
            .append("HTTP/1.1 200 OK\r\n")
            .append("Content-Type: application/json; charset=utf-8\r\n")
            .append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            .append("Connection: close\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("Access-Control-Allow-Methods: GET, OPTIONS\r\n")
            .append("Cache-Control: no-cache, no-store, must-revalidate\r\n")
            .append("\r\n")

        output.write(header.toString().toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    private fun sendArtworkResponse(output: OutputStream) {
        val bytes = MediaBridgeStateHolder.getCurrentArtworkBytes()
        if (bytes == null || bytes.isEmpty()) {
            val header = StringBuilder()
                .append("HTTP/1.1 204 No Content\r\n")
                .append("Connection: close\r\n")
                .append("Access-Control-Allow-Origin: *\r\n")
                .append("Cache-Control: no-cache, no-store, must-revalidate\r\n")
                .append("\r\n")
            output.write(header.toString().toByteArray(Charsets.US_ASCII))
            output.flush()
            return
        }

        val header = StringBuilder()
            .append("HTTP/1.1 200 OK\r\n")
            .append("Content-Type: image/jpeg\r\n")
            .append("Content-Length: ").append(bytes.size).append("\r\n")
            .append("Connection: close\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("Cache-Control: no-cache, no-store, must-revalidate\r\n")
            .append("\r\n")

        output.write(header.toString().toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun handleSseStream(socket: Socket, output: OutputStream) {
        val count = sseClientCounter.incrementAndGet()
        _activeSseClients.value = count
        val writeLock = Any()
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 0
            val header = StringBuilder()
                .append("HTTP/1.1 200 OK\r\n")
                .append("Content-Type: text/event-stream; charset=utf-8\r\n")
                .append("Cache-Control: no-cache, no-store, must-revalidate\r\n")
                .append("Connection: keep-alive\r\n")
                .append("Access-Control-Allow-Origin: *\r\n")
                .append("\r\n")
            synchronized(writeLock) {
                output.write(header.toString().toByteArray(Charsets.US_ASCII))
                output.flush()
            }

            // Immediately push current live state upon connection
            val initialJson = MediaBridgeStateHolder.getCurrentSnapshot().toJsonString()
            synchronized(writeLock) {
                writeSseEvent(output, "now_playing", initialJson)
            }

            runBlocking {
                val scope = this
                val collectorJob = launch(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        MediaBridgeStateHolder.stateEvents.collect { eventData ->
                            if (!isRunningFlag.get() || socket.isClosed) {
                                scope.cancel()
                                return@collect
                            }
                            val payload = if (eventData.hasMedia && eventData.isPlaying) {
                                MediaBridgeStateHolder.getCurrentSnapshot()
                            } else {
                                eventData
                            }
                            synchronized(writeLock) {
                                writeSseEvent(output, "now_playing", payload.toJsonString())
                            }
                        }
                    } catch (_: IOException) {
                        scope.cancel()
                    }
                }
                try {
                    var elapsedIdleMs = 0L
                    while (isRunningFlag.get() && !socket.isClosed) {
                        delay(SSE_PLAYING_SYNC_MS)
                        if (!isRunningFlag.get() || socket.isClosed) break
                        val snapshot = MediaBridgeStateHolder.getCurrentSnapshot()
                        if (snapshot.hasMedia && snapshot.isPlaying) {
                            elapsedIdleMs = 0L
                            synchronized(writeLock) {
                                writeSseEvent(output, "now_playing", snapshot.toJsonString())
                            }
                        } else {
                            elapsedIdleMs += SSE_PLAYING_SYNC_MS
                            if (elapsedIdleMs >= SSE_KEEPALIVE_MS) {
                                elapsedIdleMs = 0L
                                synchronized(writeLock) {
                                    output.write(": keepalive\n\n".toByteArray(Charsets.UTF_8))
                                    output.flush()
                                }
                            }
                        }
                    }
                } finally {
                    collectorJob.cancel()
                }
            }
        } catch (_: Exception) {
            // Client disconnected normally
        } finally {
            _activeSseClients.value = sseClientCounter.decrementAndGet().coerceAtLeast(0)
        }
    }

    internal fun formatSseFrame(eventName: String, jsonData: String): String {
        return "event: $eventName\ndata: $jsonData\n\n"
    }

    private fun writeSseEvent(output: OutputStream, eventName: String, jsonData: String) {
        val frame = formatSseFrame(eventName, jsonData)
        output.write(frame.toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private fun sendOptionsResponse(output: OutputStream) {
        val header = StringBuilder()
            .append("HTTP/1.1 204 No Content\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("Access-Control-Allow-Methods: GET, OPTIONS\r\n")
            .append("Access-Control-Allow-Headers: *\r\n")
            .append("Connection: close\r\n")
            .append("\r\n")
        output.write(header.toString().toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    private fun sendNotFoundResponse(output: OutputStream, path: String) {
        val safePath = path.replace("\\", "\\\\").replace("\"", "\\\"")
        val message = """{"error":"Not Found","path":"$safePath"}"""
        val bodyBytes = message.toByteArray(Charsets.UTF_8)
        val header = StringBuilder()
            .append("HTTP/1.1 404 Not Found\r\n")
            .append("Content-Type: application/json; charset=utf-8\r\n")
            .append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            .append("Connection: close\r\n")
            .append("Access-Control-Allow-Origin: *\r\n")
            .append("\r\n")
        output.write(header.toString().toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }
}
