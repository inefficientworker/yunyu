package cn.edu.szpu.istudy.pan.android

import android.content.res.Configuration
import android.os.LocaleList
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DriveTest {
    @get:Rule
    val compose = createComposeRule()
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun localized(tag: String) =
        context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                setLocales(LocaleList.forLanguageTags(tag))
            }
        )

    @Test
    fun sessionPreservesLargeIdentifiers() {
        val original = Session("410033869", "1321490547907362816", "enc", "token", "1860", "cx")
        assertEquals(original, Session.parse(JSONObject(original.json().toString())))
    }

    @Test
    fun onlyOfficialHttpsPagesAreAllowed() {
        assertTrue(trustedUrl("https://pan.istudy.szpu.edu.cn/preview/file"))
        assertTrue(trustedUrl("https://captcha.chaoxing.com/captcha"))
        assertFalse(trustedUrl("https://chaoxing.com.evil.example/"))
        assertFalse(trustedUrl("http://pan.istudy.szpu.edu.cn/"))
        assertFalse(trustedUrl("file:///etc/passwd"))
    }

    @Test
    fun welcomeLoginIsActionable() {
        var clicked = false
        compose.setContent {
            PanTheme {
                Welcome {
                    clicked = true
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.login)).performScrollTo().performClick()
        assertTrue(clicked)
    }

    @Test
    fun fileRowsDistinguishOpenAndMenu() {
        var opened = false
        var menu = false
        val file = CloudFile(
            "1321490547907362816",
            "encrypted",
            "410033869",
            "课程资料.pdf",
            false,
            2048,
            0,
            true,
            "",
        )
        compose.setContent {
            PanTheme {
                FileRow(file, { opened = true }, { menu = true })
            }
        }
        compose.onNodeWithText("课程资料.pdf").performClick()
        assertTrue(opened)
        compose
            .onNodeWithContentDescription(context.getString(R.string.file_more, "课程资料.pdf"))
            .performClick()
        assertTrue(menu)
        compose.onNodeWithText(Formatter.formatShortFileSize(context, 2048)).assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.pinned)).assertExists()
    }

    @Test
    fun welcomeLoginRemainsReachableWithLargeTextInDarkTheme() {
        var clicked = false
        compose.setContent {
            PanTheme(darkTheme = true) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    Surface {
                        Welcome {
                            clicked = true
                        }
                    }
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.login)).performScrollTo().performClick()
        assertTrue(clicked)
    }

    @Test
    fun sheetActionsRespectBusyState() {
        var clicked = false
        compose.setContent {
            PanTheme {
                DriveActionSheet(context.getString(R.string.add_title), {}) {
                    SheetAction(
                        context.getString(R.string.upload_file),
                        { clicked = true },
                        enabled = false,
                        icon = R.drawable.ic_upload,
                    )
                    SheetAction(
                        context.getString(R.string.new_folder),
                        { clicked = true },
                        icon = R.drawable.ic_create_new_folder,
                    )
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.upload_file)).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.new_folder)).performClick()
        assertTrue(clicked)
    }

    @Test
    fun fileBrowserActionsRemainAccessibleWithLargeText() {
        var opened = false
        var sorted = false
        var filter = ""
        val state = mutableStateOf(
            FileBrowserState(
                files = listOf(
                    CloudFile(
                        id = "1",
                        encryptedId = "",
                        puid = "",
                        name = "Course notes.pdf",
                        folder = false,
                        size = 2048,
                        modified = 0,
                        pinned = false,
                        preview = ""
                    )
                ),
                total = 1,
            )
        )
        compose.setContent {
            PanTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    Column {
                        FileBrowserTopBar(
                            state = state.value,
                            color = MaterialTheme.colorScheme.surface,
                            onBack = {},
                            onSort = { sorted = true },
                        )
                        FileBrowser(
                            state = state.value,
                            onRefresh = {},
                            onFilter = { filter = it },
                            onLoadMore = {},
                            onOpen = { opened = true },
                            onMore = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.sort)).performClick()
        assertFalse(sorted)
        compose
            .onNodeWithText(context.getString(R.string.sort_by_size))
            .performScrollTo()
            .performClick()
        assertTrue(sorted)
        compose.onNodeWithText(context.getString(R.string.filter_documents)).performClick()
        assertEquals("doc", filter)
        compose.onNodeWithText("Course notes.pdf").performScrollTo().performClick()
        assertTrue(opened)
    }

    @Test
    fun sortingMenuKeepsFieldAndDirectionIndependent() {
        val state = mutableStateOf(FileBrowserState())
        var changes = 0
        compose.setContent {
            PanTheme {
                Surface {
                    FileBrowserTopBar(
                        state = state.value,
                        color = MaterialTheme.colorScheme.surface,
                        onBack = {},
                        onSort = {
                            state.value = state.value.copy(sort = it)
                            changes++
                        },
                    )
                }
            }
        }
        fun openMenu() {
            compose.onNodeWithContentDescription(context.getString(R.string.sort)).performClick()
        }
        openMenu()
        assertEquals(0, changes)
        compose.onNodeWithText(context.getString(R.string.sort_default)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.sort_descending)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.sort_ascending)).performClick()
        assertEquals(FileSort(ascending = true), state.value.sort)
        openMenu()
        compose.onNodeWithText(context.getString(R.string.sort_descending)).performClick()
        assertEquals(FileSort(), state.value.sort)
        for (field in FileSortField.entries) {
            openMenu()
            compose.onNodeWithText(context.getString(field.label)).performClick()
            assertEquals(FileSort(field, ascending = false), state.value.sort)
            openMenu()
            compose.onNodeWithText(context.getString(field.label)).assertIsSelected()
            compose.onNodeWithText(context.getString(R.string.sort_descending)).assertIsSelected()
            compose.onNodeWithText(context.getString(R.string.sort_ascending)).performClick()
            assertEquals(FileSort(field, ascending = true), state.value.sort)
            openMenu()
            compose.onNodeWithText(context.getString(R.string.sort_descending)).performClick()
        }
    }

    @Test
    fun pullToRefreshWorksWithFilesAndEmptyListsAndIgnoresPullsWhileLoading() {
        var refreshes = 0
        val state = mutableStateOf(
            FileBrowserState(
                files = listOf(
                    CloudFile(
                        id = "1",
                        encryptedId = "",
                        puid = "",
                        name = "Notes.pdf",
                        folder = false,
                        size = 2048,
                        modified = 0,
                        pinned = false,
                        preview = ""
                    )
                ),
                total = 1,
            )
        )
        compose.setContent {
            PanTheme {
                Surface {
                    FileBrowser(
                        state = state.value,
                        onRefresh = {
                            refreshes++
                            state.value = state.value.copy(loading = true)
                        },
                        onFilter = {},
                        onLoadMore = {},
                        onOpen = {},
                        onMore = {},
                    )
                }
            }
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(1, refreshes) }
        list.performTouchInput { swipeDown() }
        compose.runOnIdle {
            assertEquals(1, refreshes)
            state.value = FileBrowserState()
        }
        list.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(2, refreshes) }
    }

    @Test
    fun englishPluralsHandleZeroOneAndMany() {
        val resources = localized("en").resources
        assertEquals("0 items", resources.getQuantityString(R.plurals.item_count, 0, 0))
        assertEquals("1 item", resources.getQuantityString(R.plurals.item_count, 1, 1))
        assertEquals("2 items", resources.getQuantityString(R.plurals.item_count, 2, 2))
        assertEquals(
            "Valid for 1 day",
            resources.getQuantityString(R.plurals.share_valid_days, 1, 1),
        )
        assertEquals(
            "Valid for 7 days",
            resources.getQuantityString(R.plurals.share_valid_days, 7, 7),
        )
    }

    @Test
    fun chineseScriptsResolveForTaiwanAndHongKong() {
        assertEquals("全部文件", localized("zh-CN").getString(R.string.all_files))
        for (tag in listOf("zh-TW", "zh-HK", "zh-Hant")) {
            val resources = localized(tag).resources
            assertEquals("全部檔案", resources.getString(R.string.all_files))
            assertEquals("14 項", resources.getQuantityString(R.plurals.item_count, 14, 14))
            assertEquals("有效期限為 7 天", resources.getQuantityString(R.plurals.share_valid_days, 7, 7))
        }
    }

    @Test
    fun pendingMessagesResolveInTheCurrentLocale() {
        val pending = uiText(R.string.transfer_failed, uiText(R.string.error_upload_empty))
        assertEquals("Failed: Cannot upload an empty file", pending.resolve(localized("en")))
        assertEquals("失败：无法上传空文件", pending.resolve(localized("zh-CN")))
        assertEquals("失敗：無法上傳空檔案", pending.resolve(localized("zh-TW")))
        val filename = UiText.Literal("我的 file.pdf")
        assertEquals("我的 file.pdf", filename.resolve(localized("en")))
    }

    @Test
    fun multiSelectTopBarDisplaysCountAndDispatchesActions() {
        val files = listOf(
            CloudFile("1", "", "", "a.pdf", false, 100, 0, false, ""),
            CloudFile("2", "", "", "b.pdf", false, 200, 0, false, ""),
        )
        val selection = FileSelection()
        var downloaded = false
        var moved = false
        var shared = false
        var deleted = false
        compose.setContent {
            PanTheme {
                val state = FileBrowserState(
                    files = files,
                    total = files.size,
                    selectedIds = selection.selectedIds,
                    selectionMode = selection.active,
                )
                Column {
                    FileBrowserTopBar(
                        state = state,
                        color = MaterialTheme.colorScheme.surface,
                        onBack = {},
                        onSort = {},
                        onClearSelection = selection::clear,
                        onToggleSelectAll = { selection.toggleSelectAll(files) },
                        onDownloadSelected = { downloaded = true },
                        onMoveSelected = { moved = true },
                        onShareSelected = { shared = true },
                        onDeleteSelected = { deleted = true },
                    )
                    FileBrowser(
                        state = state,
                        onRefresh = {},
                        onFilter = {},
                        onLoadMore = {},
                        onOpen = {},
                        onMore = {},
                        onToggleSelect = { selection.toggle(it.id) },
                        onLongSelect = { selection.toggle(it.id) },
                    )
                }
            }
        }

        compose.onNodeWithText("a.pdf").performTouchInput { longClick() }
        compose.onNodeWithText(
            context.resources.getQuantityString(R.plurals.selected_file_count, 1, 1)
        ).assertExists()

        compose.onNodeWithContentDescription(context.getString(R.string.select_all)).performClick()
        compose.onNodeWithText(
            context.resources.getQuantityString(R.plurals.selected_file_count, 2, 2)
        ).assertExists()

        compose.onNodeWithContentDescription(context.getString(R.string.download_file)).performClick()
        assertTrue(downloaded)

        compose.onNodeWithContentDescription(context.getString(R.string.more_actions)).performClick()
        compose.onNodeWithText(context.getString(R.string.move_action)).performClick()
        assertTrue(moved)

        compose.onNodeWithContentDescription(context.getString(R.string.more_actions)).performClick()
        compose.onNodeWithText(context.getString(R.string.create_share)).performClick()
        assertTrue(shared)

        compose.onNodeWithContentDescription(context.getString(R.string.more_actions)).performClick()
        compose.onNodeWithText(context.getString(R.string.delete)).performClick()
        assertTrue(deleted)

        compose.onNodeWithContentDescription(context.getString(R.string.deselect_all)).performClick()
        assertTrue(selection.active)
        compose.onNodeWithText(
            context.resources.getQuantityString(R.plurals.selected_file_count, 0, 0)
        ).assertExists()
        compose.onNodeWithContentDescription(context.getString(R.string.download_file))
            .assertIsNotEnabled()
        compose.onNodeWithContentDescription(context.getString(R.string.more_actions))
            .assertIsNotEnabled()

        compose.onNodeWithContentDescription(context.getString(R.string.exit_selection)).performClick()
        assertFalse(selection.active)
    }

    @Test
    fun batchDownloadDialogDisablesIndividualOptionWhenOnlyFoldersSelected() {
        var zipClicked = false
        compose.setContent {
            PanTheme {
                BatchDownloadDialog(
                    regularFileCount = 0,
                    folderCount = 2,
                    enabled = true,
                    onDownloadZip = { zipClicked = true },
                    onDownloadIndividually = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.batch_download_individual))
            .assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.batch_download_zip))
            .assertIsEnabled()
            .performClick()
        assertTrue(zipClicked)
    }

    @Test
    fun transferCompletionMessageLocalizesAndTruncatesLongNames() {
        val longName = "2026年秋季学期移动应用开发课程设计实验报告最终版.docx"
        val expectedTruncated = "2026年秋季学期移动应…验报告最终版.docx"
        val uploadMsg = transferCompletionMessage(
            Transfer(1L, UiText.Literal(longName), uiText(R.string.transfer_done), upload = true)
        )
        val downloadMsg = transferCompletionMessage(
            Transfer(2L, UiText.Literal(longName), uiText(R.string.transfer_done), upload = false)
        )

        val en = localized("en")
        assertEquals("Uploaded “$expectedTruncated”", uploadMsg.resolve(en))
        assertEquals("Downloaded “$expectedTruncated”", downloadMsg.resolve(en))

        val zhHans = localized("zh-Hans")
        assertEquals("已上传「$expectedTruncated」", uploadMsg.resolve(zhHans))
        assertEquals("已下载「$expectedTruncated」", downloadMsg.resolve(zhHans))

        val zhHant = localized("zh-Hant")
        assertEquals("已上傳「$expectedTruncated」", uploadMsg.resolve(zhHant))
        assertEquals("已下載「$expectedTruncated」", downloadMsg.resolve(zhHant))
    }

    @Test
    fun exitTransfersDialogConfirmsBackgroundExitAndSupportsCancel() {
        var confirmed = 0
        var dismissed = 0
        compose.setContent {
            PanTheme {
                ExitTransfersDialog(
                    activeTransferCount = 2,
                    onConfirmExit = { confirmed++ },
                    onDismiss = { dismissed++ },
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.exit_transfers_title)).assertExists()
        compose.onNodeWithText(
            context.resources.getQuantityString(R.plurals.exit_transfers_message, 2, 2)
        ).assertExists()

        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        assertEquals(1, dismissed)
        assertEquals(0, confirmed)

        compose.onNodeWithText(context.getString(R.string.exit_app)).performClick()
        assertEquals(1, confirmed)
    }
}
