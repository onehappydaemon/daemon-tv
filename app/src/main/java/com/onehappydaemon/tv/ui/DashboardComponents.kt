package com.onehappydaemon.tv.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.compose.foundation.BorderStroke
import com.onehappydaemon.tv.R
import com.onehappydaemon.tv.data.AppEntry
import kotlin.math.max

internal val DashboardMuted = Color(0xFFC4C5D0)
internal val DashboardPanel = Color(0xFF171A25)
internal val DashboardFooterInset = 31.dp
internal const val DashboardBackdropDurationMillis = 210
internal const val DashboardFocusDurationMillis = 155
private val DashboardFocus = Color(0xFFE8E9EF)
private val DashboardInk = Color(0xFF171A25)

internal fun KeyEvent.isDashboardSelect(): Boolean =
    key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

@Composable
internal fun DashboardBackdrop(highlight: Color?, modifier: Modifier = Modifier) {
    val halo by animateColorAsState(
        highlight ?: Color.Transparent,
        animationSpec = tween(DashboardBackdropDurationMillis),
        label = "Dashboard highlight",
    )
    val base by animateColorAsState(
        if (highlight == null) Color(0xFF090F28) else Color(0xFF0C0A11),
        animationSpec = tween(DashboardBackdropDurationMillis),
        label = "Dashboard base",
    )
    Box(modifier.drawWithCache {
        val radius = max(size.width, size.height)
        fun light(color: Color, x: Float, y: Float, spread: Float) = Brush.radialGradient(
            listOf(color, color.copy(alpha = 0f)),
            center = Offset(size.width * x, size.height * y),
            radius = (radius * spread).coerceAtLeast(1f),
        )
        val blue = light(Color(0xFF0754BE), .69f, .58f, .43f)
        val violet = light(Color(0xFF432098), .27f, .24f, .44f)
        val rose = light(Color(0xBBAD547B), .60f, -.18f, .55f)
        val vignette = Brush.verticalGradient(
            0f to Color.Black.copy(alpha = .18f),
            .45f to Color.Transparent,
            1f to Color.Black.copy(alpha = .26f),
        )
        // Rebuild only the changing light during the transition.
        var lastHalo = Color.Unspecified
        var selected: Brush? = null
        onDrawBehind {
            drawRect(base)
            val color = halo
            val ambient = 1f - color.alpha
            if (ambient > 0f) {
                drawRect(violet, alpha = ambient)
                drawRect(blue, alpha = ambient)
                drawRect(rose, alpha = ambient)
            }
            if (color.alpha > 0f) {
                if (color != lastHalo) {
                    lastHalo = color
                    selected = light(color.copy(alpha = .48f * color.alpha), .75f, .60f, .65f)
                }
                selected?.let { drawRect(it) }
            }
            drawRect(vignette)
        }
    })
}

@Composable
internal fun DashboardButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    background: Color = Color.White.copy(alpha = .12f),
    focusedBackground: Color = DashboardFocus,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .focusProperties { if (!enabled) canFocus = false }
            .semantics { role = Role.Button },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(40.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = background,
            focusedContainerColor = focusedBackground,
            pressedContainerColor = focusedBackground,
            contentColor = Color.White,
            focusedContentColor = DashboardInk,
            pressedContentColor = DashboardInk,
            disabledContentColor = DashboardMuted.copy(alpha = .55f),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        content = content,
    )
}

@Composable
internal fun DashboardPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    DashboardButton(onClick, modifier.height(45.dp), enabled = enabled) {
        Text(text, Modifier.align(Alignment.Center).padding(horizontal = 32.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun DashboardTile(
    label: String,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusModifier: Modifier = Modifier,
    color: Color = DashboardPanel,
    onLongClick: (() -> Unit)? = null,
    onFocused: () -> Unit = {},
    showLabel: Boolean = true,
    moving: Boolean = false,
    selection: Boolean? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val tileHeight = width * (9f / 16f)
    val shape = RoundedCornerShape(3.dp)
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.2f else 1f,
        animationSpec = tween(DashboardFocusDurationMillis),
        label = "Banner focus",
    )
    var menuOpenedAt by remember { mutableLongStateOf(-1L) }
    Box(modifier.height(tileHeight * 1.2f + 23.dp).zIndex(if (focused) 1f else 0f)) {
        Surface(
            enabled = enabled,
            onClick = {
                // A hold can transfer focus to the dialog before the card sees the release.
                if (menuOpenedAt < 0) onClick()
                menuOpenedAt = -1L
            },
            onLongClick = onLongClick?.let { open ->
                {
                    menuOpenedAt = SystemClock.uptimeMillis()
                    open()
                }
            },
            modifier = focusModifier
                .focusProperties { if (!enabled) canFocus = false }
                .onFocusChanged {
                    focused = it.isFocused
                    if (focused) onFocused()
                }
                .onPreviewKeyEvent { event ->
                    if (event.isDashboardSelect() && event.nativeKeyEvent.repeatCount == 0 &&
                        event.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN
                    ) menuOpenedAt = -1L
                    event.isDashboardSelect() && menuOpenedAt >= 0 &&
                        event.nativeKeyEvent.downTime <= menuOpenedAt
                }
                .width(width)
                .aspectRatio(16f / 9f)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                }
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    if (selection != null) selected = selection
                },
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = color,
                focusedContainerColor = color,
                pressedContainerColor = color,
                disabledContainerColor = color,
            ),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(BorderStroke(1.dp, Color.White.copy(alpha = .50f)), shape = shape),
            ),
        ) {
            content()
            if (selection != null) SelectionMark(selection, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        AnimatedVisibility(
            visible = focused && (showLabel || moving),
            modifier = Modifier.padding(top = tileHeight * 1.2f + 2.dp).width(width * 1.2f),
            enter = fadeIn(tween(DashboardFocusDurationMillis)),
            exit = fadeOut(tween(DashboardFocusDurationMillis)),
        ) {
            Box(Modifier.fillMaxWidth()) {
                if (moving) {
                    Text("‹     ⠿     ›", Modifier.align(Alignment.Center), fontSize = 18.sp, color = DashboardMuted)
                } else {
                    Text(label, fontSize = 16.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SelectionMark(checked: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.size(18.dp)
            .background(if (checked) DashboardPanel else Color.Black.copy(alpha = .26f), shape)
            .border(1.dp, Color.White.copy(alpha = .62f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(AppIcons.Check, null, Modifier.size(13.dp), tint = Color.White)
    }
}

@Composable
internal fun DashboardBanner(app: AppEntry, modifier: Modifier = Modifier) {
    val banner = app.banner
    if (banner != null) {
        Image(banner, null, modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    } else {
        Row(
            modifier.fillMaxSize().background(app.tile).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (app.icon != null) Image(app.icon, null, Modifier.size(34.dp))
            Text(app.label, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun DashboardPlus(modifier: Modifier = Modifier) {
    Canvas(modifier.size(36.dp)) {
        val center = size.width / 2
        val stroke = 1.5.dp.toPx()
        drawLine(DashboardMuted, Offset(center, 0f), Offset(center, size.height), stroke)
        drawLine(DashboardMuted, Offset(0f, center), Offset(size.width, center), stroke)
    }
}

@Composable
internal fun DashboardHints(vararg hints: Pair<String, String>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        hints.forEach { (key, label) ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                val shape = RoundedCornerShape(6.dp)
                Text(
                    key,
                    Modifier.background(Color.White.copy(alpha = .08f), shape)
                        .border(1.dp, Color.White.copy(alpha = .18f), shape)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(label, color = DashboardMuted, fontSize = 14.sp)
            }
        }
    }
}

internal data class MenuEntry(
    val label: String,
    val icon: ImageVector,
    val action: () -> Unit,
)

@Composable
internal fun DashboardMenu(
    app: AppEntry,
    entries: List<MenuEntry>,
    holdStartedAt: Long?,
    onDismiss: () -> Unit,
) {
    val firstItem = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize()
                .onPreviewKeyEvent { event ->
                    holdStartedAt != null && event.isDashboardSelect() &&
                        event.nativeKeyEvent.downTime <= holdStartedAt
                },
        ) {
            val shape = RoundedCornerShape(13.dp)
            Column(
                Modifier.align(Alignment.TopEnd).padding(top = 128.dp, end = 46.dp)
                    .width(355.dp).clip(shape).background(DashboardPanel)
                    .border(1.dp, Color.White.copy(alpha = .06f), shape).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.width(80.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(3.dp))) {
                        DashboardBanner(app)
                    }
                    Text(app.label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(1.dp).background(Color.White.copy(alpha = .08f)))
                entries.forEachIndexed { index, entry ->
                    Surface(
                        onClick = entry.action,
                        modifier = Modifier.fillMaxWidth().height(40.dp)
                            .then(if (index == 0) Modifier.focusRequester(firstItem) else Modifier),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = DashboardFocus,
                            contentColor = Color.White,
                            focusedContentColor = DashboardInk,
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(entry.icon, null, Modifier.size(17.dp))
                            Text(entry.label, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            DashboardHints(
                "↑ ↓" to stringResource(R.string.dashboard_choose),
                "OK" to stringResource(R.string.dashboard_confirm),
                "↩" to stringResource(R.string.menu_close),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 46.dp, bottom = DashboardFooterInset),
            )
        }
        LaunchedEffect(Unit) { firstItem.requestFocus() }
    }
}
