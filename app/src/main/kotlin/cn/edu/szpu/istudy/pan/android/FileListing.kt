package cn.edu.szpu.istudy.pan.android

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

enum class FileLoadState {
    IDLE,
    REFRESHING,
    LOADING_MORE,
}

/** Owns one listing, including pagination and the lifetime of its requests. */
@Stable
class FileListing(private val scope: CoroutineScope, private val onFailure: (Exception) -> Unit) {
    var files by mutableStateOf(emptyList<CloudFile>())
        private set

    var total by mutableIntStateOf(0)
        private set

    var loadState by mutableStateOf(FileLoadState.IDLE)
        private set

    var error by mutableStateOf<Exception?>(null)
        private set

    val loading
        get() = loadState != FileLoadState.IDLE

    val loadingMore
        get() = loadState == FileLoadState.LOADING_MORE

    private var page = 0
    private var generation = 0
    private var job: Job? = null
    private var fetch: (suspend (Int) -> FilePage)? = null

    fun clear() {
        generation++
        job?.cancel()
        fetch = null
        page = 0
        files = emptyList()
        total = 0
        loadState = FileLoadState.IDLE
        error = null
    }

    fun refresh(
        keepFiles: Boolean = false,
        delayMillis: Duration = Duration.ZERO,
        fetch: suspend (Int) -> FilePage,
    ) {
        generation++
        job?.cancel()
        this.fetch = fetch
        page = 0
        if (!keepFiles) {
            files = emptyList()
            total = 0
        }
        request(more = false, delayMillis = delayMillis)
    }

    fun loadMore() {
        if (loading || files.size >= total || page == 0) {
            return
        }
        request(more = true)
    }

    private fun request(more: Boolean, delayMillis: Duration = Duration.ZERO) {
        val fetch = fetch ?: return
        error = null
        val version = generation
        val targetPage = if (more) page + 1 else 1
        loadState = if (more) FileLoadState.LOADING_MORE else FileLoadState.REFRESHING
        job = scope.launch {
            try {
                if (delayMillis > Duration.ZERO) {
                    delay(delayMillis)
                }
                val result = fetch(targetPage)
                ensureActive()
                if (version != generation) return@launch
                files = if (more) {
                    (files + result.files).distinctBy { it.id }
                } else {
                    result.files
                }
                total = result.total
                page = targetPage
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (version == generation) {
                    error = e
                    onFailure(e)
                }
            } finally {
                if (version == generation) {
                    loadState = FileLoadState.IDLE
                }
            }
        }
    }
}

/** Search never changes the directory listing. Each edit invalidates its previous request. */
@Stable
class FileSearch(
    scope: CoroutineScope,
    onFailure: (Exception) -> Unit,
    private val fetch: suspend (String, Int) -> FilePage,
) {
    val results = FileListing(scope, onFailure)
    var query by mutableStateOf("")
        private set

    var active by mutableStateOf(false)
        private set

    fun open() {
        active = true
    }

    fun close() {
        active = false
        query = ""
        results.clear()
    }

    fun updateQuery(value: String) {
        if (query == value) return
        query = value
        refresh()
    }

    fun refresh() {
        val search = query.trim()
        if (!active || search.isEmpty()) {
            results.clear()
        } else {
            results.refresh(delayMillis = 300.milliseconds) { page ->
                fetch(search, page)
            }
        }
    }
}
