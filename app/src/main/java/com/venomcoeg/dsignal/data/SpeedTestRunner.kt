package com.venomcoeg.dsignal.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs

/**
 * Mini speed test against the public Cloudflare speed endpoint.
 *
 * Download and upload run sequentially on the IO dispatcher; progress is reported as a
 * single 0..1 factor (0-70% download, 70-100% upload) throttled to ~10 updates/second.
 */
object SpeedTestRunner {

    data class Result(val downloadMbps: Double, val uploadMbps: Double)

    private const val DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes=%d"
    private const val UPLOAD_URL = "https://speed.cloudflare.com/__up"
    private const val DOWNLOAD_BYTES = 5_000_000L
    private const val UPLOAD_BYTES = 2_000_000L
    private const val BUFFER_SIZE = 64 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val PROGRESS_INTERVAL_MS = 100L

    suspend fun run(onProgress: (Float) -> Unit): Result = withContext(Dispatchers.IO) {
        var lastEmit = 0L
        var lastValue = -1f
        fun emit(value: Float) {
            val now = System.currentTimeMillis()
            if (now - lastEmit >= PROGRESS_INTERVAL_MS || abs(value - lastValue) >= 0.05f) {
                lastEmit = now
                lastValue = value
                onProgress(value.coerceIn(0f, 1f))
            }
        }

        emit(0f)
        val download = download(DOWNLOAD_BYTES) { bytes, total ->
            emit(bytes.toFloat() / total.toFloat() * 0.70f)
        }
        currentCoroutineContext().ensureActive()

        val upload = upload(UPLOAD_BYTES) { written, total ->
            emit(0.70f + written.toFloat() / total.toFloat() * 0.30f)
        }
        emit(1f)
        Result(download, upload)
    }

    private suspend fun download(bytes: Long, onChunk: (Long, Long) -> Unit): Double {
        val url = URL(String.format(Locale.US, DOWNLOAD_URL, bytes))
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.connect()

            val expected = connection.contentLength.toLong().let { if (it > 0) it else bytes }
            var total = 0L
            val buffer = ByteArray(BUFFER_SIZE)
            val startedAt = System.nanoTime()
            connection.inputStream.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    onChunk(total, expected)
                }
            }
            val elapsedSeconds = (System.nanoTime() - startedAt) / 1_000_000_000.0
            if (elapsedSeconds <= 0.0 || total <= 0L) throw IOException("No data received")
            total * 8.0 / elapsedSeconds / 1_000_000.0
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun upload(payloadBytes: Long, onChunk: (Long, Long) -> Unit): Double {
        val payload = ByteArray(payloadBytes.toInt()) { (it % 251).toByte() }
        val connection = URL(UPLOAD_URL).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(payload.size)
            connection.setRequestProperty("Content-Type", "application/octet-stream")

            val startedAt = System.nanoTime()
            connection.outputStream.use { output ->
                var written = 0L
                val chunkSize = BUFFER_SIZE
                while (written < payload.size) {
                    currentCoroutineContext().ensureActive()
                    val end = minOf(written + chunkSize, payload.size.toLong()).toInt()
                    output.write(payload, written.toInt(), end - written.toInt())
                    written = end.toLong()
                    onChunk(written, payload.size.toLong())
                }
                output.flush()
            }
            // Force the response so the transfer is fully accounted for.
            val code = connection.responseCode
            if (code !in 200..299 && code != 499) throw IOException("Upload failed: HTTP $code")
            val elapsedSeconds = (System.nanoTime() - startedAt) / 1_000_000_000.0
            if (elapsedSeconds <= 0.0) throw IOException("Upload too fast to measure")
            payload.size * 8.0 / elapsedSeconds / 1_000_000.0
        } finally {
            connection.disconnect()
        }
    }
}
