package cn.edu.szpu.istudy.pan.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSelectionTest {
    private fun file(id: String, folder: Boolean = false) =
        CloudFile(id, "", "", "file-$id", folder, 0, 0, false, "")

    @Test
    fun selectAndToggleStayInSelectionModeWhenCountDropsToZero() {
        val selection = FileSelection()
        assertFalse(selection.active)
        assertEquals(0, selection.count)

        selection.select("1")
        assertTrue(selection.active)
        assertEquals(1, selection.count)
        assertTrue("1" in selection)

        selection.toggle("2")
        assertEquals(2, selection.count)
        assertTrue("2" in selection)

        selection.toggle("1")
        assertEquals(1, selection.count)
        assertFalse("1" in selection)
        assertTrue(selection.active)

        selection.toggle("2")
        assertTrue(selection.active)
        assertEquals(0, selection.count)
    }

    @Test
    fun toggleSelectAllSelectsLoadedFilesThenDeselectsWithoutExiting() {
        val files = listOf(file("1"), file("2"), file("3"))
        val selection = FileSelection()

        selection.select("1")
        assertFalse(selection.isAllSelected(files))

        selection.toggleSelectAll(files)
        assertTrue(selection.isAllSelected(files))
        assertEquals(3, selection.count)
        assertEquals(files, selection.selectedFiles(files))

        selection.toggleSelectAll(files)
        assertTrue(selection.active)
        assertEquals(0, selection.count)
    }

    @Test
    fun retainAvailableDropsRemovedIdsWhilePreservingExisting() {
        val selection = FileSelection()
        selection.toggleSelectAll(listOf(file("1"), file("2"), file("3")))

        val remaining = listOf(file("2"), file("4"))
        selection.retainAvailable(remaining)

        assertEquals(setOf("2"), selection.selectedIds)
        assertEquals(listOf(file("2")), selection.selectedFiles(remaining))
    }

    @Test
    fun clearExitsSelectionMode() {
        val selection = FileSelection()
        selection.select("1")
        selection.select("2")
        selection.clear()
        assertFalse(selection.active)
        assertTrue(selection.selectedIds.isEmpty())
    }
}
