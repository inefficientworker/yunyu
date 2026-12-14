@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package cn.edu.szpu.istudy.pan.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
private fun ScreenHeading(title: String, subtitle: String? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineLarge)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

data class FileBrowserState(
    val folderName: String? = null,
    val canGoBack: Boolean = false,
    val filter: String = "",
    val sort: FileSort = FileSort(),
    val files: List<CloudFile> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val selectionMode: Boolean = selectedIds.isNotEmpty(),
) {
    val selectedCount: Int
        get() = selectedIds.size

    val allSelected: Boolean
        get() = files.isNotEmpty() && files.all { it.id in selectedIds }
}

@Composable
fun FileBrowserTopBar(
    state: FileBrowserState,
    color: Color,
    onBack: () -> Unit,
    onSort: (FileSort) -> Unit,
    onClearSelection: () -> Unit = {},
    onToggleSelectAll: () -> Unit = {},
    onDownloadSelected: () -> Unit = {},
    onMoveSelected: () -> Unit = {},
    onShareSelected: () -> Unit = {},
    onDeleteSelected: () -> Unit = {},
    working: Boolean = false,
) {
    if (state.selectionMode) {
        DriveTopBar(
            color = color,
            title = {
                Text(
                    pluralStringResource(
                        R.plurals.selected_file_count,
                        state.selectedCount,
                        state.selectedCount,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                TooltipIconButton(
                    label = stringResource(R.string.exit_selection),
                    icon = R.drawable.ic_close,
                    onClick = onClearSelection,
                )
            },
            actions = {
                val hasSelection = state.selectedCount > 0
                TooltipIconButton(
                    label = stringResource(
                        if (state.allSelected) R.string.deselect_all else R.string.select_all
                    ),
                    icon = if (state.allSelected) R.drawable.ic_deselect else R.drawable.ic_select_all,
                    onClick = onToggleSelectAll,
                    enabled = state.files.isNotEmpty(),
                )
                TooltipIconButton(
                    label = stringResource(R.string.download_file),
                    icon = R.drawable.ic_file_download,
                    onClick = onDownloadSelected,
                    enabled = !working && hasSelection,
                )
                SelectionOverflowMenu(
                    enabled = !working && hasSelection,
                    onMove = onMoveSelected,
                    onShare = onShareSelected,
                    onDelete = onDeleteSelected,
                )
            },
        )
        return
    }
    DriveTopBar(
        color = color,
        title = {
            Column {
                Text(
                    state.folderName ?: stringResource(R.string.all_files),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.item_count, state.total, state.total),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        navigationIcon = {
            if (state.canGoBack) {
                TooltipIconButton(
                    label = stringResource(R.string.parent_folder),
                    icon = R.drawable.ic_arrow_back,
                    onClick = onBack,
                )
            }
        },
        actions = { FileSortMenu(state.sort, onSort) },
    )
}

@Composable
private fun SelectionOverflowMenu(
    enabled: Boolean,
    onMove: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        TooltipIconButton(
            label = stringResource(R.string.more_actions),
            icon = R.drawable.ic_more_vert,
            onClick = { expanded = true },
            enabled = enabled,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.move_action)) },
                leadingIcon = {
                    Icon(ImageVector.vectorResource(R.drawable.ic_drive_file_move), null)
                },
                enabled = enabled,
                onClick = {
                    expanded = false
                    onMove()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.create_share)) },
                leadingIcon = {
                    Icon(ImageVector.vectorResource(R.drawable.ic_share), null)
                },
                enabled = enabled,
                onClick = {
                    expanded = false
                    onShare()
                },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                leadingIcon = {
                    Icon(
                        ImageVector.vectorResource(R.drawable.ic_delete_outline),
                        null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                enabled = enabled,
                onClick = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun FileSortMenu(sort: FileSort, onSort: (FileSort) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        TooltipIconButton(
            label = stringResource(R.string.sort),
            icon = R.drawable.ic_sort,
            onClick = { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            FileSortField.entries.forEach { field ->
                SortMenuItem(field.label, sort.field == field) {
                    expanded = false
                    onSort(sort.copy(field = field))
                }
            }
            HorizontalDivider()
            listOf(true to R.string.sort_ascending, false to R.string.sort_descending).forEach { [ascending, label] ->
                SortMenuItem(label, sort.ascending == ascending) {
                    expanded = false
                    onSort(sort.copy(ascending = ascending))
                }
            }
        }
    }
}

@Composable
private fun SortMenuItem(label: Int, isSelected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        onClick = onClick,
        leadingIcon = { RadioButton(selected = isSelected, onClick = null) },
        modifier = Modifier.semantics {
            selected = isSelected
            role = Role.RadioButton
        },
    )
}

@Composable
fun FileBrowser(
    state: FileBrowserState,
    onRefresh: () -> Unit,
    onFilter: (String) -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (CloudFile) -> Unit,
    onMore: (CloudFile) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    headerColor: Color = MaterialTheme.colorScheme.surface,
    working: Boolean = false,
    searchBar: @Composable () -> Unit = {},
    onToggleSelect: (CloudFile) -> Unit = {},
    onLongSelect: (CloudFile) -> Unit = {},
) {
    val pullState = rememberPullToRefreshState()
    val refreshing = state.loading && !state.loadingMore
    val refreshLabel = stringResource(R.string.refresh)
    Column(Modifier.fillMaxSize()) {
        Surface(color = headerColor) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { searchBar() }
                FileTypeSelector(state.filter, onFilter)
            }
        }
        if (working) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            state = pullState,
            enabled = !state.loading,
            modifier =
                Modifier
                    .fillMaxSize()
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(refreshLabel) {
                                if (state.loading) {
                                    false
                                } else {
                                    onRefresh()
                                    true
                                }
                            }
                        )
                    },
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (state.files.isEmpty() && !state.loading) {
                    item {
                        EmptyState(
                            R.drawable.ic_folder_open,
                            stringResource(R.string.files_empty),
                            stringResource(R.string.files_empty_hint),
                        )
                    }
                }
                itemsIndexed(state.files, key = { _, file -> file.id }) { index, file ->
                    FileRow(
                        file,
                        onOpen = {
                            if (state.selectionMode) {
                                onToggleSelect(file)
                            } else {
                                onOpen(file)
                            }
                        },
                        onMore = { onMore(file) },
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .animateItem(),
                        index = index,
                        count = state.files.size,
                        selectionMode = state.selectionMode,
                        selected = file.id in state.selectedIds,
                        onLongClick = { onLongSelect(file) },
                    )
                }
                if (state.loadingMore) {
                    item {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator()
                        }
                    }
                } else if (state.files.size < state.total) {
                    item {
                        TextButton(
                            onClick = onLoadMore,
                            enabled = !state.loading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.load_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileTypeSelector(filter: String, onFilter: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            R.string.filter_all to "",
            R.string.filter_documents to "doc",
            R.string.filter_images to "image",
            R.string.filter_video to "video",
            R.string.filter_audio to "audio",
        )
            .forEach { [label, value] ->
                FilterChip(
                    selected = filter == value,
                    onClick = { onFilter(value) },
                    label = { Text(stringResource(label)) },
                    shape = CircleShape,
                )
            }
    }
}

@Composable
fun TransfersScreen(
    transfers: List<Transfer>,
    listState: LazyListState = rememberLazyListState(),
    onCancel: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            ScreenHeading(stringResource(R.string.transfers_title))
        }
        if (transfers.isEmpty())
            item {
                EmptyState(
                    R.drawable.ic_swap_vert,
                    stringResource(R.string.transfers_empty),
                    stringResource(R.string.transfers_hint),
                )
            }
        itemsIndexed(transfers, key = { _, transfer -> transfer.id }) { index, transfer ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = groupedShape(index, transfers.size),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        if (transfer.running) {
                            val progress by transfer.progress.collectAsState()
                            if (progress.total > 0) {
                                CircularWavyProgressIndicator(
                                    progress = {
                                        (progress.transferred.toDouble() / progress.total)
                                            .toFloat()
                                            .coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                CircularWavyProgressIndicator(modifier = Modifier.fillMaxSize())
                            }
                        }
                        Icon(
                            ImageVector.vectorResource(R.drawable.ic_description),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(transfer.name.asString(), style = MaterialTheme.typography.titleMedium)
                        Text(
                            transfer.status.asString(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (transfer.cancellable) {
                        TooltipIconButton(
                            label = stringResource(R.string.cancel_transfer, transfer.name.asString()),
                            icon = R.drawable.ic_close,
                            onClick = { onCancel(transfer.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AccountScreen(
    userId: String,
    working: Boolean,
    listState: LazyListState = rememberLazyListState(),
    onLogout: () -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            ScreenHeading(
                stringResource(R.string.account_title),
                stringResource(R.string.school_service),
            )
        }
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(
                        ImageVector.vectorResource(R.drawable.ic_account_circle),
                        null,
                        Modifier.size(72.dp),
                    )
                    Text(
                        stringResource(R.string.account_school),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        stringResource(R.string.account_user_id, userId),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            FilledTonalButton(
                onClick = onLogout,
                enabled = !working,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp)
                    .heightIn(min = 56.dp),
            ) {
                Text(stringResource(R.string.logout))
            }
        }
    }
}
