package cn.edu.szpu.istudy.pan.android

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    private val vm: DriveViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CookieManager.getInstance().setAcceptCookie(true)
        if (savedInstanceState == null) {
            vm.receiveSharedFiles(extractSharedFileUris(intent))
        }
        setContent {
            PanTheme {
                DriveApp(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.receiveSharedFiles(extractSharedFileUris(intent))
    }
}

@DrawableRes
fun fileIconResource(f: CloudFile): Int =
    if (f.folder) {
        R.drawable.ic_folder
    } else when (f.name.substringAfterLast('.').lowercase()) {
        "png",
        "jpg",
        "jpeg",
        "webp",
        "gif" -> R.drawable.ic_image

        "mp4",
        "mov",
        "mkv" -> R.drawable.ic_movie

        "mp3",
        "wav",
        "flac" -> R.drawable.ic_music_note

        "zip",
        "rar",
        "7z" -> R.drawable.ic_inventory_2

        else -> R.drawable.ic_draft
    }

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun DriveApp(
    vm: DriveViewModel = viewModel(),
    onMoveToBackground: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val moveToBackground: () -> Unit = onMoveToBackground ?: {
        context.findActivity()?.moveTaskToBack(true)
    }
    val shareChooserTitle = stringResource(R.string.share_chooser)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var web by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<CloudFile?>(null) }
    var actionTargets by remember { mutableStateOf<List<CloudFile>>(emptyList()) }
    var dialog by remember { mutableStateOf<DriveDialog?>(null) }
    var input by remember { mutableStateOf("") }
    var pendingDownload by remember { mutableStateOf<CloudFile?>(null) }
    var pendingZipFiles by remember { mutableStateOf<List<CloudFile>>(emptyList()) }
    var pendingZipName by remember { mutableStateOf("") }
    var pendingTreeFiles by remember { mutableStateOf<List<CloudFile>>(emptyList()) }
    var destination by remember { mutableStateOf<Folder?>(null) }
    var moveFolders by remember { mutableStateOf(emptyList<CloudFile>()) }
    var movePath by remember { mutableStateOf(emptyList<Folder>()) }
    var moveLoading by remember { mutableStateOf(false) }
    var protectedShare by remember { mutableStateOf(true) }
    val filesScroll = rememberLazyListState()
    val transfersScroll = rememberLazyListState()
    val accountScroll = rememberLazyListState()
    val welcomeScroll = rememberScrollState()
    val searchUi = rememberFileSearchUiState(vm.search)
    val scrolled by remember {
        derivedStateOf {
            when {
                !vm.loggedIn -> welcomeScroll.value > 0
                tab == 1 -> transfersScroll.canScrollBackward
                tab == 2 -> accountScroll.canScrollBackward
                else -> filesScroll.canScrollBackward
            }
        }
    }
    val topBarColor = driveTopBarColor(scrolled)
    LaunchedEffect(vm.loggedIn) {
        if (!vm.loggedIn) {
            web = null
            dialog = null
            searchUi.text.clearText()
            searchUi.close()
        }
    }
    LaunchedEffect(vm.loggedIn, vm.pendingShareUris) {
        if (vm.loggedIn && vm.pendingShareUris.isNotEmpty()) {
            val root = vm.repository.session?.root ?: return@LaunchedEffect
            web = null
            searchUi.text.clearText()
            searchUi.close()
            tab = 0
            destination = Folder(root)
            movePath = listOf(destination!!)
            dialog = DriveDialog.SHARE_UPLOAD
        }
    }
    LaunchedEffect(vm.parent) { filesScroll.scrollToItem(0) }
    LaunchedEffect(tab) {
        if (tab != 0) vm.selection.clear()
    }
    LaunchedEffect(vm.search.active) {
        if (vm.search.active) vm.selection.clear()
    }
    LaunchedEffect(vm.files) {
        vm.selection.retainAvailable(vm.files)
    }
    fun openFile(file: CloudFile) {
        if (file.folder) {
            searchUi.text.clearText()
            searchUi.close()
            vm.open(file)
        } else if (file.preview.isNotBlank()) {
            web = file.preview
        } else {
            selected = file
            dialog = DriveDialog.ACTIONS
        }
    }

    val snackbar = remember { SnackbarHostState() }
    val upload =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
            it.forEach(vm::upload)
        }
    val download =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            val f = pendingDownload
            if (uri != null && f != null) {
                vm.selection.clear()
                vm.download(f, uri)
            }
            pendingDownload = null
        }
    val batchZipDownload =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip")
        ) { uri ->
            val files = pendingZipFiles
            val name = pendingZipName
            if (uri != null && files.isNotEmpty()) {
                vm.downloadBatch(files, uri, name)
            }
            pendingZipFiles = emptyList()
            pendingZipName = ""
        }
    val batchTreeDownload =
        rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocumentTree()
        ) { uri ->
            val files = pendingTreeFiles
            if (uri != null && files.isNotEmpty()) {
                vm.downloadToTree(files, uri)
            }
            pendingTreeFiles = emptyList()
        }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it.resolve(context))
            vm.message = null
        }
    }
    LaunchedEffect(dialog, destination) {
        if ((dialog == DriveDialog.MOVE || dialog == DriveDialog.SHARE_UPLOAD) && destination != null) {
            moveLoading = true
            try {
                val folders = vm.repository.folders(destination!!.id)
                moveFolders =
                    if (dialog == DriveDialog.MOVE) {
                        val excluded = actionTargets.mapTo(HashSet()) { it.id }
                        folders.filter { it.id !in excluded }
                    } else {
                        folders
                    }
            } catch (e: Exception) {
                vm.failure(e)
            } finally {
                moveLoading = false
            }
        }
    }
    val webAddress = if (vm.loginOpen) {
        schoolLoginUrl
    } else {
        web.takeIf { vm.loggedIn }
    }

    fun closeWeb() {
        if (vm.loginOpen) {
            vm.closeLogin()
        } else {
            web = null
        }
    }
    val activeTransferCount = vm.activeTransferCount
    LaunchedEffect(activeTransferCount, dialog) {
        if (dialog == DriveDialog.EXIT_TRANSFERS && activeTransferCount == 0) {
            dialog = null
        }
    }
    val backAction = resolveDriveBackAction(
        webOpen = webAddress != null,
        loggedIn = vm.loggedIn,
        tab = tab,
        selectionActive = vm.selection.active,
        canGoFolderBack = vm.folders.size > 1,
        activeTransferCount = activeTransferCount,
    )
    BackHandler(backAction != DriveBackAction.SYSTEM_BACK) {
        when (backAction) {
            DriveBackAction.CLOSE_WEB -> closeWeb()
            DriveBackAction.CLEAR_SELECTION -> vm.selection.clear()
            DriveBackAction.FOLDER_BACK -> vm.back()
            DriveBackAction.CONFIRM_EXIT_TRANSFERS -> dialog = DriveDialog.EXIT_TRANSFERS
            DriveBackAction.SYSTEM_BACK -> Unit
        }
    }
    if (webAddress != null) {
        var webScrolled by remember(webAddress) { mutableStateOf(false) }
        val webBarColor = driveTopBarColor(webScrolled)
        Scaffold(
            topBar = {
                DriveTopBar(
                    color = webBarColor,
                    title = {
                        Text(
                            if (vm.loggedIn) {
                                stringResource(R.string.preview_title)
                            } else {
                                stringResource(R.string.login)
                            }
                        )
                    },
                    navigationIcon = {
                        TooltipIconButton(
                            label = stringResource(R.string.back),
                            icon = R.drawable.ic_arrow_back,
                            onClick = ::closeWeb,
                        )
                    },
                )
            }
        ) { padding ->
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
            ) {
                if (vm.loginOpen) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = vm.rememberLogin,
                                role = Role.Checkbox,
                                onValueChange = { vm.rememberLogin = it },
                            )
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(checked = vm.rememberLogin, onCheckedChange = null)
                        Text(stringResource(R.string.remember_login))
                    }
                }
                key(webAddress) {
                    TrustedWebView(
                        webAddress,
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        isLogin = vm.loginOpen,
                        onLogin = vm::login,
                        onError = { vm.message = it },
                        onScrollChanged = { webScrolled = it },
                        takeSavedCredentials = vm::takeSavedLogin,
                    )
                }
            }
        }
        return
    }
    val fileBrowserState = FileBrowserState(
        folderName = vm.folders.last().name,
        canGoBack = vm.folders.size > 1,
        filter = vm.filter,
        sort = vm.sort,
        files = vm.files,
        total = vm.total,
        loading = vm.loading,
        loadingMore = vm.loadingMore,
        selectedIds = vm.selection.selectedIds,
        selectionMode = vm.selection.active,
    )
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (vm.loggedIn && tab == 0) {
                FileBrowserTopBar(
                    state = fileBrowserState,
                    color = topBarColor,
                    onBack = { vm.back() },
                    onSort = vm::sort,
                    onClearSelection = vm.selection::clear,
                    onToggleSelectAll = { vm.selection.toggleSelectAll(vm.files) },
                    onDownloadSelected = {
                        val targets = vm.selection.selectedFiles(vm.files)
                        if (targets.isEmpty()) return@FileBrowserTopBar
                        if (targets.size == 1 && !targets.first().folder) {
                            val f = targets.first()
                            pendingDownload = f
                            download.launch(f.name)
                        } else {
                            actionTargets = targets
                            dialog = DriveDialog.BATCH_DOWNLOAD
                        }
                    },
                    onMoveSelected = {
                        val targets = vm.selection.selectedFiles(vm.files)
                        val root = vm.repository.session?.root ?: return@FileBrowserTopBar
                        if (targets.isEmpty()) return@FileBrowserTopBar
                        actionTargets = targets
                        destination = Folder(root)
                        movePath = listOf(destination!!)
                        dialog = DriveDialog.MOVE
                    },
                    onShareSelected = {
                        val targets = vm.selection.selectedFiles(vm.files)
                        if (targets.isEmpty()) return@FileBrowserTopBar
                        actionTargets = targets
                        dialog = DriveDialog.SHARE
                    },
                    onDeleteSelected = {
                        val targets = vm.selection.selectedFiles(vm.files)
                        if (targets.isEmpty()) return@FileBrowserTopBar
                        actionTargets = targets
                        dialog = DriveDialog.DELETE
                    },
                    working = vm.working,
                )
            } else {
                DriveTopBar(
                    color = topBarColor,
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                ImageVector.vectorResource(R.drawable.ic_cloud),
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(stringResource(R.string.brand_name), fontWeight = FontWeight.Bold)
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (vm.loggedIn) {
                ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    listOf(
                        R.string.tab_files to R.drawable.ic_folder,
                        R.string.tab_transfers to R.drawable.ic_swap_vert,
                        R.string.tab_account to R.drawable.ic_person,
                    )
                        .forEachIndexed { index, [name, icon] ->
                            ShortNavigationBarItem(
                                selected = tab == index,
                                onClick = { tab = index },
                                icon = {
                                    Icon(ImageVector.vectorResource(icon), stringResource(name))
                                },
                                label = { Text(stringResource(name)) },
                            )
                        }
                }
            }
        },
        floatingActionButton = {
            if (vm.loggedIn && tab == 0 && !vm.selection.active)
                ExtendedFloatingActionButton(
                    onClick = { dialog = DriveDialog.ADD },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = { Icon(ImageVector.vectorResource(R.drawable.ic_add), null) },
                    text = { Text(stringResource(R.string.add_file)) },
                )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            if (vm.working && (!vm.loggedIn || tab != 0)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            when {
                !vm.loggedIn ->
                    Welcome(scrollState = welcomeScroll, login = vm::openLogin)

                tab == 1 -> TransfersScreen(vm.transfers, transfersScroll, onCancel = vm::cancelTransfer)
                tab == 2 ->
                    AccountScreen(
                        vm.repository.session?.puid.orEmpty(),
                        vm.working,
                        accountScroll,
                    ) {
                        dialog = DriveDialog.LOGOUT
                    }

                else ->
                    FileBrowser(
                        state = fileBrowserState,
                        onRefresh = vm::reload,
                        onFilter = vm::category,
                        onLoadMore = { vm.refresh(true) },
                        onOpen = ::openFile,
                        listState = filesScroll,
                        headerColor = topBarColor,
                        working = vm.working,
                        searchBar = {
                            SearchBar(
                                state = searchUi.bar,
                                inputField = { FileSearchInput(searchUi) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        onMore = { file ->
                            selected = file
                            dialog = DriveDialog.ACTIONS
                        },
                        onToggleSelect = { file -> vm.selection.toggle(file.id) },
                        onLongSelect = { file -> vm.selection.toggle(file.id) },
                    )
            }
        }
    }
    if (vm.loggedIn && tab == 0) {
        FileSearchResults(
            ui = searchUi,
            search = vm.search,
            onOpen = ::openFile,
            onMore = { file ->
                selected = file
                dialog = DriveDialog.ACTIONS
            },
        )
    }
    fun dismiss() {
        dialog = null
    }
    when (dialog) {
        null -> Unit
        DriveDialog.ADD ->
            DriveActionSheet(stringResource(R.string.add_title), ::dismiss) {
                SheetAction(
                    stringResource(R.string.upload_file),
                    onClick = {
                        dismiss()
                        upload.launch(arrayOf("*/*"))
                    },
                    enabled = !vm.working,
                    icon = R.drawable.ic_upload,
                )
                SheetAction(
                    stringResource(R.string.new_folder),
                    onClick = {
                        input = ""
                        dialog = DriveDialog.NEW_FOLDER
                    },
                    enabled = !vm.working,
                    icon = R.drawable.ic_create_new_folder,
                )
            }

        DriveDialog.ACTIONS ->
            selected?.let { file ->
                DriveActionSheet(file.name, ::dismiss) {
                    if (vm.search.active) {
                        SearchResultFolderAction(file, enabled = !vm.working) { result ->
                            dismiss()
                            searchUi.text.clearText()
                            searchUi.close()
                            filesScroll.requestScrollToItem(0)
                            vm.openContainingFolder(result)
                        }
                    }
                    if (!vm.search.active) {
                        SheetAction(
                            stringResource(R.string.multi_select),
                            onClick = {
                                dismiss()
                                vm.selection.select(file.id)
                            },
                            enabled = !vm.working,
                            icon = R.drawable.ic_checklist,
                        )
                    }
                    if (!file.folder) {
                        SheetAction(
                            stringResource(R.string.download_file),
                            onClick = {
                                dismiss()
                                pendingDownload = file
                                download.launch(file.name)
                            },
                            enabled = !vm.working,
                            icon = R.drawable.ic_file_download,
                        )
                    }
                    SheetAction(
                        stringResource(R.string.rename),
                        onClick = {
                            input = file.name
                            dialog = DriveDialog.RENAME
                        },
                        enabled = !vm.working,
                        icon = R.drawable.ic_drive_file_rename_outline,
                    )
                    SheetAction(
                        stringResource(R.string.move_action),
                        onClick = {
                            actionTargets = listOf(file)
                            destination = Folder(vm.repository.session!!.root)
                            movePath = listOf(destination!!)
                            dialog = DriveDialog.MOVE
                        },
                        enabled = !vm.working,
                        icon = R.drawable.ic_drive_file_move,
                    )
                    SheetAction(
                        if (file.pinned) {
                            stringResource(R.string.unpin)
                        } else {
                            stringResource(R.string.pin)
                        },
                        onClick = {
                            dismiss()
                            vm.operation(uiText(R.string.pin_updated)) {
                                vm.repository.pin(vm.parent, file)
                            }
                        },
                        enabled = !vm.working,
                        icon = if (file.pinned) R.drawable.ic_keep_off else R.drawable.ic_push_pin,
                    )
                    SheetAction(
                        stringResource(R.string.create_share),
                        onClick = {
                            actionTargets = listOf(file)
                            dialog = DriveDialog.SHARE
                        },
                        enabled = !vm.working,
                        icon = R.drawable.ic_share,
                    )
                    SheetAction(
                        stringResource(R.string.delete),
                        onClick = {
                            actionTargets = listOf(file)
                            dialog = DriveDialog.DELETE
                        },
                        enabled = !vm.working,
                        icon = R.drawable.ic_delete_outline,
                        destructive = true,
                    )
                }
            }

        DriveDialog.NEW_FOLDER,
        DriveDialog.RENAME ->
            AlertDialog(
                onDismissRequest = { dismiss() },
                title = { Text(stringResource(requireNotNull(dialog).title)) },
                text = {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.name_label)) },
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = input.isNotBlank() && '/' !in input && !vm.working,
                        onClick = {
                            val name = input.trim()
                            val rename = dialog == DriveDialog.RENAME
                            dismiss()
                            vm.operation(uiText(R.string.saved)) {
                                if (rename) {
                                    vm.repository.rename(selected!!, name)
                                } else {
                                    vm.repository.mkdir(vm.parent, name)
                                }
                            }
                        },
                    ) {
                        Text(stringResource(R.string.save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dismiss() }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )

        DriveDialog.DELETE ->
            AlertDialog(
                onDismissRequest = { dismiss() },
                title = { Text(stringResource(R.string.delete_title)) },
                text = {
                    Text(
                        if (actionTargets.size > 1) {
                            pluralStringResource(
                                R.plurals.delete_batch_message,
                                actionTargets.size,
                                actionTargets.size,
                            )
                        } else {
                            stringResource(
                                R.string.delete_message,
                                actionTargets.firstOrNull()?.name.orEmpty(),
                            )
                        }
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = actionTargets.isNotEmpty() && !vm.working,
                        onClick = {
                            val targets = actionTargets
                            dismiss()
                            vm.operation(uiText(R.string.deleted)) { vm.repository.delete(targets) }
                        }
                    ) {
                        Text(
                            stringResource(R.string.delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dismiss() }) { Text(stringResource(R.string.cancel)) }
                },
            )

        DriveDialog.MOVE ->
            FolderPickerDialog(
                title =
                    stringResource(
                        R.string.move_title,
                        destination?.name ?: stringResource(R.string.all_files),
                    ),
                canGoBack = movePath.size > 1,
                loading = moveLoading,
                folders = moveFolders,
                confirmLabel = stringResource(R.string.move_here),
                confirmEnabled = !moveLoading &&
                    !vm.working &&
                    actionTargets.isNotEmpty() &&
                    destination?.id != vm.parent,
                onBack = {
                    movePath = movePath.dropLast(1)
                    destination = movePath.last()
                },
                onOpenFolder = { (val id, val name) ->
                    destination = Folder(id, name)
                    movePath = movePath + destination!!
                },
                onConfirm = {
                    val targets = actionTargets
                    val dest = destination!!.id
                    dismiss()
                    vm.operation(uiText(R.string.moved)) { vm.repository.move(targets, dest) }
                },
                onDismiss = ::dismiss,
            )

        DriveDialog.SHARE_UPLOAD ->
            FolderPickerDialog(
                title = stringResource(
                    R.string.upload_to_title,
                    destination?.name ?: stringResource(R.string.all_files),
                ),
                subtitle = pluralStringResource(
                    R.plurals.share_upload_count,
                    vm.pendingShareUris.size,
                    vm.pendingShareUris.size,
                ),
                canGoBack = movePath.size > 1,
                loading = moveLoading,
                folders = moveFolders,
                confirmLabel = stringResource(R.string.upload_here),
                confirmEnabled = !moveLoading &&
                        !vm.working &&
                        destination != null &&
                        vm.pendingShareUris.isNotEmpty(),
                onBack = {
                    movePath = movePath.dropLast(1)
                    destination = movePath.last()
                },
                onOpenFolder = { (val id, val name) ->
                    destination = Folder(id, name)
                    movePath = movePath + destination!!
                },
                onConfirm = {
                    val dest = destination!!.id
                    dismiss()
                    tab = 0
                    vm.uploadSharedFiles(dest)
                },
                onDismiss = {
                    dismiss()
                    vm.clearPendingShare()
                },
            )

        DriveDialog.SHARE ->
            AlertDialog(
                onDismissRequest = { dismiss() },
                title = { Text(stringResource(R.string.create_share)) },
                text = {
                    Column {
                        Text(pluralStringResource(R.plurals.share_valid_days, 7, 7))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = protectedShare,
                                onCheckedChange = { protectedShare = it },
                            )
                            Text(stringResource(R.string.share_password))
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = actionTargets.isNotEmpty() && !vm.working,
                        onClick = {
                            val targets = actionTargets
                            dismiss()
                            vm.share(targets, protectedShare) { text ->
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND)
                                            .setType("text/plain")
                                            .putExtra(Intent.EXTRA_TEXT, text),
                                        shareChooserTitle,
                                    )
                                )
                            }
                        },
                    ) {
                        Text(stringResource(R.string.share_create_send))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dismiss() }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )

        DriveDialog.BATCH_DOWNLOAD -> {
            val targets = actionTargets
            val folderCount = targets.count { it.folder }
            val regularCount = targets.size - folderCount
            BatchDownloadDialog(
                regularFileCount = regularCount,
                folderCount = folderCount,
                enabled = !vm.working && targets.isNotEmpty(),
                onDownloadZip = {
                    dismiss()
                    val zipName = "yunyu_${System.currentTimeMillis()}.zip"
                    vm.checkBatchDownloadable(targets) {
                        pendingZipFiles = targets
                        pendingZipName = zipName
                        batchZipDownload.launch(zipName)
                    }
                },
                onDownloadIndividually = {
                    dismiss()
                    pendingTreeFiles = targets
                    batchTreeDownload.launch(null)
                },
                onDismiss = ::dismiss,
            )
        }

        DriveDialog.LOGOUT ->
            AlertDialog(
                onDismissRequest = { dismiss() },
                title = { Text(stringResource(R.string.logout_title)) },
                text = { Text(stringResource(R.string.logout_message)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            dismiss()
                            vm.logout()
                        }
                    ) {
                        Text(stringResource(R.string.logout))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dismiss() }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )

        DriveDialog.EXIT_TRANSFERS ->
            ExitTransfersDialog(
                activeTransferCount = activeTransferCount,
                onConfirmExit = {
                    dismiss()
                    moveToBackground()
                },
                onDismiss = ::dismiss,
            )
    }
}

internal enum class DriveBackAction {
    CLOSE_WEB,
    CLEAR_SELECTION,
    FOLDER_BACK,
    CONFIRM_EXIT_TRANSFERS,
    SYSTEM_BACK,
}

internal fun resolveDriveBackAction(
    webOpen: Boolean,
    loggedIn: Boolean,
    tab: Int,
    selectionActive: Boolean,
    canGoFolderBack: Boolean,
    activeTransferCount: Int,
): DriveBackAction = when {
    webOpen -> DriveBackAction.CLOSE_WEB
    loggedIn && tab == 0 && selectionActive -> DriveBackAction.CLEAR_SELECTION
    loggedIn && tab == 0 && canGoFolderBack -> DriveBackAction.FOLDER_BACK
    activeTransferCount > 0 -> DriveBackAction.CONFIRM_EXIT_TRANSFERS
    else -> DriveBackAction.SYSTEM_BACK
}

@Composable
internal fun ExitTransfersDialog(
    activeTransferCount: Int,
    onConfirmExit: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.exit_transfers_title)) },
        text = {
            Text(
                pluralStringResource(
                    R.plurals.exit_transfers_message,
                    activeTransferCount,
                    activeTransferCount,
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmExit) {
                Text(stringResource(R.string.exit_app))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
internal fun FolderPickerDialog(
    title: String,
    canGoBack: Boolean,
    loading: Boolean,
    folders: List<CloudFile>,
    confirmLabel: String,
    confirmEnabled: Boolean,
    onBack: () -> Unit,
    onOpenFolder: (CloudFile) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) {
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                if (canGoBack) {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.back_parent))
                    }
                }
                if (loading) {
                    CircularProgressIndicator()
                }
                folders.forEach { f ->
                    TextButton(onClick = { onOpenFolder(f) }) {
                        Icon(ImageVector.vectorResource(R.drawable.ic_folder), null)
                        Text(f.name, Modifier.padding(start = 8.dp))
                    }
                }
                if (!loading && folders.isEmpty()) {
                    Text(stringResource(R.string.no_subfolders))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = confirmEnabled, onClick = onConfirm) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun BatchDownloadDialog(
    regularFileCount: Int,
    folderCount: Int,
    enabled: Boolean,
    onDownloadZip: () -> Unit,
    onDownloadIndividually: () -> Unit,
    onDismiss: () -> Unit,
) {
    val individualEnabled = enabled && regularFileCount > 0
    val individualSubtitle = when {
        regularFileCount == 0 -> stringResource(R.string.batch_download_individual_no_files)
        folderCount > 0 -> pluralStringResource(
            R.plurals.batch_download_individual_skip_folders,
            folderCount,
            folderCount,
        )
        else -> stringResource(R.string.batch_download_individual_detail)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.batch_download_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BatchDownloadOption(
                    icon = R.drawable.ic_inventory_2,
                    title = stringResource(R.string.batch_download_zip),
                    subtitle = stringResource(R.string.batch_download_zip_detail),
                    enabled = enabled,
                    onClick = onDownloadZip,
                )
                BatchDownloadOption(
                    icon = R.drawable.ic_folder_open,
                    title = stringResource(R.string.batch_download_individual),
                    subtitle = individualSubtitle,
                    enabled = individualEnabled,
                    onClick = onDownloadIndividually,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun BatchDownloadOption(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = if (enabled) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(ImageVector.vectorResource(icon), null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    },
                )
            }
        }
    }
}
