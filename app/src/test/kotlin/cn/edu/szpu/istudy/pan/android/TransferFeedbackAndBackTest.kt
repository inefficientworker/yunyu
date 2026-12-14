package cn.edu.szpu.istudy.pan.android

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferFeedbackAndBackTest {
    @Test
    fun truncateMiddleFileNameKeepsShortAndExactNamesIntact() {
        assertEquals("report.pdf", truncateMiddleFileName("report.pdf", maxLength = 24))
        val exact = "12345678901234567890.pdf"
        assertEquals(24, exact.length)
        assertEquals(exact, truncateMiddleFileName(exact, maxLength = 24))
    }

    @Test
    fun truncateMiddleFileNamePreservesExtension() {
        val longName = "2026年秋季学期移动应用开发课程设计实验报告最终版.docx"
        val truncated = truncateMiddleFileName(longName, maxLength = 24)
        assertEquals(24, truncated.codePointCount(0, truncated.length))
        assertEquals("2026年秋季学期移动应…验报告最终版.docx", truncated)
    }

    @Test
    fun truncateMiddleFileNamePreservesLongExtensionWhenRoomExists() {
        val longExtName = "something_really_long.webmanifest"
        val truncated = truncateMiddleFileName(longExtName, maxLength = 24)
        assertEquals(24, truncated.codePointCount(0, truncated.length))
        assertEquals("something_r….webmanifest", truncated)
    }

    @Test
    fun truncateMiddleFileNameHandlesNoExtensionAndDotfiles() {
        val noExt = "very_long_filename_without_any_extension_here"
        assertEquals("very_long_fi…ension_here", truncateMiddleFileName(noExt, maxLength = 24))

        val dotfile = ".gitignore_with_a_very_long_suffix_name"
        assertEquals(".gitignore_w…suffix_name", truncateMiddleFileName(dotfile, maxLength = 24))
    }

    @Test
    fun truncateMiddleFileNameDoesNotSplitSurrogatePairs() {
        val emojiName = "😀😁😂😃😄😅😆😇😈😉😊😋😌😍😎😏😐😑😒😓😔😕😖😗.txt"
        val truncated = truncateMiddleFileName(emojiName, maxLength = 12)
        assertEquals(12, truncated.codePointCount(0, truncated.length))
        assertEquals("😀😁😂😃😄😅…😗.txt", truncated)
    }

    @Test
    fun transferCompletionMessageDistinguishesUploadAndDownload() {
        val uploadTransfer = Transfer(
            id = 1L,
            name = UiText.Literal("course_notes_final_version.pdf"),
            status = uiText(R.string.transfer_done),
            upload = true,
        )
        val downloadTransfer = uploadTransfer.copy(id = 2L, upload = false)

        assertEquals(
            uiText(R.string.upload_complete, UiText.TruncatedFileName(uploadTransfer.name)),
            transferCompletionMessage(uploadTransfer),
        )
        assertEquals(
            uiText(R.string.download_complete, UiText.TruncatedFileName(downloadTransfer.name)),
            transferCompletionMessage(downloadTransfer),
        )
    }

    @Test
    fun resolveDriveBackActionPrioritizesInnerNavigationBeforeExitConfirmation() {
        assertEquals(
            DriveBackAction.CLOSE_WEB,
            resolveDriveBackAction(
                webOpen = true,
                loggedIn = true,
                tab = 0,
                selectionActive = true,
                canGoFolderBack = true,
                activeTransferCount = 2,
            ),
        )
        assertEquals(
            DriveBackAction.CLEAR_SELECTION,
            resolveDriveBackAction(
                webOpen = false,
                loggedIn = true,
                tab = 0,
                selectionActive = true,
                canGoFolderBack = true,
                activeTransferCount = 2,
            ),
        )
        assertEquals(
            DriveBackAction.FOLDER_BACK,
            resolveDriveBackAction(
                webOpen = false,
                loggedIn = true,
                tab = 0,
                selectionActive = false,
                canGoFolderBack = true,
                activeTransferCount = 2,
            ),
        )
    }

    @Test
    fun resolveDriveBackActionPromptsForExitOnTopLevelTabsWhenTransfersAreActive() {
        assertEquals(
            DriveBackAction.CONFIRM_EXIT_TRANSFERS,
            resolveDriveBackAction(
                webOpen = false,
                loggedIn = true,
                tab = 0,
                selectionActive = false,
                canGoFolderBack = false,
                activeTransferCount = 1,
            ),
        )
        // Even if Files tab is inside a subfolder, pressing Back on Transfers/Account tabs exits.
        assertEquals(
            DriveBackAction.CONFIRM_EXIT_TRANSFERS,
            resolveDriveBackAction(
                webOpen = false,
                loggedIn = true,
                tab = 1,
                selectionActive = false,
                canGoFolderBack = true,
                activeTransferCount = 2,
            ),
        )
        assertEquals(
            DriveBackAction.CONFIRM_EXIT_TRANSFERS,
            resolveDriveBackAction(
                webOpen = false,
                loggedIn = true,
                tab = 2,
                selectionActive = false,
                canGoFolderBack = false,
                activeTransferCount = 1,
            ),
        )
        assertEquals(
            DriveBackAction.SYSTEM_BACK,
            resolveDriveBackAction(
                webOpen = false,
                loggedIn = true,
                tab = 1,
                selectionActive = false,
                canGoFolderBack = true,
                activeTransferCount = 0,
            ),
        )
    }
}
