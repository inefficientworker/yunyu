package cn.edu.szpu.istudy.pan.android

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color

/** A pinned app bar whose color follows the actual content position, including restored scroll. */
@Composable
fun driveTopBarColor(scrolled: Boolean): Color {
    val colors = TopAppBarDefaults.topAppBarColors()
    val color by
        animateColorAsState(
            if (scrolled) colors.scrolledContainerColor else colors.containerColor,
            label = "Top app bar background",
        )
    return color
}

@Composable
fun DriveTopBar(
    color: Color,
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = title,
        navigationIcon = navigationIcon,
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = color),
    )
}
