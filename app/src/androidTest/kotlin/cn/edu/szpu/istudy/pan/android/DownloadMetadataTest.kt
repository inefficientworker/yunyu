package cn.edu.szpu.istudy.pan.android

import android.net.Uri
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ActivityScenario
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.milliseconds

@RunWith(AndroidJUnit4::class)
class DownloadMetadataTest {
    @Test
    fun completedDownloadsHaveIndexedSizeBeforeAnotherAppSelectsThem() = runBlocking(Dispatchers.IO) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        val repository = PanRepository(context)
        val data = ByteArray(256 * 1024 + 137) { (it * 31).toByte() }
        instrumentation.uiAutomation.adoptShellPermissionIdentity()
        try {
            for ([authority, parentId] in listOf(
                "com.android.providers.downloads.documents" to "downloads",
                "com.android.externalstorage.documents" to "primary:Download",
            )) {
                repeat(8) { attempt ->
                    val name = "panapi-metadata-$attempt.bin"
                    val uri = requireNotNull(DocumentsContract.createDocument(
                        resolver, DocumentsContract.buildDocumentUri(authority, parentId),
                        "application/octet-stream", name,
                    ))
                    try {
                        data.inputStream().use {
                            repository.saveDownload(it, uri)
                        }
                        // No polling: metadata must be usable when the download reports completion.
                        resolver.query(MediaStore.Files.getContentUri("external"),
                            arrayOf(OpenableColumns.SIZE), "_display_name = ?", arrayOf(name), null,
                        )!!.use {
                            assertTrue("Missing system index: $uri", it.moveToFirst())
                            assertEquals("System index still reports an empty file: $uri",
                                data.size.toLong(), it.getLong(0))
                        }
                        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)!!.use {
                            assertTrue(it.moveToFirst())
                            assertEquals("Document size: $uri", data.size.toLong(), it.getLong(0))
                        }
                        resolver.openInputStream(uri)!!.use {
                            assertArrayEquals(data, it.readBytes())
                        }
                    } finally {
                        DocumentsContract.deleteDocument(resolver, uri)
                    }
                }
            }
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    @Test
    fun systemSaveDialogDownloadPublishesMetadataWithOnlyItsUriGrant() = runBlocking(Dispatchers.IO) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        val result = CompletableDeferred<Uri>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val launcher = activity.activityResultRegistry.register(
                    "download-metadata", ActivityResultContracts.CreateDocument("application/octet-stream"),
                ) { uri ->
                    if (uri != null) {
                        result.complete(uri)
                    } else {
                        result.completeExceptionally(AssertionError("Save dialog cancelled"))
                    }
                }
                launcher.launch("panapi-picker-metadata.bin")
            }
            val deadline = SystemClock.elapsedRealtime() + 10000
            var clicked = false
            while (!clicked && SystemClock.elapsedRealtime() < deadline) {
                val root = instrumentation.uiAutomation.rootInActiveWindow
                val save = root?.findAccessibilityNodeInfosByViewId("android:id/button1")
                    ?.firstOrNull { it.text?.toString() == "SAVE" && it.isEnabled }
                clicked = save?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                if (!clicked) {
                    SystemClock.sleep(100)
                }
            }
            assertTrue("System save button not found", clicked)
            val uri = withTimeout(10000.milliseconds) { result.await() }
            try {
                val data = ByteArray(512 * 1024 + 71) { (it * 17).toByte() }
                data.inputStream().use {
                    PanRepository(context).saveDownload(it, uri)
                }
                resolver.openInputStream(uri)!!.use {
                    assertArrayEquals(data, it.readBytes())
                }
                // Only the separate index inspection has shell access; saving and scanning do not.
                instrumentation.uiAutomation.adoptShellPermissionIdentity()
                try {
                    resolver.query(
                        MediaStore.Files.getContentUri("external"),
                        arrayOf(OpenableColumns.SIZE),
                        "_display_name = ?",
                        arrayOf("panapi-picker-metadata.bin"),
                        null,
                    )!!.use {
                        assertTrue(it.moveToFirst())
                        assertEquals(data.size.toLong(), it.getLong(0))
                    }
                } finally {
                    instrumentation.uiAutomation.dropShellPermissionIdentity()
                }
            } finally {
                DocumentsContract.deleteDocument(resolver, uri)
            }
        }
    }
}
