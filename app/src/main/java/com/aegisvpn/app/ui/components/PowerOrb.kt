package com.aegisvpn.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.aegisvpn.app.model.VpnStatus
import com.aegisvpn.app.ui.theme.AmberConnecting
import com.aegisvpn.app.ui.theme.CyanAccent
import com.aegisvpn.app.ui.theme.EmeraldPrimary
import com.aegisvpn.app.ui.theme.ObsidianBorder
import com.aegisvpn.app.ui.theme.ObsidianCard
import com.aegisvpn.app.ui.theme.ObsidianCardElevated
import com.aegisvpn.app.ui.theme.RoseError
import com.aegisvpn.app.ui.theme.TextSecondary

@Composable
fun PowerOrb(
    status: VpnStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor by animateColorAsState(
        targetValue = when (status) {
            VpnStatus.CONNECTED -> EmeraldPrimary
            VpnStatus.CONNECTING -> AmberConnecting
            VpnStatus.DISCONNECTING -> CyanAccent
            VpnStatus.ERROR -> RoseError
            VpnStatus.DISCONNECTED -> TextSecondary
        },
        animationSpec = tween(450),
        label = "orbAccent"
    )

    val secondaryAccent by animateColorAsState(
        targetValue = when (status) {
            VpnStatus.CONNECTED -> CyanAccent
            VpnStatus.CONNECTING -> EmeraldPrimary
            VpnStatus.ERROR -> RoseError
            else -> ObsidianBorder
        },
        animationSpec = tween(450),
        label = "orbSecondary"
    )

    val transition = rememberInfiniteTransition(label = "orbPulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulsePhase"
    )
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spinnerAngle"
    )

    val buttonScale by animateFloatAsState(
        targetValue = if (status == VpnStatus.CONNECTED) 1.03f else 1f,
        animationSpec = tween(350),
        label = "orbScale"
    )

    Box(
        modifier = modifier.size(230.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(230.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f

            // Ambient radial glow behind the orb
            if (status == VpnStatus.CONNECTED || status == VpnStatus.CONNECTING) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.28f),
                            accentColor.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxRadius
                    ),
                    radius = maxRadius,
                    center = center
                )

                // Expanding sonar ring
                val ringRadius = maxRadius * (0.58f + pulse * 0.40f)
                drawCircle(
                    color = accentColor.copy(alpha = (1f - pulse) * 0.42f),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Static outer guide ring
            drawCircle(
                color = if (status == VpnStatus.CONNECTED) {
                    accentColor.copy(alpha = 0.25f)
                } else {
                    ObsidianBorder.copy(alpha = 0.6f)
                },
                radius = maxRadius * 0.72f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Rotating arc when connecting/disconnecting
            if (status == VpnStatus.CONNECTING || status == VpnStatus.DISCONNECTING) {
                val arcSize = Size(maxRadius * 1.44f, maxRadius * 1.44f)
                val arcTopLeft = Offset(
                    center.x - arcSize.width / 2f,
                    center.y - arcSize.height / 2f
                )
                rotate(degrees = sweepAngle, pivot = center) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentColor.copy(alpha = 0.4f),
                                accentColor
                            ),
                            center = center
                        ),
                        startAngle = 0f,
                        sweepAngle = 220f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        // Tactile circular power button
        Box(
            modifier = Modifier
                .scale(buttonScale)
                .size(134.dp)
                .clip(CircleShape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = if (status == VpnStatus.CONNECTED) {
                            listOf(Color(0xFF0E2B24), Color(0xFF081B18))
                        } else {
                            listOf(ObsidianCardElevated, ObsidianCard)
                        }
                    )
                )
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            accentColor.copy(alpha = if (status == VpnStatus.CONNECTED) 0.9f else 0.45f),
                            secondaryAccent.copy(alpha = if (status == VpnStatus.CONNECTED) 0.7f else 0.25f)
                        )
                    ),
                    shape = CircleShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (status == VpnStatus.CONNECTED) {
                    Icons.Rounded.Shield
                } else {
                    Icons.Rounded.PowerSettingsNew
                },
                contentDescription = "Toggle VPN connection",
                tint = accentColor,
                modifier = Modifier.size(54.dp)
            )
        }
    }
}
