package cn.edu.szpu.istudy.pan.android

import java.util.*

enum class FileSortField(val label: Int, val apiField: String) {
    DEFAULT(R.string.sort_default, "default"),
    NAME(R.string.sort_by_name, "name"),
    TIME(R.string.sort_by_time, "uploadDate"),
    SIZE(R.string.sort_by_size, "filesize"),
    TYPE(R.string.sort_by_type, "name"),
}

data class FileSort(val field: FileSortField = FileSortField.DEFAULT, val ascending: Boolean = false) {
    fun byType(files: List<CloudFile>): List<CloudFile> {
        val typeOrder = compareBy<CloudFile> { file ->
            if (file.folder) {
                ""
            } else {
                file.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            }
        }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            .thenBy { it.id }
        return files.sortedWith(
            compareByDescending<CloudFile> { it.pinned }
                .thenByDescending { it.folder }
                .then(if (ascending) typeOrder else typeOrder.reversed())
        )
    }
}
