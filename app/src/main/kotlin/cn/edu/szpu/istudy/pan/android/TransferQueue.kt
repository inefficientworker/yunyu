package cn.edu.szpu.istudy.pan.android

import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal const val MAX_CONCURRENT_TRANSFERS_PER_DIRECTION = 3

data class TransferProgress(val transferred: Long = 0, val total: Long = -1)

typealias ProgressCallback = (Long, Long) -> Unit

data class Transfer(
    val id: Long,
    val name: UiText,
    val status: UiText,
    val cancellable: Boolean = false,
    val running: Boolean = false,
    val progress: StateFlow<TransferProgress> = MutableStateFlow(TransferProgress()),
    val upload: Boolean = false,
)

/**
 * Session-scoped tasks with independent upload and download concurrency limits.
 * Transfers run in the ViewModel lifecycle with no background resumption across process death;
 * clear() cancels active jobs so stale completions cannot write back into a new session.
 */
class TransferQueue(
    private val scope: CoroutineScope,
    private val onComplete: (Transfer) -> Unit,
    private val onFailure: (Exception) -> Unit,
) {
    val transfers = mutableStateListOf<Transfer>()
    private val uploads = Semaphore(MAX_CONCURRENT_TRANSFERS_PER_DIRECTION)
    private val downloads = Semaphore(MAX_CONCURRENT_TRANSFERS_PER_DIRECTION)
    private val jobs = mutableMapOf<Long, Job>()
    private var nextId = 0L

    fun add(
        name: UiText,
        upload: Boolean,
        resolveName: (suspend () -> String)? = null,
        action: suspend (ProgressCallback) -> Unit,
    ) {
        val id = nextId++
        val progress = MutableStateFlow(TransferProgress())
        transfers.add(
            Transfer(
                id,
                name,
                uiText(R.string.transfer_queued),
                cancellable = true,
                progress = progress,
                upload = upload,
            )
        )
        val job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    resolveName?.let { rename(id, it()) }
                    val permits = if (upload) uploads else downloads
                    permits.withPermit {
                        update(id, uiText(R.string.transfer_running), true)
                        action { bytes, total -> progress.value = TransferProgress(bytes, total) }
                    }
                    ensureActive()
                    val completed = update(id, uiText(R.string.transfer_done))
                    if (completed != null) {
                        onComplete(completed)
                    }
                } catch (e: CancellationException) {
                    update(id, uiText(R.string.transfer_cancelled))
                    throw e
                } catch (e: Exception) {
                    // Cancelling an active OkHttp call surfaces as IOException("Socket closed")
                    // rather than CancellationException; avoid overwriting cancelled state.
                    if (!isActive) {
                        update(id, uiText(R.string.transfer_cancelled))
                        throw CancellationException("Transfer cancelled", e)
                    }
                    update(id, uiText(R.string.transfer_failed, e.userMessage()))
                    onFailure(e)
                } finally {
                    jobs.remove(id)
                }
            }
        jobs[id] = job
        job.start()
    }

    private fun rename(id: Long, name: String) {
        val index = transfers.indexOfFirst { it.id == id }
        if (index >= 0) {
            transfers[index] = transfers[index].copy(name = UiText.Literal(name))
        }
    }

    fun cancel(id: Long) {
        if (transfers.any { it.id == id && it.cancellable }) {
            update(id, uiText(R.string.transfer_cancelled))
            jobs.remove(id)?.cancel()
        }
    }

    fun clear() {
        jobs.values.toList().forEach { it.cancel() }
        jobs.clear()
        transfers.clear()
    }

    private fun update(id: Long, status: UiText, cancellable: Boolean = false): Transfer? {
        val index = transfers.indexOfFirst { it.id == id }
        if (index < 0) return null
        return transfers[index].copy(status = status, cancellable = cancellable, running = cancellable).also {
            transfers[index] = it
        }
    }
}
