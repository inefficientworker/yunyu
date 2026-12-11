package cn.edu.szpu.istudy.pan.android

import android.app.Application
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

data class Folder(val id: String, val name: String? = null)

class DriveViewModel(app: Application) : AndroidViewModel(app) {
    val repository = PanRepository(app)
    private val credentials = LoginCredentialStore(app)
    private var savedLogin: LoginCredentials? = null
    private var sessionTransition: Job? = null
    private var driveOperation: Job? = null
    private var recoveryAttempted = false

    var loginOpen by mutableStateOf(false)
        private set

    var rememberLogin by mutableStateOf(false)

    var loggedIn by mutableStateOf(repository.session != null)
        private set

    var folders by mutableStateOf(listOf(Folder(repository.session?.root.orEmpty())))
        private set

    val listing = FileListing(viewModelScope, ::failure)
    val search = FileSearch(viewModelScope, ::failure) { query, page ->
        repository.list(parent, query, filter, page, sort)
    }
    val files
        get() = listing.files

    val total
        get() = listing.total

    val loading
        get() = listing.loading

    val loadingMore
        get() = listing.loadingMore

    var filter by mutableStateOf("")
        private set

    var sort by mutableStateOf(FileSort())
        private set

    var working by mutableStateOf(false)
        private set

    var message by mutableStateOf<UiText?>(null)

    var pendingShareUris by mutableStateOf<List<Uri>>(emptyList())
        private set

    private val transferQueue = TransferQueue(
        viewModelScope,
        onComplete = {
            message = uiText(R.string.transfer_complete)
            reload()
        },
        onFailure = ::failure,
    )
    val transfers
        get() = transferQueue.transfers

    val parent
        get() = folders.last().id

    init {
        if (loggedIn) refresh() else recoverLogin()
    }

    fun openLogin() {
        if (sessionTransition?.isActive == true) return
        rememberLogin = false
        loginOpen = true
    }

    fun closeLogin() {
        if (sessionTransition?.isActive == true) return
        closeLoginPage()
    }

    internal fun takeSavedLogin(): LoginCredentials? = savedLogin.also { savedLogin = null }

    internal fun login(session: Session, submitted: LoginCredentials?) {
        if (!loginOpen || sessionTransition?.isActive == true) return
        val saveRequested = rememberLogin
        val toSave = submitted.takeIf { saveRequested }
        sessionTransition = viewModelScope.launch {
            val stored = credentials.replace(toSave)
            message = when {
                saveRequested && (toSave == null || !stored) -> uiText(R.string.error_save_credentials)
                !stored -> uiText(R.string.error_clear_credentials)
                else -> null
            }
            repository.save(session)
            closeLoginPage()
            loggedIn = true
            folders = listOf(Folder(session.root))
            refresh()
        }
    }

    fun logout() {
        if (sessionTransition?.isActive == true) return
        recoveryAttempted = false
        clearPendingShare()
        clearSession()
        closeLoginPage()
        sessionTransition = viewModelScope.launch {
            if (!credentials.replace(null)) {
                message = uiText(R.string.error_clear_credentials)
            }
            WebStorage.getInstance().deleteAllData()
            clearWebCookies()
        }
    }

    private fun closeLoginPage() {
        savedLogin = null
        loginOpen = false
    }

    private fun clearSession() {
        driveOperation?.cancel()
        listing.clear()
        search.close()
        repository.clear()
        loggedIn = false
        folders = listOf(Folder(""))
        filter = ""
        transferQueue.clear()
    }

    private fun recoverLogin() {
        if (recoveryAttempted) return
        sessionTransition = viewModelScope.launch {
            val saved = credentials.load() ?: return@launch
            recoveryAttempted = true
            clearWebCookies()
            savedLogin = saved
            rememberLogin = true
            loginOpen = true
        }
    }

    private suspend fun clearWebCookies() {
        val cookies = CookieManager.getInstance()
        suspendCancellableCoroutine { continuation ->
            cookies.removeAllCookies { continuation.resumeWith(Result.success(Unit)) }
        }
        withContext(Dispatchers.IO) { cookies.flush() }
    }

    fun open(f: CloudFile) {
        folders = folders + Folder(f.id, f.name)
        search.close()
        refresh()
    }

    fun openContainingFolder(file: CloudFile) {
        val destination = file.parentFolder ?: return
        val knownIndex = folders.indexOfFirst {
            it.id == destination.id
        }
        // A search may return a descendant outside the folders already visited.
        // Keep known ancestors; otherwise make the destination reachable from the root.
        folders = if (knownIndex >= 0) {
            folders.take(knownIndex + 1)
        } else {
            listOf(folders.first(), destination)
        }
        filter = ""
        search.close()
        refresh()
    }

    fun back() {
        if (folders.size > 1) {
            folders = folders.dropLast(1)
            search.close()
            refresh()
        }
    }

    fun category(value: String) {
        filter = value
        refresh()
    }

    fun sort(value: FileSort) {
        if (sort == value) return
        sort = value
        refresh()
    }

    fun refresh(more: Boolean = false) {
        if (more) listing.loadMore() else load(keepFiles = false)
    }

    fun reload() = load(keepFiles = true)

    private fun load(keepFiles: Boolean) {
        val folder = parent
        val type = filter
        val order = sort
        listing.refresh(keepFiles = keepFiles) { page ->
            repository.list(folder, "", type, page, order).also { recoveryAttempted = false }
        }
        search.refresh()
    }

    internal fun failure(e: Exception) {
        if (e is CancellationException) throw e
        if (e is SessionExpired) {
            if (!loggedIn) return
            clearSession()
            recoverLogin()
        }
        message = e.userMessage()
    }

    fun operation(success: UiText, action: suspend () -> Unit) {
        if (working || !loggedIn) return
        driveOperation = viewModelScope.launch {
            working = true
            try {
                action()
                message = success
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure(e)
            } finally {
                working = false
            }
        }
    }

    fun share(f: CloudFile, password: Boolean, result: (String) -> Unit) {
        if (working || !loggedIn) return
        driveOperation = viewModelScope.launch {
            working = true
            try {
                result(repository.share(f, password))
            } catch (e: Exception) {
                failure(e)
            } finally {
                working = false
            }
        }
    }

    fun cancelTransfer(id: Long) = transferQueue.cancel(id)

    fun receiveSharedFiles(uris: List<Uri>?) {
        if (uris == null) return
        if (uris.isEmpty()) {
            message = uiText(R.string.share_upload_unsupported)
            return
        }
        pendingShareUris = uris
        if (!loggedIn) {
            message = uiText(R.string.share_upload_login_required)
        }
    }

    fun clearPendingShare() {
        pendingShareUris = emptyList()
    }

    fun upload(uri: Uri, folderId: String = parent) {
        if (!loggedIn) return
        transferQueue.add(
            uiText(R.string.upload_file),
            upload = true,
            resolveName = { repository.uploadName(uri) },
        ) { progress ->
            repository.upload(uri, folderId, progress)
        }
    }

    fun uploadSharedFiles(folderId: String) {
        val uris = pendingShareUris
        if (!loggedIn || uris.isEmpty()) return
        pendingShareUris = emptyList()
        uris.forEach { upload(it, folderId) }
        message = uiPlural(R.plurals.share_upload_queued, uris.size, uris.size)
    }

    fun download(f: CloudFile, uri: Uri) {
        if (!loggedIn) return
        val folder = parent
        transferQueue.add(UiText.Literal(f.name), upload = false) { progress ->
            repository.download(f, folder, uri, progress)
        }
    }
}
