package com.example.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun StudioAmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .drawBehind {
                // Top-left deep amethyst nebula glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ElectricViolet.copy(alpha = 0.22f),
                            DeepIndigo.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.15f, size.height * 0.08f),
                        radius = size.maxDimension * 0.55f
                    ),
                    center = Offset(size.width * 0.15f, size.height * 0.08f),
                    radius = size.maxDimension * 0.55f
                )
                // Mid-right cyber fuchsia accent bloom
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            CyberFuchsia.copy(alpha = 0.13f),
                            RoyalPurple.copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.92f, size.height * 0.42f),
                        radius = size.maxDimension * 0.48f
                    ),
                    center = Offset(size.width * 0.92f, size.height * 0.42f),
                    radius = size.maxDimension * 0.48f
                )
                // Bottom-left subtle cool violet glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            RoyalPurple.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.2f, size.height * 0.92f),
                        radius = size.maxDimension * 0.45f
                    ),
                    center = Offset(size.width * 0.2f, size.height * 0.92f),
                    radius = size.maxDimension * 0.45f
                )
            },
        content = content
    )
}

fun Modifier.glassPanel(
    shape: Shape = RoundedCornerShape(22.dp),
    containerColor: Color = GlassSurface,
    borderAccent: Color = GlassBorder,
    borderWidth: Dp = 1.dp
): Modifier = this
    .clip(shape)
    .background(
        brush = Brush.verticalGradient(
            colors = listOf(
                containerColor.copy(alpha = (containerColor.alpha + 0.08f).coerceAtMost(0.95f)),
                containerColor
            )
        )
    )
    .border(
        BorderStroke(
            width = borderWidth,
            brush = Brush.linearGradient(
                colors = listOf(
                    GlassHighlight.copy(alpha = 0.28f),
                    borderAccent,
                    GlassBorderSubtle
                )
            )
        ),
        shape = shape
    )

val PrimaryGradientBrush = Brush.horizontalGradient(
    colors = listOf(RoyalPurple, ElectricViolet, NeonAmethyst)
)
