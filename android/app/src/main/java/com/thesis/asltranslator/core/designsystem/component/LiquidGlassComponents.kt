package com.thesis.asltranslator.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
