package cn.edu.szpu.istudy.pan.android

import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class HttpCancellationTest {
    @Test
    fun cancellingSearchCancelsTheUnderlyingHttpCall() = runTest {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val client = OkHttpClient.Builder()
            .addInterceptor {
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
                throw IOException("Request cancelled")
            }
            .build()
        val call = client.newCall(Request.Builder().url("https://example.invalid/").build())
        try {
            val request = launch { call.awaitJson() }
            runCurrent()
            assertTrue(started.await(5, TimeUnit.SECONDS))
            request.cancel()
            assertTrue(call.isCanceled())
            request.join()
        } finally {
            release.countDown()
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }
}
