package com.example.ui.compose.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.compose.theme.LocalVaultixPalette

/**
 * Core frosted-glass container layering:
 * 1. Diffused ambient outer shadow
 * 2. Hardware-blurred frosted diffusion backdrop (API 31+ via Modifier.blur)
 * 3. Semi-transparent glass body + diagonal light-refraction sheen
 * 4. Subtle top specular inner highlight + bright translucent hairline border
 * 5. Unblurred, razor-sharp foreground content
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    surfaceColor: Color = LocalVaultixPalette.current.glassSurface,
    borderColor: Color = LocalVaultixPalette.current.glassBorder,
    borderSoftColor: Color = LocalVaultixPalette.current.glassBorderSoft,
    highlightColor: Color = LocalVaultixPalette.current.glassHighlight,
    blurTint: Color = LocalVaultixPalette.current.glassBlurTint,
    blurRadius: Dp = 16.dp,
    borderWidth: Dp = 1.dp,
    shadowElevation: Dp = 12.dp,
    shadowColor: Color = LocalVaultixPalette.current.ambientShadow,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val borderBrush = remember(borderColor, borderSoftColor) {
        Brush.linearGradient(
            colors = listOf(
                borderColor,
                borderSoftColor,
                borderColor.copy(alpha = (borderColor.alpha * 0.85f).coerceIn(0f, 1f))
            )
        )
    }

    val refractionBrush = remember(highlightColor) {
        Brush.linearGradient(
            colors = listOf(
                highlightColor.copy(alpha = (highlightColor.alpha * 0.45f).coerceIn(0f, 1f)),
                Color.Transparent,
                highlightColor.copy(alpha = (highlightColor.alpha * 0.14f).coerceIn(0f, 1f))
            )
        )
    }

    val topRimHighlightBrush = remember(highlightColor) {
        Brush.verticalGradient(
            colors = listOf(
                highlightColor.copy(alpha = (highlightColor.alpha * 0.65f).coerceIn(0f, 1f)),
                Color.Transparent
            )
        )
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = shadowColor,
                spotColor = shadowColor
            )
            .clip(shape),
        propagateMinConstraints = true
    ) {
        // Layer 1: Dedicated blurred frosted glass backdrop (never blurs foreground content)
        Box(
            modifier = Modifier
                .matchParentSize()
                .blur(radius = blurRadius, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            blurTint,
                            surfaceColor.copy(alpha = (surfaceColor.alpha * 0.6f).coerceIn(0f, 1f))
                        )
                    )
                )
        )

        // Layer 2: Semi-transparent glass body + diagonal light-refraction highlight
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(surfaceColor)
                .background(refractionBrush)
        )

        // Layer 3: Subtle upper inner highlight sheen + crisp translucent glass border
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(1.dp)
                .clip(shape)
                .background(topRimHighlightBrush)
        )

        Box(
            modifier = Modifier
                .matchParentSize()
                .border(BorderStroke(borderWidth, borderBrush), shape)
        )

        // Layer 4: Unblurred foreground content
        Box(
            contentAlignment = contentAlignment,
            content = content
        )
    }
}

/**
 * Refined frosted-glass card with layered inner highlights, blurred glass depth,
 * bright translucent border, and soft ambient shadow.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(30.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 28.dp),
    elevated: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalVaultixPalette.current
    GlassSurface(
        modifier = modifier,
        shape = shape,
        surfaceColor = if (elevated) palette.glassSurfaceElevated else palette.glassSurface,
        borderColor = palette.glassBorder,
        borderSoftColor = palette.glassBorderSoft,
        highlightColor = palette.glassHighlight,
        blurTint = palette.glassBlurTint,
        blurRadius = 20.dp,
        borderWidth = 1.1.dp,
        shadowElevation = if (elevated) 20.dp else 14.dp,
        shadowColor = palette.ambientShadow,
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.padding(contentPadding),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/**
 * Compact burnt-orange or frosted-glass pill button with blurred luminous backing,
 * subtle top glass sheen, translucent rim, and spring press feedback.
 */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = true,
    isDanger: Boolean = false,
    enabled: Boolean = true,
    height: Dp = 48.dp
) {
    val palette = LocalVaultixPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glassButtonScale"
    )
    val shape = RoundedCornerShape(height / 2)

    if (isPrimary || isDanger) {
        val startColor = if (isDanger) palette.danger else palette.buttonOrange
        val endColor = if (isDanger) Color(0xFF9B2222) else palette.primaryOrange
        val shadowTint = if (isDanger) palette.danger.copy(alpha = 0.36f) else palette.orangeShadow

        Box(
            modifier = modifier
                .height(height)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = if (enabled) 1f else 0.55f
                }
                .shadow(
                    elevation = 12.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = shadowTint,
                    spotColor = shadowTint
                )
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            // Blurred luminous backing
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(10.dp, BlurredEdgeTreatment.Unbounded)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(startColor, endColor)
                        )
                    )
            )
            // Primary burnt-orange glass fill
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                startColor.copy(alpha = 0.94f),
                                endColor.copy(alpha = 0.98f)
                            )
                        )
                    )
            )
            // Top glass specular sheen
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.30f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.08f)
                            )
                        )
                    )
            )
            // Luminous hairline border
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.52f),
                                Color.White.copy(alpha = 0.16f)
                            )
                        ),
                        shape = shape
                    )
            )

            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = palette.textOnOrange,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    color = palette.textOnOrange,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        GlassSurface(
            modifier = modifier
                .height(height)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = if (enabled) 1f else 0.55f
                }
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                ),
            shape = shape,
            surfaceColor = palette.glassSurfaceElevated,
            blurRadius = 14.dp,
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = palette.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = text,
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Compact pill-shaped filter tab:
 * - Selected: burnt-orange glass fill with subtle top highlight & white text
 * - Unselected: frosted-glass surface with thin translucent border & dark text
 */
@Composable
fun GlassTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 46.dp
) {
    val palette = LocalVaultixPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glassTabScale"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) palette.textOnOrange else palette.textPrimary,
        animationSpec = tween(180),
        label = "glassTabContentColor"
    )
    val shape = RoundedCornerShape(height / 2)

    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (selected) 10.dp else 8.dp,
                shape = shape,
                clip = false,
                ambientColor = if (selected) palette.orangeShadow else palette.ambientShadow,
                spotColor = if (selected) palette.orangeShadow else palette.ambientShadow
            )
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(10.dp, BlurredEdgeTreatment.Unbounded)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(palette.buttonOrange, palette.primaryOrange)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                palette.buttonOrange,
                                palette.primaryOrange
                            )
                        )
                    )
            )
            // Subtle glass top highlight
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.28f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.50f),
                                Color.White.copy(alpha = 0.16f)
                            )
                        ),
                        shape = shape
                    )
            )
        } else {
            // Frosted-glass unselected pill
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(14.dp, BlurredEdgeTreatment.Unbounded)
                    .background(palette.glassBlurTint)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(palette.glassSurface)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                palette.glassHighlight.copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                palette.glassBorder,
                                palette.glassBorderSoft
                            )
                        ),
                        shape = shape
                    )
            )
        }

        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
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
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                color = contentColor,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact circular frosted-glass icon button for header & contextual actions.
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    tint: Color = LocalVaultixPalette.current.textPrimary
) {
    val palette = LocalVaultixPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glassIconButtonScale"
    )

    GlassSurface(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        shape = CircleShape,
        surfaceColor = palette.glassSurfaceElevated,
        blurRadius = 14.dp,
        shadowElevation = 9.dp
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Floating frosted-glass bottom navigation bar with:
 * - Settings
 * - Slightly elevated central Add button in burnt orange
 * - Theme
 * Respects system navigation gesture insets cleanly.
 */
@Composable
fun GlassBottomNavigation(
    onSettingsClick: () -> Unit,
    onAddClick: () -> Unit,
    onThemeClick: () -> Unit,
    isThemeSelected: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultixPalette.current
    val barShape = RoundedCornerShape(39.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Container height allows the central burnt-orange Add button to subtly rise above the bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            // Frosted-glass pill bar (76dp height)
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp),
                shape = barShape,
                surfaceColor = palette.glassSurfaceElevated,
                borderColor = palette.glassBorder,
                borderSoftColor = palette.glassBorderSoft,
                blurRadius = 18.dp,
                shadowElevation = 16.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    BottomNavActionItem(
                        icon = Icons.Rounded.Settings,
                        label = stringResource(R.string.action_settings),
                        selected = false,
                        onClick = onSettingsClick,
                        modifier = Modifier.weight(1f)
                    )

                    // Spacer slot for the centered elevated Add button + label
                    Spacer(modifier = Modifier.weight(1f))

                    BottomNavActionItem(
                        icon = Icons.Outlined.LightMode,
                        label = stringResource(R.string.action_theme),
                        selected = isThemeSelected,
                        onClick = onThemeClick,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Elevated Center Burnt-Orange Add Button + Label
            val addInteraction = remember { MutableInteractionSource() }
            val addPressed by addInteraction.collectIsPressedAsState()
            val addScale by animateFloatAsState(
                targetValue = if (addPressed) 0.93f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "bottomAddScale"
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .clickable(
                        interactionSource = addInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = onAddClick
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Soft glass halo framing the elevated burnt-orange circle
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .graphicsLayer {
                            scaleX = addScale
                            scaleY = addScale
                        }
                        .shadow(
                            elevation = 12.dp,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = palette.orangeShadow,
                            spotColor = palette.orangeShadow
                        )
                        .clip(CircleShape)
                        .background(
                            if (palette.isDark) Color(0xFF2B2522).copy(alpha = 0.85f)
                            else Color.White.copy(alpha = 0.82f)
                        )
                        .border(1.dp, palette.glassBorder, CircleShape)
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(palette.buttonOrange, palette.primaryOrange)
                                )
                            )
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.28f),
                                        Color.Transparent
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.vault_add),
                            tint = palette.textOnOrange,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = stringResource(R.string.vault_add),
                    color = palette.textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BottomNavActionItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultixPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bottomItemScale"
    )
    val tint = if (selected) palette.buttonOrange else palette.textPrimary
    val labelColor = if (selected) palette.buttonOrange else palette.textSecondary

    Column(
        modifier = modifier
            .height(62.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(24.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = labelColor,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * Compact Vaultix frosted-glass shield + burnt-orange padlock emblem for the header.
 */
@Composable
fun VaultixShieldLogo(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val palette = LocalVaultixPalette.current
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height

            fun shieldPath(inset: Float): Path {
                val left = inset
                val right = w - inset
                val top = inset
                val bottom = h - inset
                val midX = w * 0.5f
                return Path().apply {
                    moveTo(midX, top)
                    cubicTo(
                        w * 0.72f, top + (h * 0.04f),
                        right - (w * 0.04f), top + (h * 0.11f),
                        right, top + (h * 0.18f)
                    )
                    lineTo(right, h * 0.48f)
                    cubicTo(
                        right, h * 0.74f,
                        w * 0.72f, h * 0.89f,
                        midX, bottom
                    )
                    cubicTo(
                        w * 0.28f, h * 0.89f,
                        left, h * 0.74f,
                        left, h * 0.48f
                    )
                    lineTo(left, top + (h * 0.18f))
                    cubicTo(
                        left + (w * 0.04f), top + (h * 0.11f),
                        w * 0.28f, top + (h * 0.04f),
                        midX, top
                    )
                    close()
                }
            }

            // Outer frosted-glass shield halo
            val outerShield = shieldPath(w * 0.04f)
            drawPath(
                path = outerShield,
                color = if (palette.isDark) Color(0x55FFFFFF) else Color(0x99FFFFFF)
            )
            drawPath(
                path = outerShield,
                color = if (palette.isDark) Color(0x44FFFFFF) else Color(0xFFEBD9CC),
                style = Stroke(width = w * 0.035f, join = StrokeJoin.Round)
            )

            // Inner burnt-orange shield
            val innerShield = shieldPath(w * 0.15f)
            drawPath(
                path = innerShield,
                brush = Brush.verticalGradient(
                    colors = listOf(palette.buttonOrange, palette.primaryOrange)
                )
            )

            // Crisp white padlock shackle
            val shackleLeft = w * 0.41f
            val shackleRight = w * 0.59f
            val shackleTop = h * 0.30f
            val shackleBottom = h * 0.46f
            drawArc(
                color = Color.White,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(shackleLeft, shackleTop),
                size = Size(shackleRight - shackleLeft, (shackleBottom - shackleTop) * 1.15f),
                style = Stroke(width = w * 0.065f, cap = StrokeCap.Round)
            )

            // Padlock body
            val bodyLeft = w * 0.36f
            val bodyTop = h * 0.44f
            val bodyW = w * 0.28f
            val bodyH = h * 0.24f
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(bodyLeft, bodyTop),
                size = Size(bodyW, bodyH),
                cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
            )

            // Keyhole cutout dot
            drawCircle(
                color = palette.primaryOrange,
                radius = w * 0.032f,
                center = Offset(w * 0.5f, bodyTop + bodyH * 0.44f)
            )
            drawLine(
                color = palette.primaryOrange,
                start = Offset(w * 0.5f, bodyTop + bodyH * 0.46f),
                end = Offset(w * 0.5f, bodyTop + bodyH * 0.72f),
                strokeWidth = w * 0.036f,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Compact layered stacked-photo illustration with a small circular glass badge + burnt-orange '+'
 * for the empty vault card.
 */
@Composable
fun EmptyVaultIllustration(
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultixPalette.current
    Box(
        modifier = modifier
            .width(114.dp)
            .height(90.dp),
        contentAlignment = Alignment.Center
    ) {
        // Back frosted photo card (tilted left)
        GlassSurface(
            modifier = Modifier
                .size(width = 66.dp, height = 56.dp)
                .offset(x = (-14).dp, y = 2.dp)
                .graphicsLayer { rotationZ = -13f },
            shape = RoundedCornerShape(12.dp),
            surfaceColor = if (palette.isDark) Color(0x44FFFFFF) else Color(0x52FFFFFF),
            blurRadius = 10.dp,
            shadowElevation = 6.dp
        ) {}

        // Middle warm-tinted frosted photo card
        GlassSurface(
            modifier = Modifier
                .size(width = 68.dp, height = 58.dp)
                .offset(x = (-5).dp, y = (-2).dp)
                .graphicsLayer { rotationZ = -6f },
            shape = RoundedCornerShape(13.dp),
            surfaceColor = if (palette.isDark) Color(0x38E87525) else Color(0x5CEAD5C6),
            blurRadius = 10.dp,
            shadowElevation = 7.dp
        ) {}

        // Front frosted glass photo frame with burnt-orange landscape artwork
        GlassSurface(
            modifier = Modifier
                .size(width = 74.dp, height = 60.dp)
                .offset(x = 4.dp, y = (-3).dp)
                .graphicsLayer { rotationZ = 3f },
            shape = RoundedCornerShape(14.dp),
            surfaceColor = if (palette.isDark) Color(0xAA2B2623) else Color(0xC9FFFFFF),
            blurRadius = 12.dp,
            shadowElevation = 10.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.5.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                palette.buttonOrange.copy(alpha = 0.85f),
                                palette.primaryOrange
                            )
                        )
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Sun circle
                    drawCircle(
                        color = Color(0xFFFDF4EC),
                        radius = w * 0.115f,
                        center = Offset(w * 0.27f, h * 0.30f)
                    )

                    // Left primary mountain
                    val leftMountain = Path().apply {
                        moveTo(0f, h)
                        lineTo(w * 0.08f, h * 0.72f)
                        lineTo(w * 0.34f, h * 0.44f)
                        lineTo(w * 0.66f, h * 0.86f)
                        lineTo(w * 0.66f, h)
                        close()
                    }
                    drawPath(
                        path = leftMountain,
                        color = Color(0xFFFBF1E8).copy(alpha = 0.88f)
                    )

                    // Right secondary mountain
                    val rightMountain = Path().apply {
                        moveTo(w * 0.38f, h)
                        lineTo(w * 0.68f, h * 0.56f)
                        lineTo(w, h * 0.88f)
                        lineTo(w, h)
                        close()
                    }
                    drawPath(
                        path = rightMountain,
                        color = Color(0xFFF5E3D3).copy(alpha = 0.72f)
                    )
                }
            }
        }

        // Small circular glass badge with burnt-orange '+'
        GlassSurface(
            modifier = Modifier
                .size(32.dp)
                .align(Alignment.BottomEnd)
                .offset(x = (-10).dp, y = (-6).dp),
            shape = CircleShape,
            surfaceColor = if (palette.isDark) Color(0xCC2C2623) else Color(0xE0FFFFFF),
            borderColor = palette.glassBorder,
            blurRadius = 10.dp,
            shadowElevation = 8.dp
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = palette.primaryOrange,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
