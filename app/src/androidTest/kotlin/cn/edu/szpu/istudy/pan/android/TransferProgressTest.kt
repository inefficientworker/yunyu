package cn.edu.szpu.istudy.pan.android

import android.content.ContextWrapper
import android.net.Uri
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

@RunWith(AndroidJUnit4::class)
class TransferProgressTest {
    @get:Rule
    val compose = createComposeRule()

    // Failure scenarios: zero SIZE with real bytes, pipes without stat size, actual empty files,
    // downloads stalled before headers or during body reads, and progress from actual bytes.
    @Test
    fun realProviderUploadsAndCancellableDownloadsShowByteProgress() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "transfer-progress-test").apply { mkdirs() }
        val context = object : ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences("transfer-test-$name", mode)

            override fun getCacheDir() = directory
        }
        val server = ServerSocket(0)
        val workers = Executors.newCachedThreadPool()
        val events = CopyOnWriteArrayList<String>()
        val uploaded = CopyOnWriteArrayList<ByteArray>()
        val requested = CopyOnWriteArrayList<String>()
        val disconnected = CopyOnWriteArrayList<String>()
        val payload = ZeroSizeDocumentProvider.payload()
        workers.submit {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                workers.submit handle@{
                    socket.use {
                        runCatching {
                            val input = it.getInputStream()
                            fun line(): String {
                                val bytes = java.io.ByteArrayOutputStream()
                                while (true) {
                                    val c = input.read()
                                    if (c == -1 || c == 10) break
                                    if (c != 13) bytes.write(c)
                                }
                                return bytes.toString("UTF-8")
                            }

                            val path = line().split(' ')[1]
                            var length = 0
                            while (true) {
                                val header = line()
                                if (header.isEmpty()) break
                                if (header.startsWith("Content-Length:", true)) length =
                                    header.substringAfter(':').trim().toInt()
                            }
                            val body = ByteArray(length)
                            var offset = 0
                            while (offset < length) {
                                val n = input.read(body, offset, length - offset)
                                if (n < 0) break
                                offset += n
                            }
                            if (offset < length) {
                                disconnected.add("slow")
                                events.add("cancel upload bytes=$offset of $length")
                                return@handle
                            }
                            requested.add(path)
                            events.add("request $path bytes=$offset")
                            val out = it.getOutputStream()
                            fun respond(value: String) {
                                out.write("HTTP/1.1 200 OK\r\nContent-Length: ${value.length}\r\nConnection: close\r\n\r\n$value".toByteArray())
                            }
                            when {
                                path.startsWith("/pcuserpan/check") -> respond("{}")
                                path.startsWith("/opt/getLimitFlow") -> respond("{\"uploadFlag\":true,\"filesize\":2097152}")
                                path.startsWith("/pcuserpanUpload/") -> respond("{\"uploadUrl\":\"/upload\"}")
                                path == "/upload" -> {
                                    val raw = body.toString(Charsets.ISO_8859_1)
                                    uploaded.add(
                                        raw.substringAfter("\r\n\r\n").substringBeforeLast("\r\n--")
                                            .toByteArray(Charsets.ISO_8859_1)
                                    )
                                    respond("{\"success\":true}")
                                }

                                path.startsWith("/download/") -> out.write(
                                    "HTTP/1.1 302 Found\r\nLocation: https://cs.istudy.szpu.edu.cn/body?${
                                        Uri.parse(
                                            path
                                        ).query
                                    }\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()
                                )

                                path.startsWith("/body") -> {
                                    val id = Uri.parse(path).getQueryParameter("fleid")!!
                                    if (id == "headers") {
                                        while (input.read() != -1) {
                                        }
                                        disconnected.add(id)
                                    } else {
                                        val size = if (id == "cancel") payload.size * 20 else payload.size
                                        out.write("HTTP/1.1 200 OK\r\nContent-Length: $size\r\nConnection: close\r\n\r\n".toByteArray())
                                        try {
                                            var written = 0
                                            while (written < size) {
                                                val count =
                                                    minOf(8192, size - written, payload.size - written % payload.size)
                                                out.write(payload, written % payload.size, count)
                                                out.flush()
                                                written += count
                                                if (id == "cancel") Thread.sleep(10)
                                            }
                                        } catch (_: java.io.IOException) {
                                            disconnected.add(id)
                                        }
                                    }
                                }
                            }
                        }.onFailure { e ->
                            events.add("server ${e.javaClass.simpleName}")
                        }
                    }
                }
            }
        }
        // Only route transport to the isolated server; repository API paths, multipart writer,
        // redirects, source streams, destination files, and cancellation are production code.
        val client = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
            var original = chain.request()
            var response: okhttp3.Response
            while (true) {
                val local = original.url.newBuilder().scheme("http").host("127.0.0.1").port(server.localPort).build()
                response = chain.proceed(original.newBuilder().url(local).build())
                val next = response.header("Location")?.let { original.url.resolve(it) }
                if (!response.isRedirect || next == null) break
                response.close()
                original = original.newBuilder().url(next).build()
            }
            response.newBuilder().request(original).build()
        }.build()
        val repository = PanRepository(context, client)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val failures = CopyOnWriteArrayList<Exception>()
        var completed = 0
        lateinit var queue: TransferQueue
        fun download(id: String) {
            val file = CloudFile(id, "", "test", id, false, 0, 0, false, "")
            queue.add(UiText.Literal(id), false) { progress ->
                repository.download(file, "root", Uri.fromFile(File(directory, "$id.bin")), progress)
            }
        }

        val artifacts = File(target.getExternalFilesDir(null), "transfer-progress-verification").apply { mkdirs() }
        try {
            repository.save(Session("test", "root", "", "", "", ""))
            compose.runOnIdle {
                queue = TransferQueue(scope, { _ -> completed++ }, { failures.add(it) })
                for (source in listOf("regular", "pipe", "empty", "slow")) {
                    queue.add(UiText.Literal(source), true) { progress ->
                        repository.upload(
                            Uri.parse("content://cn.edu.szpu.istudy.pan.android.test.zero-size/$source"),
                            "root",
                            progress
                        )
                    }
                }
                download("cancel")
                download("headers")
                download("complete")
            }
            compose.setContent { PanTheme { Surface { TransfersScreen(queue.transfers, onCancel = queue::cancel) } } }
            compose.waitUntil(15_000) {
                completed == 3 && failures.size == 1 && queue.transfers.first { it.name == UiText.Literal("slow") }.progress.value.transferred >= payload.size / 3 && queue.transfers.first {
                    it.name == UiText.Literal(
                        "cancel"
                    )
                }.progress.value.transferred > 0 && requested.any { it.startsWith("/body") && it.contains("fleid=headers") }
            }
            assertEquals(2, uploaded.size)
            uploaded.forEach {
                assertArrayEquals(payload, it)
            }
            assertArrayEquals(payload, File(directory, "complete.bin").readBytes())
            for (name in listOf("regular", "pipe", "complete")) {
                (val transferred, val total) = queue.transfers.first { it.name == UiText.Literal(name) }.progress.value
                assertEquals(payload.size.toLong(), total)
                assertEquals(total, transferred)
            }
            assertTrue(directory.listFiles()!!.none { it.name.startsWith("upload-") })
            File(artifacts, "progress.png").outputStream().use {
                compose.onRoot().captureToImage().asAndroidBitmap()
                    .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            for (name in listOf("slow", "cancel", "headers")) {
                compose.onNodeWithContentDescription(target.getString(R.string.cancel_transfer, name)).performScrollTo()
                    .performClick()
            }
            compose.waitUntil(10_000) { disconnected.containsAll(listOf("slow", "cancel", "headers")) }
            compose.runOnIdle {
                assertEquals(3, queue.transfers.count { it.status == uiText(R.string.transfer_cancelled) })
                assertTrue(queue.transfers.none { (val cancellable, val running) ->
                    cancellable || running
                })
            }
            assertEquals(3, completed)
            assertEquals(1, failures.size)
            File(
                artifacts,
                "events.txt"
            ).writeText(events.joinToString("\n") + "\nverified zero-size descriptor + pipe uploads, full download bytes, body/header cancellation\nPASS\n")
        } finally {
            File(artifacts, "diagnostics.txt").writeText(
                events.joinToString("\n") + "\ncompleted=$completed uploaded=${uploaded.size} disconnected=$disconnected\n" +
                        failures.joinToString("\n") { it.stackTraceToString() } + "\n" +
                        queue.transfers.joinToString("\n") { (val name, val status, val progress) ->
                            "$name $status ${progress.value}"
                        }
            )
            compose.runOnIdle { scope.cancel() }
            client.dispatcher.cancelAll()
            server.close()
            workers.shutdownNow()
            repository.clear()
            directory.deleteRecursively()
        }
    }
}
