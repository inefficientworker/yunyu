@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package cn.edu.szpu.istudy.pan.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Hoisted above previews so returning does not recreate the search or its scroll position. */
@Stable
class FileSearchUiState(
    val bar: SearchBarState,
    val text: TextFieldState,
    val list: LazyListState,
    private val scope: CoroutineScope,
) {
    fun close() {
        scope.launch { bar.animateToCollapsed() }
    }
}

@Composable
fun rememberFileSearchUiState(search: FileSearch): FileSearchUiState {
    val bar = rememberSearchBarState()
    val text = rememberTextFieldState()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val ui = remember(bar, text, list, scope) { FileSearchUiState(bar, text, list, scope) }
    LaunchedEffect(search, bar.targetValue) {
        if (bar.targetValue == SearchBarValue.Expanded) {
            search.open()
        } else {
            search.close()
            text.clearText()
        }
    }
    LaunchedEffect(search) {
        snapshotFlow {
            text.text.toString()
        }.collect(search::updateQuery)
    }
    LaunchedEffect(search.query) { list.scrollToItem(0) }
    return ui
}

@Composable
fun FileSearchInput(ui: FileSearchUiState) {
    val state = ui.bar
    val text = ui.text
    val keyboard = LocalSoftwareKeyboardController.current
    val expanded = state.currentValue == SearchBarValue.Expanded
    SearchBarDefaults.InputField(
        textFieldState = text,
        searchBarState = state,
        onSearch = { keyboard?.hide() },
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = {
            if (expanded) {
                TooltipIconButton(
                    label = stringResource(R.string.back),
                    icon = R.drawable.ic_arrow_back,
                    onClick = ui::close,
                )
            } else
                Icon(
                    ImageVector.vectorResource(R.drawable.ic_search),
                    stringResource(R.string.search),
                )
        },
        trailingIcon = {
            if (text.text.isNotEmpty()) {
                TooltipIconButton(
                    label = stringResource(R.string.search_clear),
                    icon = R.drawable.ic_close,
                    onClick = { text.clearText() },
                )
            }
        },
    )
}

@Composable
fun FileSearchResults(
    ui: FileSearchUiState,
    search: FileSearch,
    onOpen: (CloudFile) -> Unit,
    onMore: (CloudFile) -> Unit,
) {
    ExpandedFullScreenSearchBar(state = ui.bar, inputField = { FileSearchInput(ui) }) {
        // The expanded dialog does not provide a theme-aware content color.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            val results = search.results
            LazyColumn(
                state = ui.list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                when {
                    search.query.isBlank() ->
                        item {
                            EmptyState(
                                R.drawable.ic_search,
                                stringResource(R.string.search_hint),
                                stringResource(R.string.search_prompt),
                            )
                        }

                    results.error != null ->
                        item {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(results.error!!.userMessage().asString())
                                TextButton(onClick = search::refresh) {
                                    Text(stringResource(R.string.retry))
                                }
                            }
                        }

                    results.loading && !results.loadingMore ->
                        item {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingIndicator()
                            }
                        }

                    results.files.isEmpty() ->
                        item {
                            EmptyState(
                                R.drawable.ic_search,
                                stringResource(R.string.search_empty),
                                stringResource(R.string.search_empty_hint),
                            )
                        }
                }
                itemsIndexed(results.files, key = { _, file -> file.id }) { index, file ->
                    FileRow(
                        file,
                        onOpen = { onOpen(file) },
                        onMore = { onMore(file) },
                        modifier = Modifier.padding(horizontal = 20.dp),
                        index = index,
                        count = results.files.size,
                    )
                }
                if (results.loadingMore) {
                    item {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator()
                        }
                    }
                } else if (results.files.size < results.total) {
                    item {
                        TextButton(
                            onClick = results::loadMore,
                            enabled = !results.loading,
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

/** Only search results with a known location can offer folder navigation. */
@Composable
fun SearchResultFolderAction(file: CloudFile, enabled: Boolean, onOpen: (CloudFile) -> Unit) {
    if (file.parentFolder != null) {
        SheetAction(
            stringResource(R.string.open_containing_folder),
            onClick = { onOpen(file) },
            enabled = enabled,
            icon = R.drawable.ic_folder_open,
        )
    }
}
