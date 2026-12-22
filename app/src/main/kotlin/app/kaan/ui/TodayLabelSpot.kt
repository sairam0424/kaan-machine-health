package app.kaan.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.kaan.domain.Language
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * What the "Today" word on the trend chart must keep off, and what it may cross when nothing else is free.
 * All values are canvas pixels.
 */
internal class TodayLabelObstacles(
    /** Status shapes and the selection ring. The word never covers one: each is a check the person may need to read. */
    val shapes: List<Rect>,
    /** The trend line as consecutive points. The word never sits on it. */
    val line: List<Offset>,
    /** Thin guide lines. The word's plate may cross one, but a spot that crosses none wins. */
    val guides: List<Rect>,
)

private const val HARD_HIT = 100
private const val SOFT_HIT = 1

/**
 * Picks where the "Today" word goes: the first of [candidates] (text top-left corners, best first) that costs least.
 * Covering a status shape or the trend line costs [HARD_HIT]; crossing a guide line costs [SOFT_HIT]; equal costs keep
 * the earlier candidate, so the usual spot is used whenever it is clear. Each candidate is first pulled inside [bounds].
 * [plateInset] is how far the word's backing plate extends past the text on each side.
 */
internal fun pickTodayLabelSpot(
    candidates: List<Offset>,
    text: Size,
    plateInset: Offset,
    bounds: Rect,
    obstacles: TodayLabelObstacles,
): Offset {
    require(candidates.isNotEmpty()) { "at least one candidate spot is needed" }
    val fitted = candidates.map { fit(it, text, plateInset, bounds) }
    return fitted.minByOrNull { cost(plate(it, text, plateInset), obstacles) } ?: fitted.first()
}

private fun fit(spot: Offset, text: Size, inset: Offset, bounds: Rect): Offset {
    val minX = bounds.left + inset.x
    val maxX = (bounds.right - text.width - inset.x).coerceAtLeast(minX)
    val minY = bounds.top + inset.y
    val maxY = (bounds.bottom - text.height - inset.y).coerceAtLeast(minY)
    return Offset(spot.x.coerceIn(minX, maxX), spot.y.coerceIn(minY, maxY))
}

internal fun plate(spot: Offset, text: Size, inset: Offset): Rect =
    Rect(spot.x - inset.x, spot.y - inset.y, spot.x + text.width + inset.x, spot.y + text.height + inset.y)

private fun cost(plate: Rect, obstacles: TodayLabelObstacles): Int {
    val shapeHits = obstacles.shapes.count { it.overlaps(plate) }
    val lineHit = if (lineCrosses(obstacles.line, plate)) 1 else 0
    val guideHits = obstacles.guides.count { it.overlaps(plate) }
    return (shapeHits + lineHit) * HARD_HIT + guideHits * SOFT_HIT
}

/** True when any stretch of the polyline lies inside [rect]; it is walked in steps of about three pixels. */
private fun lineCrosses(points: List<Offset>, rect: Rect): Boolean {
    for (i in 0 until points.size - 1) {
        val a = points[i]
        val b = points[i + 1]
        val steps = ceil(hypot(b.x - a.x, b.y - a.y) / SAMPLE_PX).toInt().coerceAtLeast(1)
        for (s in 0..steps) {
            val t = s.toFloat() / steps
            if (rect.contains(Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))) return true
        }
    }
    return false
}

private const val SAMPLE_PX = 3f

/**
 * The word written by the newest point on the trend: "Today" only when that check was made on today's date in [zone];
 * otherwise "Latest", so the chart never says "Today" beside a check from last week. A check dated in the future
 * (a phone clock set back) is "Latest" too.
 */
internal fun newestPointWord(thenMs: Long, nowMs: Long, zone: ZoneId, lang: Language): String {
    val then = Instant.ofEpochMilli(thenMs).atZone(zone).toLocalDate()
    val now = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return if (then == now) Ui.t(lang, "Today", "आज") else Ui.t(lang, "Latest", "सबसे नई")
}
