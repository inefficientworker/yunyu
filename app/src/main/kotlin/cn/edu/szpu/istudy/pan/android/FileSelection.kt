package cn.edu.szpu.istudy.pan.android

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Tracks multi-selection state for the file browser. */
@Stable
class FileSelection {
    var selectedIds by mutableStateOf(emptySet<String>())
        private set

    val active: Boolean
        get() = selectedIds.isNotEmpty()

    val count: Int
        get() = selectedIds.size

    operator fun contains(id: String): Boolean = id in selectedIds

    fun select(id: String) {
        selectedIds = selectedIds + id
    }

    fun toggle(id: String) {
        selectedIds = if (id in selectedIds) {
            selectedIds - id
        } else {
            selectedIds + id
        }
    }

    fun isAllSelected(files: List<CloudFile>): Boolean =
        files.isNotEmpty() && files.all { it.id in selectedIds }

    fun toggleSelectAll(files: List<CloudFile>) {
        if (files.isEmpty()) return
        selectedIds = if (isAllSelected(files)) {
            emptySet()
        } else {
            files.mapTo(LinkedHashSet()) { it.id }
        }
    }

    fun selectedFiles(files: List<CloudFile>): List<CloudFile> =
        files.filter { it.id in selectedIds }

    fun retainAvailable(files: List<CloudFile>) {
        if (selectedIds.isEmpty()) return
        val available = files.mapTo(HashSet()) { it.id }
        val retained = selectedIds.filterTo(LinkedHashSet()) { it in available }
        if (retained.size != selectedIds.size) {
            selectedIds = retained
        }
    }

    fun clear() {
        if (selectedIds.isNotEmpty()) {
            selectedIds = emptySet()
        }
    }
}
