@file:OptIn(ExperimentalStdlibApi::class)

package cn.edu.szpu.istudy.pan.android

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.core.net.toUri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.*
import kotlin.time.Duration.Companion.milliseconds

internal suspend fun publishDownloadMetadata(context: Context, destination: Uri, write: () -> String?) {
    val resolver = context.contentResolver
    val closed = CompletableDeferred<Unit>()
    // Numeric document IDs belong to DownloadManager. Its item notification follows the
    // database update, which can reset MediaStore's size to 0 before rescanning the file.
    val downloadId = ifOrNull(destination.authority == "com.android.providers.downloads.documents") {
        DocumentsContract.getDocumentId(destination).toLongOrNull()
    }
    val notificationUri = downloadId?.let { "content://downloads/all_downloads/$it".toUri() }
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            // Directory FileObserver notifications happen before the database update. The
            // item notification is sent after DownloadProvider finishes updating and scanning.
            if (uri == notificationUri) {
                closed.complete(Unit)
            }
        }
    }
    notificationUri?.let { resolver.registerContentObserver(it, false, observer) }
    try {
        val path = write()
        val published = withTimeoutOrNull(10000.milliseconds) {
            if (notificationUri != null) {
                closed.await()
            }
            if (path != null) {
                refreshDownloadIndex(context, path)
            }
            true
        }
        if (published == null) {
            throw UiException(uiText(R.string.error_save_file))
        }
    } finally {
        if (notificationUri != null) {
            resolver.unregisterContentObserver(observer)
        }
    }
}

/** Resolve the opened file, never infer a filesystem path from a document ID. */
internal fun localDocumentPath(destination: Uri, output: OutputStream): String? {
    if (destination.authority != "com.android.providers.downloads.documents" &&
        destination.authority != "com.android.externalstorage.documents"
    ) {
        return null
    }
    val file = output as? FileOutputStream ?: return null
    return ParcelFileDescriptor.dup(file.fd).use(::regularFilePath)
}

private fun regularFilePath(descriptor: ParcelFileDescriptor): String? {
    if (!OsConstants.S_ISREG(Os.fstat(descriptor.fileDescriptor).st_mode)) {
        return null
    }
    return Os.readlink("/proc/self/fd/${descriptor.fd}")
}

/** MIUI on Android 12 updates the timestamp of a Downloads document but leaves its size at 0. */
@Suppress("DEPRECATION")
internal suspend fun saveMiuiDownload(
    context: Context,
    destination: Uri,
    write: (OutputStream) -> Long,
): Boolean {
    if (Build.VERSION.SDK_INT != Build.VERSION_CODES.S ||
        !Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
        destination.authority != "com.android.providers.downloads.documents" ||
        DocumentsContract.getDocumentId(destination).toLongOrNull() == null
    ) return false

    val resolver = context.contentResolver
    val placeholder = resolver.openFileDescriptor(destination, "r") ?: return false
    placeholder.use { descriptor ->
        if (descriptor.statSize != 0L) {
            return false
        }
        val path = regularFilePath(descriptor)?.let(::File) ?: return false
        if (path.parentFile != Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)) {
            return false
        }

        val mimeType = resolver.getType(destination) ?: "application/octet-stream"
        val pending = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "panapi-${UUID.randomUUID()}")
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }) ?: throw UiException(uiText(R.string.error_save_file))
        var published = false
        try {
            val size = resolver.openOutputStream(pending)?.use(write)
                ?: throw UiException(uiText(R.string.error_save_file))
            currentCoroutineContext().ensureActive()
            ensure(descriptor.statSize == 0L, R.string.error_save_file)
            withContext(NonCancellable) {
                // Remove the picker's empty record and wait for its name to become available.
                ensure(DocumentsContract.deleteDocument(resolver, destination), R.string.error_save_file)
                withTimeoutOrNull(3000.milliseconds) {
                    while (stillLinked(descriptor)) {
                        delay(50.milliseconds)
                    }
                }
                val updated = resolver.update(pending, ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, path.name)
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }, null, null)
                ensure(updated == 1, R.string.error_save_file)
                published = true
                val publishedPath = resolver.query(
                    pending, arrayOf(MediaStore.MediaColumns.DATA), null, null, null,
                )?.use {
                    ifOrNull(it.moveToFirst()) {
                        it.getString(0)
                    }
                } ?: throw UiException(uiText(R.string.error_save_file))
                val name = File(publishedPath).name
                val manager = context.getSystemService(DownloadManager::class.java)
                val id = manager.addCompletedDownload(name, name, true, mimeType, publishedPath, size, false)
                ensure(id >= 0, R.string.error_save_file)
            }
        } finally {
            if (!published) {
                val _ = runCatching {
                    resolver.delete(pending, null, null)
                }
            }
        }
    }
    return true
}

private fun stillLinked(descriptor: ParcelFileDescriptor): Boolean =
    try {
        Os.fstat(descriptor.fileDescriptor).st_nlink > 0
    } catch (e: ErrnoException) {
        if (e.errno != OsConstants.ENOENT) {
            throw e
        }
        false
    }

/** Closing the stream only queues the provider's scan; wait for a completed scan ourselves. */
private suspend fun refreshDownloadIndex(context: Context, path: String) {
    suspendCancellableCoroutine { continuation ->
        MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ ->
            continuation.resumeWith(Result.success(Unit))
        }
    }
}
