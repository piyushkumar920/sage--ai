package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.SageAmbientBlue
import com.example.ui.theme.SageAmbientPurple
import com.example.ui.theme.SageAmbientViolet
import com.example.ui.theme.SageBackground
import com.example.ui.theme.SageGlassBorder
import com.example.ui.theme.SageGlassBorderGlow
import com.example.ui.theme.SageGlassBorderSubtle
import com.example.ui.theme.SageGlassL1
import com.example.ui.theme.SageGlassL2
import com.example.ui.theme.SageGlassL3
import com.example.ui.theme.SageGlassL4
import com.example.ui.theme.SageGlowEnd
import com.example.ui.theme.SageGlowStart
import com.example.ui.theme.SagePrimary
import com.example.ui.theme.SagePrimaryLight
import com.example.ui.theme.SagePrimaryStart
import com.example.ui.theme.SageTextMuted
import com.example.ui.theme.SageTextPrimary
import com.example.ui.theme.SageTextSecondary

enum class GlassLevel {
    L1, // Subtle base card surface
    L2, // Elevated glass card surface
    L3, // Highlighted / active glass surface
    L4  // Floating sheet / dock surface
}

enum class GlassButtonVariant {
    Primary,
    Secondary,
    Outline,
    Ghost
}

/**
 * Deep obsidian midnight backdrop with subtle purple/violet/cyan ambient gradient glows.
 */
@Composable
fun AmbientGlowBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        SageBackground,
                        Color(0xFF0E0B1D),
                        Color(0xFF080710)
                    )
                )
            )
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SageAmbientPurple,
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.14f),
                        radius = size.maxDimension * 0.55f
                    ),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.18f, size.height * 0.14f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SageAmbientBlue,
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.42f),
                        radius = size.maxDimension * 0.48f
                    ),
                    radius = size.maxDimension * 0.48f,
                    center = Offset(size.width * 0.85f, size.height * 0.42f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SageAmbientViolet,
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.45f, size.height * 0.88f),
                        radius = size.maxDimension * 0.52f
                    ),
                    radius = size.maxDimension * 0.52f,
                    center = Offset(size.width * 0.45f, size.height * 0.88f)
                )
            },
        content = content
    )
}

/**
 * Dark luxury purple-tinted glass card with subtle gradient border.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    level: GlassLevel = GlassLevel.L2,
    shape: Shape = RoundedCornerShape(20.dp),
    border: BorderStroke? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    glowColor: Color? = null,
    glowBorder: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 650f),
        label = "card_press_scale"
    )

    val containerBrush = when (level) {
        GlassLevel.L1 -> Brush.verticalGradient(listOf(SageGlassL1, Color(0xFF100E1F)))
        GlassLevel.L2 -> Brush.verticalGradient(listOf(SageGlassL2, SageGlassL1))
        GlassLevel.L3 -> Brush.verticalGradient(listOf(SageGlassL3, SageGlassL2))
        GlassLevel.L4 -> Brush.verticalGradient(listOf(SageGlassL4, SageGlassL3))
    }

    val resolvedBorderBrush = when {
        borderColor != null -> Brush.linearGradient(
            listOf(
                borderColor.copy(alpha = 0.85f),
                borderColor.copy(alpha = 0.45f)
            )
        )
        glowColor != null -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.25f),
                glowColor.copy(alpha = 0.65f),
                Color.White.copy(alpha = 0.08f)
            )
        )
        glowBorder -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.26f),
                SagePrimaryLight.copy(alpha = 0.65f),
                SageGlowEnd.copy(alpha = 0.35f)
            )
        )
        level == GlassLevel.L1 -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.10f),
                SageGlassBorderSubtle
            )
        )
        else -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.16f),
                SageGlassBorderGlow.copy(alpha = 0.30f),
                Color.White.copy(alpha = 0.05f)
            )
        )
    }

    val borderModifier = if (border != null) {
        Modifier.border(border, shape)
    } else {
        Modifier.border(borderWidth, resolvedBorderBrush, shape)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(containerBrush)
            .then(borderModifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = onClick
                    )
                } else Modifier
            ),
        content = content
    )
}

/**
 * Purple gradient primary button & frosted glass secondary/outline buttons.
 */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    variant: GlassButtonVariant = GlassButtonVariant.Primary,
    isPrimary: Boolean = (variant == GlassButtonVariant.Primary),
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(16.dp)
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 650f),
        label = "button_press_scale"
    )

    val resolvedVariant = if (!isPrimary && variant == GlassButtonVariant.Primary) {
        GlassButtonVariant.Secondary
    } else {
        variant
    }

    val backgroundBrush = when (resolvedVariant) {
        GlassButtonVariant.Primary -> Brush.linearGradient(
            listOf(SagePrimaryStart, SagePrimary)
        )
        GlassButtonVariant.Secondary -> Brush.linearGradient(
            listOf(SageGlassL3, SageGlassL2)
        )
        GlassButtonVariant.Outline -> Brush.linearGradient(
            listOf(Color.Transparent, Color.Transparent)
        )
        GlassButtonVariant.Ghost -> Brush.linearGradient(
            listOf(Color.Transparent, Color.Transparent)
        )
    }

    val borderBrush = when (resolvedVariant) {
        GlassButtonVariant.Primary -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.42f),
                SagePrimaryLight.copy(alpha = 0.65f)
            )
        )
        GlassButtonVariant.Secondary -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.18f),
                SageGlassBorderGlow.copy(alpha = 0.35f)
            )
        )
        GlassButtonVariant.Outline -> Brush.linearGradient(
            listOf(
                SagePrimaryLight.copy(alpha = 0.7f),
                SageGlowEnd.copy(alpha = 0.5f)
            )
        )
        GlassButtonVariant.Ghost -> Brush.linearGradient(
            listOf(Color.Transparent, Color.Transparent)
        )
    }

    val contentColor = when (resolvedVariant) {
        GlassButtonVariant.Primary -> Color.White
        GlassButtonVariant.Secondary -> SageTextPrimary
        GlassButtonVariant.Outline -> SagePrimaryLight
        GlassButtonVariant.Ghost -> SageTextSecondary
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(shape)
            .background(backgroundBrush)
            .then(
                if (resolvedVariant != GlassButtonVariant.Ghost) {
                    Modifier.border(1.dp, borderBrush, shape)
                } else Modifier
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Purple-gradient interactive filter/category chip.
 */
@Composable
fun GlassChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 650f),
        label = "chip_scale"
    )

    val backgroundColor by animateColorAsState(
        targetValue = if (selected) SagePrimary else SageGlassL1,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "chip_bg"
    )

    val borderColor by animateColorAsState(
        targetValue = if (selected) SagePrimaryLight else SageGlassBorder,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "chip_border"
    )

    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else SageTextSecondary,
        animationSpec = tween(160, easing = FastOutSlowInEasing),
        label = "chip_text"
    )

    val chipShape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(chipShape)
            .background(
                if (selected) {
                    Brush.linearGradient(listOf(SagePrimaryStart, SagePrimary))
                } else {
                    Brush.linearGradient(listOf(backgroundColor, backgroundColor))
                }
            )
            .border(1.dp, borderColor, chipShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) Color.White else SagePrimaryLight,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

/**
 * Translucent tonal status badge.
 */
@Composable
fun GlassBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val badgeShape = RoundedCornerShape(8.dp)

    Box(
        modifier = modifier
            .clip(badgeShape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.38f), badgeShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp
            )
        }
    }
}

/**
 * Floating dark-purple glass bottom navigation dock with glowing purple active indicator.
 */
@Composable
fun GlassDock(
    currentTab: com.example.NavTab,
    onTabSelected: (com.example.NavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeIndex = when (currentTab) {
        com.example.NavTab.HOME -> 0
        com.example.NavTab.EXPLORE -> 1
        com.example.NavTab.PROGRESS -> 2
        com.example.NavTab.SETTINGS -> 3
    }

    val animatedIndex by animateFloatAsState(
        targetValue = activeIndex.toFloat(),
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = 500f
        ),
        label = "dock_active_pill"
    )

    val dockShape = RoundedCornerShape(24.dp)
    val pillShape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("bottom_navigation_bar"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dockShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xF01C1736),
                            Color(0xF5120F24)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.24f),
                            SageGlowStart.copy(alpha = 0.45f),
                            SageGlowEnd.copy(alpha = 0.22f)
                        )
                    ),
                    shape = dockShape
                )
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val tabWidth = maxWidth / 4

                // Glowing purple gradient active indicator pill
                Box(
                    modifier = Modifier
                        .offset(x = tabWidth * animatedIndex)
                        .width(tabWidth)
                        .height(54.dp)
                        .clip(pillShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    SagePrimaryStart.copy(alpha = 0.85f),
                                    SagePrimary.copy(alpha = 0.75f)
                                )
                            )
                        )
                        .border(
                            1.dp,
                            Brush.linearGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.35f),
                                    SagePrimaryLight.copy(alpha = 0.45f)
                                )
                            ),
                            pillShape
                        )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassDockItem(
                        selected = currentTab == com.example.NavTab.HOME,
                        onClick = { onTabSelected(com.example.NavTab.HOME) },
                        icon = Icons.Default.Home,
                        label = "Home",
                        testTag = "nav_tab_home",
                        pillShape = pillShape,
                        modifier = Modifier.weight(1f)
                    )
                    GlassDockItem(
                        selected = currentTab == com.example.NavTab.EXPLORE,
                        onClick = { onTabSelected(com.example.NavTab.EXPLORE) },
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        label = "Explore",
                        testTag = "nav_tab_explore",
                        pillShape = pillShape,
                        modifier = Modifier.weight(1f)
                    )
                    GlassDockItem(
                        selected = currentTab == com.example.NavTab.PROGRESS,
                        onClick = { onTabSelected(com.example.NavTab.PROGRESS) },
                        icon = Icons.Default.BarChart,
                        label = "Progress",
                        testTag = "nav_tab_progress",
                        pillShape = pillShape,
                        modifier = Modifier.weight(1f)
                    )
                    GlassDockItem(
                        selected = currentTab == com.example.NavTab.SETTINGS,
                        onClick = { onTabSelected(com.example.NavTab.SETTINGS) },
                        icon = Icons.Default.Settings,
                        label = "Settings",
                        testTag = "nav_tab_settings",
                        pillShape = pillShape,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun GlassDockItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
    testTag: String,
    modifier: Modifier = Modifier,
    pillShape: Shape = RoundedCornerShape(18.dp)
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 650f),
        label = "dock_item_scale"
    )

    val tint by animateColorAsState(
        targetValue = if (selected) Color.White else SageTextMuted,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "dock_tint"
    )

    Box(
        modifier = modifier
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(pillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
            Spacer(modifier = Modifier.size(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}
