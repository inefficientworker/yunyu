package cn.edu.szpu.istudy.pan.android

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import java.io.IOException

/** Resolve app-owned text at display time so it follows locale changes. */
sealed interface UiText {
    data class Resource(
        @param:StringRes @get:StringRes val id: Int,
        val args: List<Any> = emptyList(),
    ) : UiText

    data class Plural(
        @param:PluralsRes @get:PluralsRes val id: Int,
        val quantity: Int,
        val args: List<Any> = emptyList(),
    ) : UiText

    data class Literal(val value: String) : UiText

    data class TruncatedFileName(
        val text: UiText,
        val maxLength: Int = DEFAULT_MAX_SNACKBAR_FILE_NAME_LENGTH,
    ) : UiText

    fun resolve(context: Context): String = resolve(context.resources)

    fun resolve(resources: Resources): String = when (this) {
        is Literal -> value

        is TruncatedFileName -> truncateMiddleFileName(text.resolve(resources), maxLength)

        is Resource ->
            resources.getString(
                id,
                *args.map {
                    if (it is UiText) {
                        it.resolve(resources)
                    } else {
                        it
                    }
                }.toTypedArray(),
            )

        is Plural ->
            resources.getQuantityString(
                id,
                quantity,
                *args.map {
                    if (it is UiText) {
                        it.resolve(resources)
                    } else {
                        it
                    }
                }.toTypedArray(),
            )
    }
}

fun uiText(@StringRes id: Int, vararg args: Any): UiText = UiText.Resource(id, args.toList())

fun uiPlural(@PluralsRes id: Int, quantity: Int, vararg args: Any): UiText =
    UiText.Plural(id, quantity, args.toList())

@Composable
fun UiText.asString(): String = resolve(LocalResources.current)

open class UiException(val text: UiText) : IOException()

class SessionExpired : UiException(uiText(R.string.error_session))

fun Throwable.userMessage(): UiText =
    when (this) {
        is UiException -> text
        is IOException -> uiText(R.string.error_network)
        else -> uiText(R.string.error_operation)
    }

enum class DriveDialog(@param:StringRes @get:StringRes val title: Int) {
    ADD(R.string.add_title),
    ACTIONS(R.string.name_label),
    NEW_FOLDER(R.string.new_folder),
    RENAME(R.string.rename),
    MOVE(R.string.move_action),
    SHARE_UPLOAD(R.string.upload_to_title),
    SHARE(R.string.create_share),
    DELETE(R.string.delete_title),
    BATCH_DOWNLOAD(R.string.batch_download_title),
    LOGOUT(R.string.logout_title),
    EXIT_TRANSFERS(R.string.exit_transfers_title),
}

internal const val DEFAULT_MAX_SNACKBAR_FILE_NAME_LENGTH = 24

fun truncateMiddleFileName(
    name: String,
    maxLength: Int = DEFAULT_MAX_SNACKBAR_FILE_NAME_LENGTH,
): String {
    if (maxLength <= 0) return ""
    val codePoints = buildList {
        var offset = 0
        while (offset < name.length) {
            val cp = name.codePointAt(offset)
            add(cp)
            offset += Character.charCount(cp)
        }
    }
    if (codePoints.size <= maxLength) return name
    if (maxLength == 1) return "…"
    val budget = maxLength - 1
    var leftCount = (budget + 1) / 2
    var rightCount = budget - leftCount
    val lastDot = name.lastIndexOf('.')
    if (lastDot > 0 && lastDot < name.length - 1) {
        val extLength = name.codePointCount(lastDot, name.length)
        if (extLength <= budget - 2 && rightCount < extLength) {
            rightCount = extLength
            leftCount = budget - rightCount
        }
    }
    return buildString(name.length) {
        for (i in 0 until leftCount) {
            appendCodePoint(codePoints[i])
        }
        append('…')
        for (i in (codePoints.size - rightCount) until codePoints.size) {
            appendCodePoint(codePoints[i])
        }
    }
}

fun ensure(condition: Boolean, @StringRes message: Int, vararg args: Any) {
    if (!condition) throw UiException(uiText(message, *args))
}
