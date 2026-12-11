package cn.edu.szpu.istudy.pan.android

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.LocaleList
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareIntentTest {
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
    fun extractSharedFileUrisIgnoresNonShareAndHistoryIntents() {
        assertNull(extractSharedFileUris(null))
        assertNull(extractSharedFileUris(Intent(Intent.ACTION_MAIN)))

        val fromHistory = Intent(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_STREAM, Uri.parse("content://example/file.pdf"))
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(extractSharedFileUris(fromHistory))
    }

    @Test
    fun extractSharedFileUrisHandlesSingleSendAndClipDataFallback() {
        val uri = Uri.parse("content://example/notes.pdf")
        val sendWithExtra = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri)
        assertEquals(listOf(uri), extractSharedFileUris(sendWithExtra))

        val sendWithClipData = Intent(Intent.ACTION_SEND)
        sendWithClipData.clipData = ClipData.newRawUri("file", uri)
        assertEquals(listOf(uri), extractSharedFileUris(sendWithClipData))

        val textOnly = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "hello")
        assertEquals(emptyList<Uri>(), extractSharedFileUris(textOnly))

        val unsupportedScheme =
            Intent(Intent.ACTION_SEND)
                .putExtra(Intent.EXTRA_STREAM, Uri.parse("https://example.com/file.pdf"))
        assertEquals(emptyList<Uri>(), extractSharedFileUris(unsupportedScheme))
    }

    @Test
    fun extractSharedFileUrisHandlesMultipleSendDeduplicationAndClipDataFallback() {
        val u1 = Uri.parse("content://example/a.jpg")
        val u2 = Uri.parse("file:///sdcard/b.png")
        val u3 = Uri.parse("https://example.com/ignored")

        val sendMultiple =
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(u1, u1, u3, u2))
        assertEquals(listOf(u1, u2), extractSharedFileUris(sendMultiple))

        val multipleClipData = Intent(Intent.ACTION_SEND_MULTIPLE)
        multipleClipData.clipData =
            ClipData.newRawUri("files", u1).apply { addItem(ClipData.Item(u2)) }
        assertEquals(listOf(u1, u2), extractSharedFileUris(multipleClipData))
    }

    @Test
    fun manifestResolvesSendAndSendMultipleToMainActivity() {
        val pm = context.packageManager
        val mainClass = MainActivity::class.java.name
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
            val intent = Intent(action).setType("application/pdf").setPackage(context.packageName)

            @Suppress("DEPRECATION")
            val matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            assertTrue(
                "Expected $mainClass to resolve for $action",
                matches.any { it.activityInfo.name == mainClass },
            )
        }
    }

    @Test
    fun folderPickerDialogNavigatesAndConfirmsOrCancels() {
        val subFolder = CloudFile("sub1", "", "", "Courses", true, 0, 0, false, "")
        val canGoBack = mutableStateOf(false)
        var opened: CloudFile? = null
        var backed = false
        var confirmed = false
        var dismissed = false

        compose.setContent {
            PanTheme {
                FolderPickerDialog(
                    title = context.getString(R.string.upload_to_title, context.getString(R.string.all_files)),
                    subtitle = context.resources.getQuantityString(R.plurals.share_upload_count, 2, 2),
                    canGoBack = canGoBack.value,
                    loading = false,
                    folders = listOf(subFolder),
                    confirmLabel = context.getString(R.string.upload_here),
                    confirmEnabled = true,
                    onBack = { backed = true },
                    onOpenFolder = {
                        opened = it
                        canGoBack.value = true
                    },
                    onConfirm = { confirmed = true },
                    onDismiss = { dismissed = true },
                )
            }
        }

        compose
            .onNodeWithText(context.resources.getQuantityString(R.plurals.share_upload_count, 2, 2))
            .assertExists()
        compose.onNodeWithText("Courses").performClick()
        assertEquals(subFolder, opened)

        compose.onNodeWithText(context.getString(R.string.back_parent)).performClick()
        assertTrue(backed)

        compose.onNodeWithText(context.getString(R.string.upload_here)).performClick()
        assertTrue(confirmed)

        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        assertTrue(dismissed)
    }

    @Test
    fun shareUploadPluralsResolveAcrossLocales() {
        val en = localized("en")
        assertEquals("Added 1 file to upload queue", uiPlural(R.plurals.share_upload_queued, 1, 1).resolve(en))
        assertEquals("Added 3 files to upload queue", uiPlural(R.plurals.share_upload_queued, 3, 3).resolve(en))
        assertEquals("1 file selected", uiPlural(R.plurals.share_upload_count, 1, 1).resolve(en))
        assertEquals("2 files selected", uiPlural(R.plurals.share_upload_count, 2, 2).resolve(en))

        val zhCn = localized("zh-CN")
        assertEquals("已将 3 个文件加入上传队列", uiPlural(R.plurals.share_upload_queued, 3, 3).resolve(zhCn))
        assertEquals("已选择 2 个文件", uiPlural(R.plurals.share_upload_count, 2, 2).resolve(zhCn))

        val zhTw = localized("zh-TW")
        assertEquals("已將 3 個檔案加入上傳佇列", uiPlural(R.plurals.share_upload_queued, 3, 3).resolve(zhTw))
        assertEquals("已選擇 2 個檔案", uiPlural(R.plurals.share_upload_count, 2, 2).resolve(zhTw))
    }
}
