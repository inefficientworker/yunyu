package cn.edu.szpu.istudy.pan.android

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class TransferQueueTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun uploadsQueueCancelAndReleaseSlotsWhileDownloadsComplete() = verifyQueue(upload = true)

    @Test
    fun downloadsQueueCancelAndReleaseSlotsWhileUploadsComplete() = verifyQueue(upload = false)

    private fun verifyQueue(upload: Boolean) {
        val direction = if (upload) "upload" else "download"
        val opposite = if (upload) "download" else "upload"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val server = ServerSocket(0)
        val workers = Executors.newCachedThreadPool()
        val started = CopyOnWriteArrayList<String>()
        val cancelled = CopyOnWriteArrayList<String>()
        val release = ConcurrentHashMap.newKeySet<String>()
        val events = CopyOnWriteArrayList<String>()
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val client = OkHttpClient()
        val failures = CopyOnWriteArrayList<Exception>()
        var completed = 0
        lateinit var queue: TransferQueue
        workers.submit {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                workers.submit handle@{
                    socket.use {
                        val reader = it.getInputStream().bufferedReader()
                        val path = reader.readLine().split(' ')[1]
                        var length = 0
                        while (true) {
                            val header = reader.readLine()
                            if (header.isEmpty()) break
                            if (header.startsWith("Content-Length:", true)) length =
                                header.substringAfter(':').trim().toInt()
                        }
                        repeat(length) { reader.read() }
                        val tracked = path.startsWith("/$direction-")
                        if (tracked) peak.accumulateAndGet(active.incrementAndGet(), ::maxOf)
                        started.add(path)
                        events.add("start $path")
                        try {
                            it.soTimeout = 100
                            while (tracked && path !in release) {
                                try {
                                    if (reader.read() == -1) {
                                        cancelled.add(path)
                                        events.add("cancel $path")
                                        return@handle
                                    }
                                } catch (_: SocketTimeoutException) {
                                }
                            }
                            val body = if (path.endsWith("fail")) {
                                "{\"success\":false,\"msg\":\"expected failure\"}"
                            } else {
                                "{\"success\":true}"
                            }
                            it.getOutputStream()
                                .write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
                            events.add("complete $path")
                        } finally {
                            if (tracked) {
                                active.decrementAndGet()
                            }
                        }
                    }
                }
            }
        }
        fun enqueue(name: String, uploadTask: Boolean = upload) {
            queue.add(UiText.Literal(name), uploadTask) {
                client.newCall(
                    Request.Builder().url("http://127.0.0.1:${server.localPort}/$name").post("payload".toRequestBody())
                        .build()
                ).awaitJson()
            }
        }
        try {
            compose.runOnIdle {
                queue = TransferQueue(scope, { _ -> completed++ }, { failures.add(it) })
                repeat(5) {
                    enqueue("$direction-$it")
                }
            }
            compose.setContent {
                PanTheme {
                    Surface {
                        TransfersScreen(queue.transfers, onCancel = queue::cancel)
                    }
                }
            }
            compose.waitUntil(10_000) {
                started.count { it.startsWith("/$direction-") } == 3
            }
            assertFalse(started.contains("/$direction-3"))
            assertFalse(started.contains("/$direction-4"))
            compose.onNodeWithContentDescription(context.getString(R.string.cancel_transfer, "$direction-4"))
                .performClick()
            compose.runOnIdle {
                enqueue(opposite, uploadTask = !upload)
                enqueue("fail", uploadTask = !upload)
            }
            compose.waitUntil(10_000) {
                completed == 1 && failures.size == 1
            }
            compose.onNodeWithText(opposite).assertExists()
            val artifacts =
                File(context.getExternalFilesDir(null), "transfer-verification/$direction").apply { mkdirs() }
            File(artifacts, "queue.png").outputStream().use {
                compose.onRoot()
                    .captureToImage()
                    .asAndroidBitmap()
                    .compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            compose.onNodeWithContentDescription(context.getString(R.string.cancel_transfer, "$direction-0"))
                .performClick()
            compose.waitUntil(10_000) { cancelled.contains("/$direction-0") && started.contains("/$direction-3") }
            compose.runOnIdle {
                enqueue("$direction-fail")
                enqueue("$direction-5")
            }
            assertFalse(started.contains("/$direction-5"))
            release.add("/$direction-1")
            compose.waitUntil(10_000) {
                started.contains("/$direction-fail")
            }
            assertFalse(started.contains("/$direction-5"))
            release.add("/$direction-fail")
            compose.waitUntil(10_000) {
                failures.size == 2 && started.contains("/$direction-5")
            }
            release.addAll(listOf("/$direction-2", "/$direction-3", "/$direction-5"))
            compose.waitUntil(10_000) { completed == 5 }
            assertEquals(3, peak.get())
            assertFalse(started.contains("/$direction-4"))
            compose.runOnIdle {
                assertEquals(2, queue.transfers.count { it.status == uiText(R.string.transfer_cancelled) })
                assertTrue(queue.transfers.none { it.cancellable })
                enqueue("$direction-clear")
                enqueue("$direction-clear-2")
            }
            compose.waitUntil(10_000) {
                started.contains("/$direction-clear") && started.contains("/$direction-clear-2")
            }
            compose.runOnIdle {
                queue.clear()
            }
            compose.waitUntil(10_000) {
                cancelled.contains("/$direction-clear") && cancelled.contains("/$direction-clear-2")
            }
            compose.runOnIdle {
                assertTrue(queue.transfers.isEmpty())
                enqueue("$direction-new-session")
            }
            compose.waitUntil(10_000) {
                started.contains("/$direction-new-session")
            }
            release.add("/$direction-new-session")
            compose.waitUntil(10_000) {
                completed == 6
            }
            File(
                artifacts,
                "events.txt"
            ).writeText(events.joinToString("\n") + "\npeak $direction=${peak.get()}\nPASS\n")
        } finally {
            compose.runOnIdle {
                scope.cancel()
            }
            server.close()
            client.dispatcher.cancelAll()
            workers.shutdownNow()
        }
    }
}
