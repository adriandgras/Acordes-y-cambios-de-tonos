package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Progressive vertical alpha mask intended strictly for scrollable containers
 * (`LazyColumn`, `Column.verticalScroll`, etc.). Never apply this to a root `Box`
 * that also wraps overlay headers or floating capsules.
 */
fun Modifier.verticalFadeMask(
    topFadeHeight: Dp = 56.dp,
    bottomFadeHeight: Dp = 0.dp
): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()

        val totalHeight = size.height
        if (totalHeight <= 0f) return@drawWithContent

        val topPx = topFadeHeight.toPx().coerceIn(0f, totalHeight * 0.45f)
        val bottomPx = bottomFadeHeight.toPx().coerceIn(0f, totalHeight * 0.45f)

        val topRatio = if (topPx > 0f) topPx / totalHeight else 0f
        val bottomRatio = if (bottomPx > 0f) (totalHeight - bottomPx) / totalHeight else 1f

        val colorStops = buildList {
            if (topPx > 0f) {
                add(0f to Color.Transparent)
                add((topRatio * 0.45f) to Color.Black.copy(alpha = 0.35f))
                add(topRatio to Color.Black)
            } else {
                add(0f to Color.Black)
            }

            if (bottomPx > 0f) {
                add(bottomRatio to Color.Black)
                add((bottomRatio + (1f - bottomRatio) * 0.55f) to Color.Black.copy(alpha = 0.35f))
                add(1f to Color.Transparent)
            } else {
                add(1f to Color.Black)
            }
        }.toTypedArray()

        drawRect(
            brush = Brush.verticalGradient(
                colorStops = colorStops,
                startY = 0f,
                endY = totalHeight
            ),
            blendMode = BlendMode.DstIn
        )
    }

/**
 * Convenience alias for a top-edge progressive fade mask applied directly to a scrollable container.
 */
fun Modifier.topEdgeFade(height: Dp = 64.dp): Modifier =
    verticalFadeMask(topFadeHeight = height, bottomFadeHeight = 0.dp)

/**
 * Subtle hairline border color tuned for flat M3 Expressive tonal grouping.
 */
@Composable
fun expressiveHairlineBorder(
    alpha: Float = 0.42f,
    color: Color = MaterialTheme.colorScheme.outlineVariant
): BorderStroke = BorderStroke(1.dp, color.copy(alpha = alpha))

/**
 * Flat tonal section container using Material 3 Expressive surface hierarchy
 * with optional subtle hairline border and zero heavy drop shadows.
 */
@Composable
fun ExpressiveSectionSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    border: BorderStroke? = expressiveHairlineBorder(0.36f),
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = border,
        content = content
    )
}

/**
 * Detached floating capsule styled after Gemini / M3 Expressive control bars.
 */
@Composable
fun FloatingControlCapsule(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    border: BorderStroke? = expressiveHairlineBorder(0.5f),
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        border = border,
        content = content
    )
}

/**
 * Circular or pill-shaped floating icon action holder for overlay headers.
 */
@Composable
fun HeaderActionPill(
    modifier: Modifier = Modifier,
    isScrolled: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (isScrolled) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.82f)
        },
        animationSpec = tween(220),
        label = "header_pill_bg"
    )
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = bgColor,
        border = expressiveHairlineBorder(if (isScrolled) 0.45f else 0.28f),
        tonalElevation = 0.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 2.dp),
            content = content
        )
    }
}

/**
 * Edge-to-edge overlay header that sits over a scrollable container with a `verticalFadeMask`.
 * Smoothly blends its subtle gradient backdrop and hairline divider when scrolled.
 */
@Composable
fun ExpressiveTopHeader(
    title: String,
    isScrolled: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backTestTag: String = "back_button",
    backContentDescription: String = "Volver",
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val topBackdropColor by animateColorAsState(
        targetValue = if (isScrolled) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.0f)
        },
        animationSpec = tween(220),
        label = "header_top_backdrop"
    )
    val midBackdropColor by animateColorAsState(
        targetValue = if (isScrolled) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.0f)
        },
        animationSpec = tween(220),
        label = "header_mid_backdrop"
    )
    val dividerColor by animateColorAsState(
        targetValue = if (isScrolled) {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(220),
        label = "header_divider"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to topBackdropColor,
                        0.72f to midBackdropColor,
                        1f to Color.Transparent
                    )
                )
            )
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 900.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (navigationIcon != null) {
                navigationIcon()
            } else if (onBack != null) {
                Surface(
                    shape = CircleShape,
                    color = if (isScrolled) {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f)
                    },
                    border = expressiveHairlineBorder(0.32f),
                    tonalElevation = 0.dp
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag(backTestTag)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = backContentDescription,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = actions
            )
        }

        HorizontalDivider(color = dividerColor, thickness = 1.dp)
    }
}

/**
 * Spacer reserving top room under an overlay `ExpressiveTopHeader` while accounting for status bar insets.
 */
@Composable
fun ExpressiveTopContentSpacer(extraHeight: Dp = 76.dp) {
    Spacer(
        modifier = Modifier
            .statusBarsPadding()
            .height(extraHeight)
    )
}

/**
 * Safe bottom padding modifier for detached floating bars that sit above the navigation bar and IME.
 */
@Composable
fun Modifier.floatingBottomInset(extraBottom: Dp = 12.dp): Modifier = this
    .windowInsetsPadding(WindowInsets.navigationBars)
    .imePadding()
    .padding(bottom = extraBottom)

/**
 * Soft bottom gradient backdrop used directly behind a floating bottom capsule so
 * controls stay legible without introducing a hard opaque bar edge.
 */
@Composable
fun FloatingBottomScrim(
    modifier: Modifier = Modifier,
    height: Dp = 112.dp
) {
    val surface = MaterialTheme.colorScheme.surface
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        surface.copy(alpha = 0.52f),
                        surface.copy(alpha = 0.88f)
                    )
                )
            )
    )
}
