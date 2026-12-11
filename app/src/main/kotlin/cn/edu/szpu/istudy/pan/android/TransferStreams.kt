package cn.edu.szpu.istudy.pan.android

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.CoroutineContext
import okhttp3.Call
import okhttp3.Response

/** Counts actual file bytes and limits UI updates to ten per second. */
internal fun copyTransfer(
    source: InputStream,
    destination: OutputStream,
    context: CoroutineContext,
    total: Long,
    progress: ProgressCallback,
    max: Long = Long.MAX_VALUE,
): Long {
    var transferred = 0L
    var lastUpdate = 0L
    val buffer = ByteArray(65536)
    progress(0, total)
    while (true) {
        context.ensureActive()
        val count = source.read(buffer)
        if (count == -1) break
        context.ensureActive()
        transferred += count
        ensure(transferred <= max, R.string.error_upload_limit)
        destination.write(buffer, 0, count)
        val now = System.nanoTime()
        if (now - lastUpdate >= 100_000_000L) {
            progress(transferred, total)
            lastUpdate = now
        }
    }
    progress(transferred, if (total > 0) total else transferred)
    return transferred
}

internal class UploadContent(val size: Long, val cached: File? = null) : Closeable {
    override fun close() {
        cached?.delete()
    }
}

/**
 * Resolves upload byte length before sending the multipart request. Some document providers
 * report SIZE=0 or expose only an unseekable pipe; check asset descriptor length / statSize
 * first, then spool to a temp cache file (cleaned up on completion or cancellation), while
 * truly empty files still fail with the empty-file error.
 */
internal suspend fun prepareUploadContent(
    context: Context,
    uri: Uri,
    reportedSize: Long,
    max: Long,
): UploadContent {
    if (reportedSize > 0) return UploadContent(reportedSize)
    val descriptorSize = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
            if (it.length > 0) it.length else it.parcelFileDescriptor.statSize
        } ?: -1L
    }.getOrDefault(-1L)
    if (descriptorSize > 0) return UploadContent(descriptorSize)

    // Spool an unknown-length source once. The measured size and bytes then stay consistent,
    // without reopening the measured stream for the HTTP request.
    val cached = File.createTempFile("upload-", ".tmp", context.cacheDir)
    try {
        val coroutineContext = currentCoroutineContext()
        val source = context.contentResolver.openInputStream(uri)
            ?: throw UiException(uiText(R.string.error_read_file))
        val size = source.use { input ->
            cached.outputStream().use { output ->
                copyTransfer(input, output, coroutineContext, -1, { _, _ -> }, max)
            }
        }
        return UploadContent(size, cached)
    } catch (e: Exception) {
        cached.delete()
        throw e
    }
}

/** Cancellation closes the socket both before headers arrive and during a blocking body read. */
internal suspend fun <T> Call.withCancellableResponse(action: suspend (Response) -> T): T = coroutineScope {
    val call = this@withCancellableResponse
    val cancellation = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            call.cancel()
        }
    }
    try {
        withContext(Dispatchers.IO) {
            call.execute().use {
                action(it)
            }
        }
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        throw e
    } finally {
        cancellation.cancel()
    }
}
