package com.venomcoeg.dsignal.data

import com.venomcoeg.dsignal.model.SpeedTestPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

/**
 * Multi-connection speed test against the public Cloudflare speed endpoints.
 *
 * The whole test runs on [Dispatchers.IO] with four parallel connections per phase:
 *  - PING: median TCP connect latency to the speed endpoint (warm-up discarded)
 *  - DOWNLOAD: 1.5 s warm-up discarded, then 6.5 s active window
 *  - UPLOAD: 1.5 s warm-up discarded, then 6.5 s active window
 *
 * Bytes are counted with an [AtomicLong], sampled every ~150 ms and smoothed with an
 * Exponential Moving Average (EMA) for a jitter-free gauge. The final result uses the
 * exact bytes / active-window duration so it stays accurate even at 100 Mbps+.
 */
object SpeedTestRunner {

    data class Result(
        val downloadMbps: Double,
        val uploadMbps: Double,
        val pingMs: Double?,
    )

    /** Live snapshot pushed to the UI while the test is running. */
    data class Progress(
        val phase: SpeedTestPhase,
        val progress: Float,
        val currentMbps: Double,
        val pingMs: Double? = null,
        val downloadMbps: Double? = null,
        val uploadMbps: Double? = null,
    )

    private const val DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes=%d"
    private const val UPLOAD_URL = "https://speed.cloudflare.com/__up"
    private const val PING_HOST = "speed.cloudflare.com"
    private const val PING_PORT = 443

    private const val CONNECTIONS = 4
    private const val BUFFER_SIZE = 64 * 1024

    /** Each download request asks for 25 MB; workers reconnect if it completes early. */
    private const val DOWNLOAD_CHUNK_BYTES = 25_000_000L
    /** Each upload worker streams a 10 MB body and reconnects if it finishes early. */
    private const val UPLOAD_PAYLOAD_BYTES = 10_000_000L

    private const val WARMUP_MS = 1_500L
    private const val MEASURE_MS = 6_500L
    private const val SAMPLE_INTERVAL_MS = 150L
    private const val EMA_ALPHA = 0.35

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val PING_SAMPLES = 5
    private const val PING_TIMEOUT_MS = 2_000

    // Overall progress bands (0..1): ping 0-8%, download 8-54%, upload 54-100%.
    private const val PING_END = 0.08f
    private const val DOWNLOAD_END = 0.54f

    suspend fun run(onProgress: (Progress) -> Unit): Result = withContext(Dispatchers.IO) {
        onProgress(Progress(SpeedTestPhase.PING, 0f, 0.0))

        val pingMs = measurePing { completed, total ->
            onProgress(
                Progress(
                    phase = SpeedTestPhase.PING,
                    progress = PING_END * (completed / total.toFloat()),
                    currentMbps = 0.0,
                ),
            )
        }
        currentCoroutineContext().ensureActive()
        onProgress(Progress(SpeedTestPhase.PING, PING_END, 0.0, pingMs = pingMs))

        val downloadMbps = measurePhase(
            phase = SpeedTestPhase.DOWNLOAD,
            worker = ::downloadWorker,
            onSample = { fraction, ema ->
                onProgress(
                    Progress(
                        phase = SpeedTestPhase.DOWNLOAD,
                        progress = PING_END + (DOWNLOAD_END - PING_END) * fraction,
                        currentMbps = ema,
                        pingMs = pingMs,
                    ),
                )
            },
        )
        currentCoroutineContext().ensureActive()
        onProgress(
            Progress(
                phase = SpeedTestPhase.DOWNLOAD,
                progress = DOWNLOAD_END,
                currentMbps = downloadMbps,
                pingMs = pingMs,
                downloadMbps = downloadMbps,
            ),
        )

        val uploadMbps = measurePhase(
            phase = SpeedTestPhase.UPLOAD,
            worker = ::uploadWorker,
            onSample = { fraction, ema ->
                onProgress(
                    Progress(
                        phase = SpeedTestPhase.UPLOAD,
                        progress = DOWNLOAD_END + (1f - DOWNLOAD_END) * fraction,
                        currentMbps = ema,
                        pingMs = pingMs,
                        downloadMbps = downloadMbps,
                    ),
                )
            },
        )
        onProgress(
            Progress(
                phase = SpeedTestPhase.UPLOAD,
                progress = 1f,
                currentMbps = uploadMbps,
                pingMs = pingMs,
                downloadMbps = downloadMbps,
                uploadMbps = uploadMbps,
            ),
        )

        Result(downloadMbps = downloadMbps, uploadMbps = uploadMbps, pingMs = pingMs)
    }

    // ------------------------------------------------------------------ ping

    private suspend fun measurePing(onSample: (completed: Int, total: Int) -> Unit): Double? =
        coroutineScope {
            val activeSockets: MutableSet<Socket> =
                Collections.newSetFromMap(ConcurrentHashMap<Socket, Boolean>())
            // Cancelled together with the parent: closing the sockets immediately
            // unblocks any in-flight connect() so "Stop / Batal" reacts right away.
            val closer = launch {
                try {
                    awaitCancellation()
                } finally {
                    activeSockets.forEach { runCatching { it.close() } }
                }
            }
            try {
                val address = InetAddress.getByName(PING_HOST)
                // First connect warms DNS / route selection and is not counted.
                tcpPing(address, activeSockets)

                val samples = ArrayList<Double>(PING_SAMPLES)
                for (index in 1..PING_SAMPLES) {
                    currentCoroutineContext().ensureActive()
                    tcpPing(address, activeSockets)?.let { samples.add(it) }
                    onSample(index, PING_SAMPLES)
                }
                if (samples.isEmpty()) {
                    null
                } else {
                    val sorted = samples.sorted()
                    sorted[sorted.size / 2]
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            } finally {
                closer.cancel()
                activeSockets.forEach { runCatching { it.close() } }
                activeSockets.clear()
            }
        }

    private fun tcpPing(address: InetAddress, activeSockets: MutableSet<Socket>): Double? {
        val socket = Socket()
        activeSockets.add(socket)
        return try {
            val startedAt = System.nanoTime()
            socket.connect(InetSocketAddress(address, PING_PORT), PING_TIMEOUT_MS)
            (System.nanoTime() - startedAt) / 1_000_000.0
        } catch (_: IOException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            activeSockets.remove(socket)
            runCatching { socket.close() }
        }
    }

    // ----------------------------------------------------------- measure phase

    private suspend fun measurePhase(
        phase: SpeedTestPhase,
        worker: suspend (
            counter: AtomicLong,
            active: MutableSet<HttpURLConnection>,
            deadlineNanos: Long,
        ) -> Unit,
        onSample: (fraction: Float, ema: Double) -> Unit,
    ): Double = coroutineScope {
        val counter = AtomicLong(0L)
        val active: MutableSet<HttpURLConnection> =
            Collections.newSetFromMap(ConcurrentHashMap<HttpURLConnection, Boolean>())
        // Closing active sockets on cancellation unblocks read()/write() immediately.
        val closer = launch {
            try {
                awaitCancellation()
            } finally {
                active.forEach { runCatching { it.disconnect() } }
            }
        }

        val startedAt = System.nanoTime()
        val warmupEndNanos = startedAt + WARMUP_MS * 1_000_000L
        val deadlineNanos = startedAt + (WARMUP_MS + MEASURE_MS) * 1_000_000L
        val totalPhaseNanos = deadlineNanos - startedAt

        val workers = List(CONNECTIONS) {
            launch(Dispatchers.IO) {
                try {
                    worker(counter, active, deadlineNanos)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // Worker-internal retries handle transient IO errors; anything that
                    // escapes simply ends this connection until the phase deadline.
                }
            }
        }

        var lastSampleTime = startedAt
        var lastSampleBytes = 0L
        var ema = 0.0
        var measuring = false
        var measureStartTime = startedAt
        var measureStartBytes = 0L
        var measuredBytes = 0L
        var measuredSeconds = 0.0

        try {
            while (true) {
                val now = System.nanoTime()
                if (now >= deadlineNanos) break
                val remainingMs = max(1L, (deadlineNanos - now) / 1_000_000L)
                delay(min(SAMPLE_INTERVAL_MS, remainingMs))

                val sampleTime = System.nanoTime()
                val bytes = counter.get()
                val deltaSeconds = (sampleTime - lastSampleTime) / 1_000_000_000.0
                var instantMbps = if (deltaSeconds > 0.0) {
                    (bytes - lastSampleBytes) * 8.0 / deltaSeconds / 1_000_000.0
                } else {
                    0.0
                }
                if (instantMbps.isNaN() || instantMbps < 0.0) instantMbps = 0.0

                val fraction = ((sampleTime - startedAt).toDouble() / totalPhaseNanos)
                    .coerceIn(0.0, 1.0)
                    .toFloat()

                lastSampleTime = sampleTime
                lastSampleBytes = bytes

                if (!measuring && sampleTime >= warmupEndNanos) {
                    // Discard everything transferred during warm-up. The active window
                    // begins cleanly at this sample and runs until the phase deadline.
                    measuring = true
                    measureStartTime = sampleTime
                    measureStartBytes = bytes
                    ema = 0.0
                    onSample(fraction, 0.0)
                    continue
                }

                val nextEma = if (ema == 0.0) instantMbps else {
                    EMA_ALPHA * instantMbps + (1.0 - EMA_ALPHA) * ema
                }
                ema = nextEma
                onSample(fraction, ema)
            }

            val endTime = System.nanoTime()
            val endBytes = counter.get()
            measuredBytes = endBytes - measureStartBytes
            measuredSeconds = (endTime - measureStartTime) / 1_000_000_000.0
        } finally {
            // Closing the sockets first unblocks any worker stuck in read()/write().
            closer.cancel()
            active.forEach { runCatching { it.disconnect() } }
            active.clear()
            workers.forEach { it.cancel() }
            workers.joinAll()
        }

        if (!measuring || measuredBytes <= 0L || measuredSeconds <= 0.0) {
            throw IOException("Tidak ada data terukur pada fase ${phase.name.lowercase(Locale.US)}")
        }
        val finalMbps = measuredBytes * 8.0 / measuredSeconds / 1_000_000.0
        onSample(1f, finalMbps)
        finalMbps
    }

    // -------------------------------------------------------------- download

    private suspend fun downloadWorker(
        counter: AtomicLong,
        active: MutableSet<HttpURLConnection>,
        deadlineNanos: Long,
    ) {
        val buffer = ByteArray(BUFFER_SIZE)
        val context = currentCoroutineContext()
        val downloadUrl = String.format(Locale.US, DOWNLOAD_URL, DOWNLOAD_CHUNK_BYTES)

        while (context.isActive && System.nanoTime() < deadlineNanos) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    useCaches = false
                    setRequestProperty("Accept-Encoding", "identity")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                active.add(connection)
                connection.connect()

                val input = connection.inputStream
                try {
                    while (context.isActive) {
                        if (System.nanoTime() >= deadlineNanos) break
                        val read = input.read(buffer)
                        if (read <= 0) break
                        counter.addAndGet(read.toLong())
                    }
                } finally {
                    runCatching { input.close() }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (!context.isActive || System.nanoTime() >= deadlineNanos) break
                delay(RETRY_DELAY_MS)
            } finally {
                connection?.let {
                    active.remove(it)
                    runCatching { it.disconnect() }
                }
            }
        }
    }

    // ---------------------------------------------------------------- upload

    private suspend fun uploadWorker(
        counter: AtomicLong,
        active: MutableSet<HttpURLConnection>,
        deadlineNanos: Long,
    ) {
        val buffer = ByteArray(BUFFER_SIZE) { index -> (index % 251).toByte() }
        val context = currentCoroutineContext()

        while (context.isActive && System.nanoTime() < deadlineNanos) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(UPLOAD_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    useCaches = false
                    doOutput = true
                    requestMethod = "POST"
                    setFixedLengthStreamingMode(UPLOAD_PAYLOAD_BYTES.toInt())
                    setRequestProperty("Content-Type", "application/octet-stream")
                }
                active.add(connection)
                connection.connect()

                val output = connection.outputStream
                var sent = 0L
                try {
                    while (
                        sent < UPLOAD_PAYLOAD_BYTES &&
                        context.isActive &&
                        System.nanoTime() < deadlineNanos
                    ) {
                        val chunk = min(BUFFER_SIZE.toLong(), UPLOAD_PAYLOAD_BYTES - sent).toInt()
                        output.write(buffer, 0, chunk)
                        sent += chunk
                        counter.addAndGet(chunk.toLong())
                    }
                    if (sent >= UPLOAD_PAYLOAD_BYTES) {
                        output.flush()
                    }
                } finally {
                    if (sent >= UPLOAD_PAYLOAD_BYTES) {
                        runCatching { output.close() }
                    }
                }

                if (sent >= UPLOAD_PAYLOAD_BYTES) {
                    // Completing the request lets keep-alive reuse the socket for the
                    // next 10 MB body if the measurement window is still open.
                    val code = connection.responseCode
                    if (code !in 200..299 && code != 499) {
                        if (!context.isActive || System.nanoTime() >= deadlineNanos) break
                        delay(RETRY_DELAY_MS)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (!context.isActive || System.nanoTime() >= deadlineNanos) break
                delay(RETRY_DELAY_MS)
            } finally {
                connection?.let {
                    active.remove(it)
                    runCatching { it.disconnect() }
                }
            }
        }
    }

    private const val RETRY_DELAY_MS = 150L
}
