package com.aegisvpn.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.aegisvpn.app.model.TrafficSample
import com.aegisvpn.app.ui.theme.CyanAccent
import com.aegisvpn.app.ui.theme.EmeraldPrimary
import com.aegisvpn.app.ui.theme.ObsidianBorderSubtle

@Composable
fun TrafficGraph(
    samples: List<TrafficSample>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
    ) {
        val w = size.width
        val h = size.height
        val gridLines = 3
        for (i in 1..gridLines) {
            val y = h * (i.toFloat() / (gridLines + 1))
            drawLine(
                color = ObsidianBorderSubtle,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        if (samples.size < 2) {
            // Subtle baseline when idle
            val y = h * 0.85f
            drawLine(
                color = EmeraldPrimary.copy(alpha = 0.25f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            return@Canvas
        }

        val maxRate = samples
            .maxOf { maxOf(it.rxBytesPerSec, it.txBytesPerSec) }
            .coerceAtLeast(1024L)
            .toFloat()

        val stepX = w / (samples.size - 1).coerceAtLeast(1)

        fun buildPath(selector: (TrafficSample) -> Long): Pair<Path, Path> {
            val line = Path()
            val fill = Path()
            samples.forEachIndexed { idx, sample ->
                val x = idx * stepX
                val ratio = (selector(sample).toFloat() / maxRate).coerceIn(0f, 1f)
                val y = h - (ratio * h * 0.82f) - h * 0.08f
                if (idx == 0) {
                    line.moveTo(x, y)
                    fill.moveTo(x, h)
                    fill.lineTo(x, y)
                } else {
                    val prevX = (idx - 1) * stepX
                    val prevRatio = (selector(samples[idx - 1]).toFloat() / maxRate).coerceIn(0f, 1f)
                    val prevY = h - (prevRatio * h * 0.82f) - h * 0.08f
                    val midX = (prevX + x) / 2f
                    line.cubicTo(midX, prevY, midX, y, x, y)
                    fill.cubicTo(midX, prevY, midX, y, x, y)
                }
            }
            fill.lineTo((samples.size - 1) * stepX, h)
            fill.close()
            return line to fill
        }

        // Download (Emerald)
        val (rxLine, rxFill) = buildPath { it.rxBytesPerSec }
        drawPath(
            path = rxFill,
            brush = Brush.verticalGradient(
                colors = listOf(EmeraldPrimary.copy(alpha = 0.28f), Color.Transparent),
                startY = 0f,
                endY = h
            )
        )
        drawPath(
            path = rxLine,
            color = EmeraldPrimary,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Upload (Cyan)
        val (txLine, txFill) = buildPath { it.txBytesPerSec }
        drawPath(
            path = txFill,
            brush = Brush.verticalGradient(
                colors = listOf(CyanAccent.copy(alpha = 0.16f), Color.Transparent),
                startY = 0f,
                endY = h
            )
        )
        drawPath(
            path = txLine,
            color = CyanAccent,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
