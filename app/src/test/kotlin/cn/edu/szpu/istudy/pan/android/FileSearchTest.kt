package cn.edu.szpu.istudy.pan.android

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class FileSearchTest {
    private fun file(name: String) = CloudFile(name, "", "", name, false, 0, 0, false, "")

    private fun page(name: String, total: Int = 1) = FilePage(listOf(file(name)), total)

    @Test
    fun typingWaitsForQuietPeriodAndOnlyRequestsLatestQuery() = runTest {
        val requests = mutableListOf<String>()
        val search = FileSearch(this, { throw it }) { query, _ ->
            requests += query
            page(query)
        }
        search.open()
        search.updateQuery("n")
        advanceTimeBy(200.milliseconds)
        search.updateQuery("no")
        advanceTimeBy(200.milliseconds)
        search.updateQuery("notes")
        advanceTimeBy(299.milliseconds)
        runCurrent()
        assertTrue(requests.isEmpty())
        advanceTimeBy(1.milliseconds)
        runCurrent()
        assertEquals(listOf("notes"), requests)
        assertEquals(listOf(file("notes")), search.results.files)
    }

    @Test
    fun cancelledRequestCannotPublishLateResultsOrResetNewLoadingState() = runTest {
        val oldResponse = CompletableDeferred<FilePage>()
        val newResponse = CompletableDeferred<FilePage>()
        val errors = mutableListOf<Exception>()
        val search = FileSearch(this, errors::add) { query, _ ->
            // Simulate a transport that finishes even after cancellation.
            withContext(NonCancellable) {
                if (query == "old") {
                    oldResponse.await()
                } else {
                    newResponse.await()
                }
            }
        }
        search.open()
        search.updateQuery("old")
        advanceTimeBy(300.milliseconds)
        runCurrent()
        search.updateQuery("new")
        advanceTimeBy(300.milliseconds)
        runCurrent()
        oldResponse.complete(page("old"))
        runCurrent()
        assertTrue(search.results.loading)
        assertTrue(search.results.files.isEmpty())
        newResponse.complete(page("new"))
        runCurrent()
        assertEquals(listOf(file("new")), search.results.files)
        assertFalse(search.results.loading)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun clearingAndClosingCancelDebounceAndDoNotRequestEmptyListing() = runTest {
        val requests = mutableListOf<String>()
        val search = FileSearch(this, { throw it }) { query, _ ->
            requests += query
            page(query)
        }
        search.open()
        search.updateQuery("notes")
        advanceTimeBy(200.milliseconds)
        search.updateQuery("   ")
        advanceUntilIdle()
        assertTrue(requests.isEmpty())
        assertFalse(search.results.loading)
        search.updateQuery("notes")
        search.close()
        advanceUntilIdle()
        assertTrue(requests.isEmpty())
        assertEquals("", search.query)
        assertTrue(search.results.files.isEmpty())
    }

    @Test
    fun searchingAndClosingLeaveDirectoryResultsAndPaginationIntact() = runTest {
        val directory = FileListing(this) { throw it }
        directory.refresh { number ->
            page("directory-$number", total = 2)
        }
        runCurrent()
        val search = FileSearch(this, { throw it }) { query, _ ->
            page(query)
        }
        search.open()
        search.updateQuery("notes")
        advanceUntilIdle()
        search.close()
        assertEquals(listOf(file("directory-1")), directory.files)
        directory.loadMore()
        runCurrent()
        assertEquals(listOf(file("directory-1"), file("directory-2")), directory.files)
    }

    @Test
    fun changingQueryCancelsPaginationAndStartsAtPageOne() = runTest {
        val oldPage = CompletableDeferred<FilePage>()
        val requests = mutableListOf<Pair<String, Int>>()
        val search = FileSearch(this, { throw it }) { query, number ->
            requests += query to number
            if (number == 2) {
                withContext(NonCancellable) { oldPage.await() }
            } else {
                page(query, total = 2)
            }
        }
        search.open()
        search.updateQuery("old")
        advanceTimeBy(300.milliseconds)
        runCurrent()
        search.results.loadMore()
        runCurrent()
        search.updateQuery("new")
        advanceTimeBy(300.milliseconds)
        runCurrent()
        oldPage.complete(page("old-page-2"))
        runCurrent()
        assertEquals(listOf("old" to 1, "old" to 2, "new" to 1), requests)
        assertEquals(listOf(file("new")), search.results.files)
    }

    @Test
    fun refreshingKeepsFilesButClearInvalidatesInFlightResponse() = runTest {
        val listing = FileListing(this) { throw it }
        listing.refresh { page("original") }
        runCurrent()
        val response = CompletableDeferred<FilePage>()
        listing.refresh(keepFiles = true) { withContext(NonCancellable) { response.await() } }
        runCurrent()
        assertEquals(listOf(file("original")), listing.files)
        listing.clear()
        response.complete(page("late"))
        runCurrent()
        assertTrue(listing.files.isEmpty())
        assertEquals(0, listing.total)
        assertFalse(listing.loading)
    }
}
