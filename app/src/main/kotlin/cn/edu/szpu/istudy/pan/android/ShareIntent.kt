package cn.edu.szpu.istudy.pan.android

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

private val supportedShareSchemes = setOf("content", "file", "android.resource")

internal fun extractSharedFileUris(intent: Intent?): List<Uri>? {
    if (intent == null || (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) {
        return null
    }
    val rawUris =
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val streamUri = IntentCompat.
                getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (streamUri != null) listOf(streamUri) else clipDataUris(intent.clipData)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streamUris = IntentCompat
                    .getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (!streamUris.isNullOrEmpty()) streamUris else clipDataUris(intent.clipData)
            }
            else -> return null
        }
    return rawUris
        .filter { it.scheme?.lowercase() in supportedShareSchemes }
        .distinct()
}

private fun clipDataUris(clipData: ClipData?): List<Uri> {
    if (clipData == null) return emptyList()
    return (0 until clipData.itemCount).mapNotNull {
        clipData.getItemAt(it).uri
    }
}
