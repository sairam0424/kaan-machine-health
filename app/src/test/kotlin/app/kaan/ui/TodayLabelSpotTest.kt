package app.kaan.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.kaan.domain.Language
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "Today" word on the trend chart must never cover an earlier check's shape. These use the real chart's proportions:
 * 14 checks 53.6 px apart (shape side 48, ring half 43), the word 89 x 30 with a 8 x 3 plate, a dashed line at y 1398 and
 * the usual zone's top edge at y 1482. Run on a flagged machine whose last checks climb past the dashed line, the usual spot
 * (left of the ring) covers the shape of the check before the last two; the picker has to move it.
 */
class TodayLabelSpotTest {
    private val bounds = Rect(113f, 1165f, 843f, 1700f)
    private val text = Size(89f, 30f)
    private val inset = Offset(8f, 3f)
    private val half = 24f
    private val ringHalf = 43f

    private val flagged = listOf(
        Offset(113f, 1618f), Offset(167f, 1587f), Offset(220f, 1560f), Offset(273f, 1585f), Offset(327f, 1572f),
        Offset(381f, 1587f), Offset(435f, 1540f), Offset(488f, 1526f), Offset(542f, 1513f), Offset(595f, 1473f),
        Offset(649f, 1437f), Offset(703f, 1345f), Offset(756f, 1268f), Offset(810f, 1327f),
    )

    private fun obstacles(points: List<Offset>) = TodayLabelObstacles(
        shapes = points.map { Rect(it.x - half, it.y - half, it.x + half, it.y + half) } +
            points.last().let { Rect(it.x - ringHalf, it.y - ringHalf, it.x + ringHalf, it.y + ringHalf) },
        line = points,
        guides = listOf(1482f, 1398f).map { Rect(113f, it - 2f, 810f, it + 2f) },
    )

    private fun candidates(last: Offset, usual: Offset, changedY: Float) = listOf(
        usual,
        Offset(last.x - text.width / 2f, last.y + ringHalf + 6f),
        Offset(last.x - text.width / 2f, last.y - ringHalf - 6f - text.height),
        Offset(last.x - text.width / 2f, changedY + 2f + 6f),
        Offset(bounds.right, last.y - ringHalf - 6f - text.height),
        Offset(bounds.right, last.y + ringHalf + 6f),
        Offset(last.x - ringHalf - 6f - text.width, last.y - text.height / 2f),
    )

    @Test
    fun theUsualSpotCoversAShapeOnAFlaggedChartAndThePickerMovesIt() {
        val last = flagged.last()
        val usual = Offset(last.x - text.width - 60f, last.y + 6f)
        val o = obstacles(flagged)
        assertTrue("setup: the usual spot should be blocked here", o.shapes.any { it.overlaps(plate(usual, text, inset)) })

        val spot = pickTodayLabelSpot(candidates(last, usual, 1398f), text, inset, bounds, o)
        val plate = plate(spot, text, inset)

        assertFalse("covers a status shape or the ring", o.shapes.any { it.overlaps(plate) })
        assertFalse("sits on the trend line", flagged.zipWithNext().any { (a, b) ->
            (0..40).any { s -> plate.contains(Offset(a.x + (b.x - a.x) * s / 40f, a.y + (b.y - a.y) * s / 40f)) }
        })
        assertFalse("crosses a guide while a free spot exists", o.guides.any { it.overlaps(plate) })
    }

    @Test
    fun aClearUsualSpotIsKept() {
        val points = listOf(Offset(113f, 1300f), Offset(167f, 1250f), Offset(220f, 1200f), Offset(273f, 1130f), Offset(327f, 1050f))
        val last = points.last()
        val usual = Offset(last.x - text.width - 60f, last.y - text.height - 6f)
        val o = obstacles(points)

        val spot = pickTodayLabelSpot(candidates(last, usual, 1398f), text, inset, Rect(113f, 900f, 843f, 1700f), o)

        assertEquals(usual, spot)
    }

    @Test
    fun whenEverySpotIsBlockedTheCheapestWins() {
        val shape = Rect(0f, 0f, 400f, 400f)
        val guide = Rect(500f, 500f, 700f, 520f)
        val o = TodayLabelObstacles(shapes = listOf(shape), line = emptyList(), guides = listOf(guide))
        val onShape = Offset(100f, 100f)
        val onGuide = Offset(520f, 490f)

        val spot = pickTodayLabelSpot(listOf(onShape, onGuide), text, inset, Rect(0f, 0f, 1000f, 1000f), o)

        assertEquals(onGuide, spot)
    }

    @Test
    fun aSpotPastTheEdgeIsPulledInsideWithItsPlate() {
        val o = TodayLabelObstacles(emptyList(), emptyList(), emptyList())

        val spot = pickTodayLabelSpot(listOf(Offset(5000f, -40f)), text, inset, bounds, o)
        val plate = plate(spot, text, inset)

        assertTrue(plate.left >= bounds.left && plate.right <= bounds.right)
        assertTrue(plate.top >= bounds.top && plate.bottom <= bounds.bottom)
    }
    private val ist = ZoneId.of("Asia/Kolkata")
    private fun ms(day: Int, hour: Int, minute: Int) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, ist).toInstant().toEpochMilli()

    @Test
    fun theNewestPointSaysTodayOnlyForACheckMadeToday() {
        val now = ms(21, 14, 0)
        assertEquals("Today", newestPointWord(ms(21, 11, 0), now, ist, Language.EN))
        assertEquals("आज", newestPointWord(ms(21, 11, 0), now, ist, Language.HI))
        assertEquals("Latest", newestPointWord(ms(14, 12, 4), now, ist, Language.EN))
        assertEquals("सबसे नई", newestPointWord(ms(14, 12, 4), now, ist, Language.HI))
    }

    @Test
    fun theWordFollowsTheCalendarNotTheLengthOfTheGap() {
        // 23:50 to 00:10 is twenty minutes but two dates; 00:10 to 23:50 is almost a day but one date.
        assertEquals("Latest", newestPointWord(ms(20, 23, 50), ms(21, 0, 10), ist, Language.EN))
        assertEquals("Today", newestPointWord(ms(21, 0, 10), ms(21, 23, 50), ist, Language.EN))
    }

    @Test
    fun aCheckFromTheFutureIsLatestNotToday() {
        assertEquals("Latest", newestPointWord(ms(22, 9, 0), ms(21, 14, 0), ist, Language.EN))
    }
}
