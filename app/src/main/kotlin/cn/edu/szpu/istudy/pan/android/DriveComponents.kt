@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package cn.edu.szpu.istudy.pan.android

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.*

/** Icon-only actions share their localized accessibility label with the long-press tooltip. */
@Composable
fun TooltipIconButton(
    label: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tonal: Boolean = false,
    enabled: Boolean = true,
) {
    TooltipBox(
        modifier = modifier,
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        val content: @Composable () -> Unit = {
            Icon(ImageVector.vectorResource(icon), contentDescription = label)
        }
        if (tonal) {
            FilledTonalIconButton(onClick = onClick, enabled = enabled, content = content)
        } else {
            IconButton(onClick = onClick, enabled = enabled, content = content)
        }
    }
}

@Composable
fun Welcome(scrollState: ScrollState = rememberScrollState(), login: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            IconBadge(R.drawable.ic_cloud, Modifier.size(104.dp), prominent = true)
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                shape = CircleShape,
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        ImageVector.vectorResource(R.drawable.ic_verified_user),
                        null,
                        Modifier.size(18.dp),
                    )
                    Text(
                        stringResource(R.string.feature_login),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.welcome_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val features = listOf(
                Triple(
                    R.drawable.ic_folder_open,
                    R.string.feature_organize,
                    R.string.feature_organize_detail,
                ),
                Triple(
                    R.drawable.ic_swap_vert,
                    R.string.feature_access,
                    R.string.feature_access_detail,
                ),
                Triple(
                    R.drawable.ic_verified_user,
                    R.string.feature_login,
                    R.string.feature_login_detail,
                ),
            )
            features.forEachIndexed { index, [icon, title, subtitle] ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = groupedShape(index, features.size),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Feature(icon, stringResource(title), stringResource(subtitle))
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = login,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
        ) {
            Text(stringResource(R.string.login), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(12.dp))
            Icon(ImageVector.vectorResource(R.drawable.ic_arrow_forward), null)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.school_mirror),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun Feature(@DrawableRes icon: Int, title: String, subtitle: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, Modifier.size(44.dp))
        Column {
            Text(title, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun EmptyState(@DrawableRes icon: Int, title: String, subtitle: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        IconBadge(icon, Modifier.size(96.dp), prominent = true)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    f: CloudFile,
    onOpen: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int = 0,
    count: Int = 1,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val shape = groupedShape(index, count)
    val haptics = LocalHapticFeedback.current
    val containerColor = if (selectionMode && selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .semantics {
                if (selectionMode) {
                    this.selected = selected
                }
            }
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onLongClick?.let { action ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                },
            ),
        shape = shape,
        color = containerColor,
    ) {
        Row(
            Modifier
                .heightIn(min = 80.dp)
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FileIconBadge(f)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        f.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Medium,
                    )
                    if (f.pinned) {
                        Icon(
                            ImageVector.vectorResource(R.drawable.ic_push_pin),
                            stringResource(R.string.pinned),
                            Modifier.size(14.dp),
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    fileMetadata(f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = null,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            } else {
                TooltipIconButton(
                    label = stringResource(R.string.file_more, f.name),
                    icon = R.drawable.ic_more_horiz,
                    onClick = onMore,
                    tonal = true,
                )
            }
        }
    }
}

/** Material shape presets share the same file classification as the glyphs. */
@Composable
private fun FileIconBadge(file: CloudFile) {
    val icon = fileIconResource(file)
    val polygon =
        when (icon) {
            R.drawable.ic_folder -> MaterialShapes.Slanted
            R.drawable.ic_image -> MaterialShapes.Cookie6Sided
            R.drawable.ic_movie -> MaterialShapes.Pentagon
            R.drawable.ic_music_note -> MaterialShapes.Sunny
            R.drawable.ic_inventory_2 -> MaterialShapes.Gem
            else -> MaterialShapes.Cookie4Sided
        }
    Surface(
        modifier = Modifier.size(48.dp),
        shape = polygon.toShape(),
        color = if (file.folder) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        },
        contentColor = if (file.folder) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onTertiaryContainer
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(ImageVector.vectorResource(icon), null, Modifier.size(24.dp))
        }
    }
}

@Composable
private fun fileMetadata(file: CloudFile): String {
    val context = LocalContext.current
    val detail = if (file.folder) {
        stringResource(R.string.folder)
    } else {
        Formatter.formatShortFileSize(context, file.size)
    }
    return if (file.modified > 0) {
        stringResource(
            R.string.file_metadata,
            detail,
            DateFormat.getDateFormat(context).format(Date(file.modified)),
        )
    } else {
        detail
    }
}

/** Shared geometry keeps grouped rows consistent across screens and sheets. */
fun groupedShape(index: Int, count: Int): RoundedCornerShape =
    RoundedCornerShape(
        topStart = if (index == 0) 24.dp else 6.dp,
        topEnd = if (index == 0) 24.dp else 6.dp,
        bottomStart = if (index == count - 1) 24.dp else 6.dp,
        bottomEnd = if (index == count - 1) 24.dp else 6.dp,
    )

@Composable
fun IconBadge(@DrawableRes icon: Int, modifier: Modifier = Modifier, prominent: Boolean = false) {
    Surface(
        modifier = modifier,
        shape = if (prominent) {
            RoundedCornerShape(32.dp, 32.dp, 32.dp, 12.dp)
        } else {
            CircleShape
        },
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                ImageVector.vectorResource(icon),
                null,
                Modifier.size(if (prominent) 48.dp else 24.dp),
            )
        }
    }
}

@Composable
fun DriveActionSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
        ) {
            Text(
                title,
                Modifier.padding(start = 4.dp, bottom = 12.dp),
                style = MaterialTheme.typography.headlineSmall,
            )
            content()
        }
    }
}

@Composable
fun SheetAction(
    label: String,
    onClick: () -> Unit,
    @DrawableRes icon: Int,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (destructive) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        ),
    ) {
        Icon(ImageVector.vectorResource(icon), null, Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}
