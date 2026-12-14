package cn.edu.szpu.istudy.pan.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertTrue
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScrollAndSearchTest {
    @get:Rule val compose = createComposeRule()
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun file(name: String) = CloudFile(name, "", "", name, false, 0, 0, false, "")

    private val indexedList = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)
    private val searchField = hasSetTextAction() and hasAnyAncestor(isDialog())

    @Test fun fileControlsStayPinnedAndShareAppBarColor() = checkPinnedControls(false)

    @Test fun fileControlsStayPinnedAndShareAppBarColorInDarkTheme() = checkPinnedControls(true)

    private fun checkPinnedControls(dark: Boolean) {
        compose.setContent {
            PanTheme(darkTheme = dark) {
                val list = rememberLazyListState()
                val color = driveTopBarColor(list.canScrollBackward)
                val state = FileBrowserState(
                    folderName = "Course folder",
                    files = List(80) { file("File $it.pdf") },
                    total = 80,
                )
                Column {
                    Box(Modifier.testTag("appbar")) {
                        FileBrowserTopBar(
                            state = state,
                            color = color,
                            onBack = {},
                            onSort = {},
                        )
                    }
                    Box(Modifier.weight(1f).testTag("browser")) {
                        FileBrowser(
                            state = state,
                            onRefresh = {},
                            onFilter = {},
                            onLoadMore = {},
                            onOpen = {},
                            onMore = {},
                            listState = list,
                            headerColor = color,
                        )
                    }
                }
            }
        }
        fun color(tag: String, bottom: Boolean = false) {
            compose.onNodeWithTag(tag).captureToImage().let { image ->
                image.toPixelMap()[1, if (bottom) image.height - 2 else 1]
            }
        }
        compose.onNodeWithText(context.getString(R.string.tab_files)).assertDoesNotExist()
        val initial = color("appbar", true)
        assertEquals(initial, color("browser"))
        val controls = compose.onNodeWithText("Course folder").getUnclippedBoundsInRoot()
        compose.onNode(indexedList).performScrollToIndex(30)
        compose.waitForIdle()
        val scrolled = color("appbar", true)
        assertNotEquals(initial, scrolled)
        assertEquals(scrolled, color("browser"))
        assertEquals(controls, compose.onNodeWithText("Course folder").getUnclippedBoundsInRoot())
        compose.onNodeWithContentDescription(context.getString(R.string.sort)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.filter_all)).assertIsDisplayed()
        compose.onNode(indexedList).performScrollToIndex(10)
        assertEquals(scrolled, color("appbar", true))
        compose.onNode(indexedList).performScrollToIndex(0)
        compose.waitForIdle()
        assertEquals(initial, color("appbar", true))
        assertEquals(initial, color("browser"))
    }

    @Test
    fun expandedSearchEmptyTitleUsesDarkThemeContentColor() {
        lateinit var ui: FileSearchUiState
        var expected = androidx.compose.ui.graphics.Color.Unspecified
        compose.setContent {
            PanTheme(darkTheme = true) {
                expected = MaterialTheme.colorScheme.onSurface
                val scope = rememberCoroutineScope()
                val search = remember {
                    FileSearch(scope, { throw it }) { _, _ ->
                        FilePage(emptyList(), 0)
                    }
                }
                ui = rememberFileSearchUiState(search)
                SearchBar(state = ui.bar, inputField = { FileSearchInput(ui) })
                FileSearchResults(ui, search, onOpen = {}, onMore = {})
            }
        }
        compose.onNodeWithText(context.getString(R.string.search_hint)).performClick()
        val title = compose.onNode(
            hasText(context.getString(R.string.search_hint)) and
                hasAnyAncestor(isDialog()) and !hasAnyAncestor(hasSetTextAction()),
            useUnmergedTree = true,
        )
        title.assertIsDisplayed()
        val pixels = title.captureToImage().toPixelMap()
        var closest = Float.MAX_VALUE
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val pixel = pixels[x, y]
                val distance = kotlin.math.abs(pixel.red - expected.red) +
                    kotlin.math.abs(pixel.green - expected.green) +
                    kotlin.math.abs(pixel.blue - expected.blue)
                closest = minOf(closest, distance)
            }
        }
        assertTrue("Empty search title should use dark theme onSurface; distance=$closest", closest < 0.08f)
    }

    @Test
    fun liveSearchPreservesResultsAndPositionAcrossPreviewAndClearsOnExit() {
        lateinit var search: FileSearch
        lateinit var ui: FileSearchUiState
        var preview by mutableStateOf(false)
        var requests = 0
        compose.setContent {
            PanTheme {
                val scope = rememberCoroutineScope()
                search = remember {
                    FileSearch(scope, { throw it }) { query, _ ->
                        requests++
                        FilePage(List(60) { file("$query-$it.pdf") }, 60)
                    }
                }
                ui = rememberFileSearchUiState(search)
                if (preview) {
                    TextButton(onClick = { preview = false }) {
                        Text("Return from preview") }
                } else {
                    Column {
                        SearchBar(state = ui.bar, inputField = { FileSearchInput(ui) })
                        Text("Directory listing")
                    }
                    FileSearchResults(ui, search, onOpen = { preview = true }, onMore = {})
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.search_hint)).performClick()
        compose.onNode(isDialog()).assertExists()
        compose.onNode(searchField).performTextInput("notes")
        compose.waitUntil(5000) { search.results.files.isNotEmpty() }
        compose.onNode(searchField).performImeAction()
        compose.onNode(indexedList).performScrollToIndex(20)
        var index = 0
        var offset = 0
        compose.runOnIdle {
            index = ui.list.firstVisibleItemIndex
            offset = ui.list.firstVisibleItemScrollOffset
        }
        compose.onNodeWithText("notes-20.pdf").performClick()
        compose.onNodeWithText("Return from preview").performClick()
        compose.onNodeWithText("notes-20.pdf").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("notes", search.query)
            assertEquals(index, ui.list.firstVisibleItemIndex)
            assertEquals(offset, ui.list.firstVisibleItemScrollOffset)
            assertEquals(1, requests)
        }
        compose
            .onNode(
                hasContentDescription(context.getString(R.string.search_clear)) and
                    hasAnyAncestor(isDialog())
            )
            .performClick()
        compose.onNodeWithText(context.getString(R.string.search_prompt)).assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(search.results.files.isEmpty())
            assertEquals(1, requests)
        }
        compose
            .onNode(
                hasContentDescription(context.getString(R.string.back)) and
                    hasAnyAncestor(isDialog())
            )
            .performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithText("Directory listing").assertIsDisplayed()
        compose.runOnIdle {
            assertFalse(search.active)
            assertEquals("", search.query)
        }
    }

    @Test
    fun searchResultOffersItsContainingFolderInTheActionMenu() {
        val folder = Folder("1321490547907362816", "Course materials")
        val result = file("Notes.pdf").copy(parentFolder = folder)
        var opened: CloudFile? = null
        compose.setContent {
            PanTheme {
                DriveActionSheet(result.name, {}) {
                    SearchResultFolderAction(result, enabled = true) {
                        opened = it
                    }
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.open_containing_folder)).performClick()
        compose.runOnIdle { assertEquals(folder, opened?.parentFolder) }
    }

    @Test
    fun systemBackHidesKeyboardBeforeClosingSearch() {
        lateinit var search: FileSearch
        compose.setContent {
            PanTheme {
                val scope = rememberCoroutineScope()
                search = remember {
                    FileSearch(scope, { throw it }) { _, _ ->
                        FilePage(emptyList(), 0)
                    }
                }
                val ui = rememberFileSearchUiState(search)
                SearchBar(state = ui.bar, inputField = { FileSearchInput(ui) })
                FileSearchResults(ui, search, onOpen = {}, onMore = {})
            }
        }
        compose.onNodeWithText(context.getString(R.string.search_hint)).performClick()
        compose.onNode(searchField).performTextInput("notes")
        compose.waitUntil(5000) { search.query == "notes" }
        Espresso.pressBack()
        compose.onNode(isDialog()).assertExists()
        Espresso.pressBack()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle { assertFalse(search.active) }
    }
}
