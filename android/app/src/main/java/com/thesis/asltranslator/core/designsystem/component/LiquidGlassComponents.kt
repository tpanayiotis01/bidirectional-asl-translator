package com.thesis.asltranslator.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderLight
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassFill
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.ObsidianDeepCanvas
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderLight
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassFill
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassRecessed
import com.thesis.asltranslator.core.model.TranslationDirection

@Composable
fun LiquidGlassCard(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val fillColor = if (isDarkTheme) ObsidianGlassFill else CeramicGlassFill
    val borderTop = if (isDarkTheme) ObsidianGlassBorderLight else CeramicGlassBorderLight
    val borderBottom = if (isDarkTheme) ObsidianGlassBorderDim else CeramicGlassBorderDim

    Column(
        modifier = modifier
            .clip(shape)
            .background(fillColor)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(borderTop, borderBottom)),
                shape = shape
            )
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDesc: String,
    onClick: () -> Unit,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    activeTint: Color = ElectricCyan
) {
    val bgColor by animateColorAsState(
        targetValue = when {
            isActive && isDarkTheme -> activeTint.copy(alpha = 0.22f)
            isActive && !isDarkTheme -> activeTint.copy(alpha = 0.18f)
            isDarkTheme -> ObsidianGlassFill
            else -> CeramicGlassFill
        },
        label = "glassBtnBg"
    )
    val borderColor = when {
        isActive -> activeTint.copy(alpha = 0.75f)
        isDarkTheme -> ObsidianGlassBorderLight
        else -> CeramicGlassBorderDim
    }
    val iconTint = when {
        isActive -> activeTint
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(1.dp, borderColor, CircleShape)
            .semantics { contentDescription = contentDesc }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    telemetryText: String,
    indicatorColor: Color,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "statusPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotScale"
    )

    val fillColor = if (isDarkTheme) ObsidianGlassFill else CeramicGlassFill
    val borderColor = if (isDarkTheme) ObsidianGlassBorderLight else CeramicGlassBorderDim

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(fillColor)
            .border(1.dp, borderColor, CircleShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(indicatorColor)
        )
        Spacer(modifier = Modifier.width(8.dp))
        // Truncate long status text cleanly so right-side icon buttons are never squeezed off-screen
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (telemetryText.isNotEmpty()) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "• $telemetryText",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Reusable smooth sliding segmented control supporting both tap-to-slide and horizontal finger drag.
 * Used for Sign <-> Text mode switching and all segmented controls inside Settings.
 */
@Composable
fun <T> SlidingSegmentedControl(
    options: List<Pair<String, T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp
) {
    val containerBg = if (isDarkTheme) ObsidianGlassRecessed else Color(0xFFDCE4F0)
    val borderColor = if (isDarkTheme) ObsidianGlassBorderDim else CeramicGlassBorderDim
    val selectedIndex = options.indexOfFirst { it.second == selectedValue }.coerceAtLeast(0)
    val latestOptions by rememberUpdatedState(options)
    val latestSelected by rememberUpdatedState(selectedValue)
    val latestOnSelect by rememberUpdatedState(onSelect)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(containerBg)
            .border(1.dp, borderColor, CircleShape)
            .padding(4.dp)
    ) {
        val count = options.size.coerceAtLeast(1)
        val segmentWidth = maxWidth / count
        val segmentWidthPx = with(LocalDensity.current) { segmentWidth.toPx() }

        // 1. Smooth spring-animated cyan thumb sliding smoothly behind the option labels
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = 0.82f,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "slidingThumbOffset"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(ElectricCyan)
        )

        // 2. Option labels supporting both tap and horizontal finger-drag across segments
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .pointerInput(count, segmentWidthPx) {
                    detectHorizontalDragGestures { change, _ ->
                        val targetIdx = (change.position.x / segmentWidthPx)
                            .toInt()
                            .coerceIn(0, latestOptions.lastIndex)
                        val picked = latestOptions[targetIdx].second
                        if (picked != latestSelected) {
                            latestOnSelect(picked)
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { (label, value) ->
                val selected = value == selectedValue
                val textColor by animateColorAsState(
                    targetValue = if (selected) ObsidianDeepCanvas else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "slidingLabelColor"
                )
                val interactionSource = remember { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab
                        ) { onSelect(value) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun DirectionSegmentedSwitcher(
    currentDirection: TranslationDirection,
    onSelectDirection: (TranslationDirection) -> Unit,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    SlidingSegmentedControl(
        options = TranslationDirection.entries.map { it.label to it },
        selectedValue = currentDirection,
        onSelect = onSelectDirection,
        isDarkTheme = isDarkTheme,
        modifier = modifier,
        height = 44.dp
    )
}
