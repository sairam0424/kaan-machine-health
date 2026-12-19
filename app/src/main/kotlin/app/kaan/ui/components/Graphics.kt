package app.kaan.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kaan.ui.theme.KaanTheme

/** The app icon's five sound bars, the middle one amber: the logo, and the picture for empty states. */
@Composable
fun KaanMark(modifier: Modifier = Modifier, size: Dp = 96.dp, bars: Color = MaterialTheme.colorScheme.primary) {
    val accent = KaanTheme.colors.accent
    Canvas(modifier.size(size)) {
        val heights = floatArrayOf(0.32f, 0.58f, 0.86f, 0.52f, 0.26f)
        val stroke = this.size.width * 0.1f
        for (i in heights.indices) {
            val x = this.size.width * (0.12f + 0.19f * i)
            val half = this.size.height * heights[i] / 2f
            drawLine(
                color = if (i == 2) accent else bars,
                start = Offset(x, this.size.height / 2f - half),
                end = Offset(x, this.size.height / 2f + half),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** A ring that fills as [progress] goes from 0 to 1, with [content] in the middle. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    strokeWidth: Dp = 16.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceVariant,
    description: String? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.size(size).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val w = strokeWidth.toPx()
            val inset = w / 2f
            val arc = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arc, style = Stroke(w))
            drawArc(
                color, -90f, 360f * progress.coerceIn(0f, 1f), useCenter = false,
                topLeft = Offset(inset, inset), size = arc, style = Stroke(w, cap = StrokeCap.Round),
            )
        }
        content()
    }
}

/** Numbered steps joined by a line; done steps are filled. Used for "healthy check 2 of 3". */
@Composable
fun StepDots(done: Int, total: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..total) {
            val filled = i <= done
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$i",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A horizontal level bar from 0 to 1, for the live signal while recording. */
@Composable
fun LevelMeter(level: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, description: String? = null) {
    Box(
        modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (description != null) {
                    // A screen reader hears what the bar shows: its name and how full it is.
                    Modifier.semantics {
                        contentDescription = description
                        progressBarRangeInfo = ProgressBarRangeInfo(level.coerceIn(0f, 1f), 0f..1f)
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth(level.coerceIn(0.02f, 1f))
                .height(14.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}
