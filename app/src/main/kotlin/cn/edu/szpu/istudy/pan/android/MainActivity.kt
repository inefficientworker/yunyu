package cn.edu.szpu.istudy.pan.android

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

@Composable
fun DriveApp(vm: DriveViewModel = viewModel()) {
    val context = LocalContext.current
    val shareChooserTitle = stringResource(R.string.share_chooser)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var web by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<CloudFile?>(null) }
    var dialog by remember { mutableStateOf<DriveDialog?>(null) }
    var input by remember { mutableStateOf("") }
    var pendingDownload by remember { mutableStateOf<CloudFile?>(null) }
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
                vm.download(f, uri)
            }
            pendingDownload = null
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
                        folders.filter { it.id != selected?.id }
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
    BackHandler(webAddress != null || (vm.loggedIn && tab == 0 && vm.folders.size > 1)) {
        if (webAddress != null) {
            closeWeb()
        } else {
            vm.back()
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
            if (vm.loggedIn && tab == 0)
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
                        onClick = { dialog = DriveDialog.SHARE },
                        enabled = !vm.working,
                        icon = R.drawable.ic_share,
                    )
                    SheetAction(
                        stringResource(R.string.delete),
                        onClick = { dialog = DriveDialog.DELETE },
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
                text = { Text(stringResource(R.string.delete_message, selected?.name.orEmpty())) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val f = selected!!
                            dismiss()
                            vm.operation(uiText(R.string.deleted)) { vm.repository.delete(f) }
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
                confirmEnabled = !moveLoading && !vm.working && destination?.id != vm.parent,
                onBack = {
                    movePath = movePath.dropLast(1)
                    destination = movePath.last()
                },
                onOpenFolder = { (val id, val name) ->
                    destination = Folder(id, name)
                    movePath = movePath + destination!!
                },
                onConfirm = {
                    val f = selected!!
                    val dest = destination!!.id
                    dismiss()
                    vm.operation(uiText(R.string.moved)) { vm.repository.move(f, dest) }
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
                        enabled = !vm.working,
                        onClick = {
                            val f = selected!!
                            dismiss()
                            vm.share(f, protectedShare) { text ->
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
    }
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
