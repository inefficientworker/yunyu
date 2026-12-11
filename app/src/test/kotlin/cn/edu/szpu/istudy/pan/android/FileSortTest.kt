package cn.edu.szpu.istudy.pan.android

import org.junit.Assert.assertEquals
import org.junit.Test

class FileSortTest {
    private fun file(name: String, folder: Boolean = false, pinned: Boolean = false) =
        CloudFile(name, "", "", name, folder, 0, 0, pinned, "")

    @Test
    fun typeSortingGroupsExtensionsAndPreservesPinnedFilesAndFolders() {
        val files = listOf(
            file("z.PDF"),
            file("b.txt"),
            file("a.pdf"),
            file("README"),
            file("folder.txt", folder = true),
            file("pin.zip", pinned = true),
        )
        assertEquals(
            listOf("pin.zip", "folder.txt", "README", "a.pdf", "z.PDF", "b.txt"),
            FileSort(FileSortField.TYPE, ascending = true).byType(files).map { it.name },
        )
        assertEquals(
            listOf("pin.zip", "folder.txt", "b.txt", "z.PDF", "a.pdf", "README"),
            FileSort(FileSortField.TYPE, ascending = false).byType(files).map { it.name },
        )
    }
}
