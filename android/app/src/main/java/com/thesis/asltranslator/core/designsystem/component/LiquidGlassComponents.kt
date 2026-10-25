package com.thesis.asltranslator.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderLight
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassFill
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.JointActiveGreen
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
    highContrastBorder: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val fillColor = if (isDarkTheme) ObsidianGlassFill else CeramicGlassFill
    val borderTop = when {
        highContrastBorder -> ElectricCyan.copy(alpha = 0.85f)
        isDarkTheme -> ObsidianGlassBorderLight
        else -> CeramicGlassBorderLight
    }
    val borderBottom = when {
        highContrastBorder -> ElectricCyan.copy(alpha = 0.45f)
        isDarkTheme -> ObsidianGlassBorderDim
        else -> CeramicGlassBorderDim
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(fillColor)
            .border(
                width = if (highContrastBorder) 1.5.dp else 1.dp,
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
            .size(40.dp)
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
            modifier = Modifier.size(19.dp)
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
            .padding(horizontal = 12.dp, vertical = 7.dp),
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
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (telemetryText.isNotEmpty()) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "• $telemetryText",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    val containerBg = if (isDarkTheme) ObsidianGlassRecessed else Color(0xFFE2E8F0)
    val borderColor = if (isDarkTheme) ObsidianGlassBorderDim else CeramicGlassBorderDim

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(containerBg)
            .border(1.dp, borderColor, CircleShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TranslationDirection.entries.forEach { direction ->
            val selected = direction == currentDirection
            val pillBg by animateColorAsState(
                targetValue = if (selected) ElectricCyan else Color.Transparent,
                label = "dirPillBg"
            )
            val textColor by animateColorAsState(
                targetValue = if (selected) ObsidianDeepCanvas else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "dirTextColor"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(pillBg)
                    .clickable(role = Role.Tab) { onSelectDirection(direction) }
                    .padding(vertical = 9.dp, horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = direction.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = textColor
                )
            }
        }
    }
}

@Composable
fun TelemetryBadge(
    text: String,
    accentColor: Color = JointActiveGreen,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(accentColor.copy(alpha = 0.16f))
            .border(1.dp, accentColor.copy(alpha = 0.55f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = accentColor
        )
    }
}
