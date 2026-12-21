package app.kaan.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A motor with the phone lying flat on its body, a strip of tape marking the spot, and vibration
 * lines rising from the contact: the one picture that shows how to take a check. Drawn, not
 * bitmap, so it scales, themes for dark mode and adds nothing to the APK.
 */
@Composable
fun PlacementIllustration(description: String, modifier: Modifier = Modifier, height: Dp = 170.dp) {
    val body = MaterialTheme.colorScheme.surfaceVariant
    val edge = MaterialTheme.colorScheme.outline
    val phone = MaterialTheme.colorScheme.primary
    val screen = MaterialTheme.colorScheme.primaryContainer
    // Neutral on purpose: amber means "a little different" everywhere else in the app, so a picture of a phone on a machine must not use it.
    val accent = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description },
    ) {
        val w = size.width
        val h = size.height
        val line = 2.dp.toPx()

        // Motor: an end cap, a main body with cooling fins, a foot, and a shaft.
        val bodyLeft = w * 0.2f
        val bodyW = w * 0.62f
        val bodyTop = h * 0.5f
        val bodyH = h * 0.36f
        val radius = CornerRadius(h * 0.07f)
        drawLine(edge, Offset(w * 0.06f, bodyTop + bodyH / 2f), Offset(w * 0.14f, bodyTop + bodyH / 2f), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
        drawRoundRect(body, Offset(w * 0.12f, bodyTop + bodyH * 0.12f), Size(w * 0.1f, bodyH * 0.76f), radius)
        drawRoundRect(edge, Offset(w * 0.12f, bodyTop + bodyH * 0.12f), Size(w * 0.1f, bodyH * 0.76f), radius, style = Stroke(line))
        drawRoundRect(body, Offset(bodyLeft, bodyTop), Size(bodyW, bodyH), radius)
        drawRoundRect(edge, Offset(bodyLeft, bodyTop), Size(bodyW, bodyH), radius, style = Stroke(line))
        for (i in 0..6) {
            val x = bodyLeft + bodyW * (0.14f + 0.12f * i)
            drawLine(edge, Offset(x, bodyTop + bodyH * 0.22f), Offset(x, bodyTop + bodyH * 0.78f), strokeWidth = line, cap = StrokeCap.Round)
        }
        drawRoundRect(edge, Offset(bodyLeft + bodyW * 0.08f, bodyTop + bodyH), Size(bodyW * 0.84f, h * 0.07f), CornerRadius(h * 0.02f))

        // Tape: two short strips on the body, marking the exact spot.
        val phoneW = w * 0.3f
        val phoneH = h * 0.11f
        val phoneLeft = bodyLeft + bodyW * 0.52f - phoneW / 2f
        val phoneTop = bodyTop - phoneH
        val tapeH = 5.dp.toPx()
        drawRoundRect(accent, Offset(phoneLeft - w * 0.025f, bodyTop - tapeH * 0.6f), Size(w * 0.025f, tapeH), CornerRadius(2f, 2f))
        drawRoundRect(accent, Offset(phoneLeft + phoneW, bodyTop - tapeH * 0.6f), Size(w * 0.025f, tapeH), CornerRadius(2f, 2f))

        // The phone, flat on the body: a dark shell, a lighter screen strip and a camera dot.
        drawRoundRect(phone, Offset(phoneLeft, phoneTop), Size(phoneW, phoneH), CornerRadius(phoneH * 0.4f))
        drawRoundRect(screen, Offset(phoneLeft + phoneW * 0.05f, phoneTop + phoneH * 0.18f), Size(phoneW * 0.78f, phoneH * 0.38f), CornerRadius(phoneH * 0.16f))
        drawCircle(screen, radius = phoneH * 0.11f, center = Offset(phoneLeft + phoneW * 0.9f, phoneTop + phoneH * 0.37f))

        // Vibration rising from the contact: three arcs, fading outwards.
        val cx = phoneLeft + phoneW / 2f
        for (i in 1..3) {
            val r = phoneH * (0.9f + 0.8f * i)
            drawArc(
                color = accent.copy(alpha = 0.95f - 0.27f * i), startAngle = 215f, sweepAngle = 110f, useCenter = false,
                topLeft = Offset(cx - r, phoneTop - r * 0.55f), size = Size(2 * r, 2 * r),
                style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}
