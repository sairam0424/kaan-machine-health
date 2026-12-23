package app.kaan.ui.theme

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Checks the numbers behind the look, on a desktop JVM: every text pair is readable (WCAG 4.5:1), every edge and shape
 * is visible (3:1), and the four status colours stay apart for a colour-blind owner (CIEDE2000 distance after a
 * Machado 2009 simulation of each kind of colour-vision deficiency). A palette edit that breaks one fails when these tests run; they are run by hand (`:app:testDebugUnitTest`), CI does not run the app's tests yet.
 */
class PaletteTest {
    private val sets = listOf("light" to Palette.Light, "dark" to Palette.Dark)

    private fun rgb(c: Long) = Triple(((c shr 16) and 0xFF).toInt(), ((c shr 8) and 0xFF).toInt(), (c and 0xFF).toInt())

    private fun linear(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(c: Long): Double {
        val (r, g, b) = rgb(c)
        return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
    }

    private fun contrast(a: Long, b: Long): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun statuses(set: PaletteSet) = listOf("normal" to set.normal, "watch" to set.watch, "changed" to set.changed, "lost" to set.lost)

    private fun assertAtLeast(minimum: Double, label: String, a: Long, b: Long) {
        val ratio = contrast(a, b)
        assertTrue(ratio >= minimum, "$label: ${"%.2f".format(ratio)}:1 is under $minimum:1")
    }

    @Test
    fun everyTextPairIsAtLeastFourPointFiveToOne() {
        for ((name, set) in sets) {
            val n = set.neutral
            for ((textName, text) in listOf("ink" to n.ink, "ink2" to n.ink2, "ink3" to n.ink3)) {
                for ((groundName, ground) in listOf("paper" to n.paper, "surface" to n.surface, "dim" to n.dim)) {
                    assertAtLeast(4.5, "$name $textName on $groundName", text, ground)
                }
            }
            // The primary button: page colour on ink.
            assertAtLeast(4.5, "$name button text", n.paper, n.ink)
            for ((statusName, s) in statuses(set)) {
                assertAtLeast(4.5, "$name $statusName word on its tint", s.onTint, s.tint)
                assertAtLeast(4.5, "$name $statusName word on a card", s.onTint, n.surface)
            }
        }
    }

    @Test
    fun everyEdgeAndShapeIsAtLeastThreeToOne() {
        for ((name, set) in sets) {
            val n = set.neutral
            for ((groundName, ground) in listOf("paper" to n.paper, "surface" to n.surface, "dim" to n.dim)) {
                assertAtLeast(3.0, "$name outline on $groundName", n.outline, ground)
            }
            for ((statusName, s) in statuses(set)) {
                // The line colour is what draws a status border and a chart line: it has to show on the page and on its own tint.
                assertAtLeast(3.0, "$name $statusName line on its tint", s.line, s.tint)
                assertAtLeast(3.0, "$name $statusName line on the page", s.line, n.paper)
                // The tick or exclamation on the glyph.
                assertAtLeast(3.0, "$name $statusName mark on its glyph", s.glyphMark, s.mark)
            }
        }
    }

    @Test
    fun theAmberTriangleIsAShapeOnThePageThroughItsFillOrItsDarkEdge() {
        for ((name, set) in sets) {
            val edge = set.watch.edge ?: error("$name: the amber triangle needs an edge colour")
            // Pale amber on a pale page is under 3:1 by itself (light); there the dark edge is what makes it a shape. On a dark
            // page the amber itself stands out and the edge only separates it from the tint.
            val onPage = max(contrast(set.watch.mark, set.neutral.paper), contrast(edge, set.neutral.paper))
            val onTint = max(contrast(set.watch.mark, set.watch.tint), contrast(edge, set.watch.tint))
            assertTrue(onPage >= 3.0, "$name: the amber triangle is only ${"%.2f".format(onPage)}:1 on the page")
            assertTrue(onTint >= 3.0, "$name: the amber triangle is only ${"%.2f".format(onTint)}:1 on its tint")
            if (name == "light") {
                assertTrue(contrast(set.watch.mark, set.neutral.paper) < 3.0, "if the light fill alone passed, the edge would be decoration")
                assertAtLeast(3.0, "light amber edge on the page", edge, set.neutral.paper)
            }
        }
    }

    // ---- colour-blind distance -------------------------------------------------------------------------------

    private val machado = mapOf(
        "protan" to arrayOf(
            doubleArrayOf(0.152286, 1.052583, -0.204868),
            doubleArrayOf(0.114503, 0.786281, 0.099216),
            doubleArrayOf(-0.003882, -0.048116, 1.051998),
        ),
        "deutan" to arrayOf(
            doubleArrayOf(0.367322, 0.860646, -0.227968),
            doubleArrayOf(0.280085, 0.672501, 0.047413),
            doubleArrayOf(-0.011820, 0.042940, 0.968881),
        ),
        "tritan" to arrayOf(
            doubleArrayOf(1.255528, -0.076749, -0.178779),
            doubleArrayOf(-0.078411, 0.930809, 0.147602),
            doubleArrayOf(0.004733, 0.691367, 0.303900),
        ),
    )

    private fun toSrgb(linear: Double): Double {
        val c = linear.coerceIn(0.0, 1.0)
        return if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1 / 2.4) - 0.055
    }

    /** CIELAB of [c] as a person with [kind] of colour-vision deficiency (full severity) would see it; null kind is normal vision. */
    private fun lab(c: Long, kind: String?): Triple<Double, Double, Double> {
        val (r8, g8, b8) = rgb(c)
        var lin = doubleArrayOf(linear(r8), linear(g8), linear(b8))
        if (kind != null) {
            val m = machado.getValue(kind)
            lin = DoubleArray(3) { i -> m[i][0] * lin[0] + m[i][1] * lin[1] + m[i][2] * lin[2] }
            // Back to sRGB and again to linear, as the reference tool does, so out-of-gamut values are clipped the same way.
            lin = DoubleArray(3) { i -> linear((toSrgb(lin[i]) * 255.0 + 0.5).toInt()) }
        }
        val x = 0.4124564 * lin[0] + 0.3575761 * lin[1] + 0.1804375 * lin[2]
        val y = 0.2126729 * lin[0] + 0.7151522 * lin[1] + 0.0721750 * lin[2]
        val z = 0.0193339 * lin[0] + 0.1191920 * lin[1] + 0.9503041 * lin[2]
        fun f(t: Double) = if (t > 216.0 / 24389.0) t.pow(1.0 / 3.0) else (24389.0 / 27.0 * t + 16.0) / 116.0
        val fx = f(x / 0.95047)
        val fy = f(y)
        val fz = f(z / 1.08883)
        return Triple(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
    }

    private fun deg(rad: Double) = Math.toDegrees(rad)
    private fun rad(deg: Double) = Math.toRadians(deg)

    /** CIEDE2000 (Sharma, Wu and Dalal's reference formulation). */
    private fun deltaE2000(p: Triple<Double, Double, Double>, q: Triple<Double, Double, Double>): Double {
        val (l1, a1, b1) = p
        val (l2, a2, b2) = q
        val cBar = (hypot(a1, b1) + hypot(a2, b2)) / 2
        val g = 0.5 * (1 - sqrt(cBar.pow(7) / (cBar.pow(7) + 25.0.pow(7))))
        val a1p = (1 + g) * a1
        val a2p = (1 + g) * a2
        val c1p = hypot(a1p, b1)
        val c2p = hypot(a2p, b2)
        val h1p = (deg(atan2(b1, a1p)) + 360) % 360
        val h2p = (deg(atan2(b2, a2p)) + 360) % 360
        val dL = l2 - l1
        val dC = c2p - c1p
        val dh = when {
            c1p * c2p == 0.0 -> 0.0
            abs(h2p - h1p) <= 180 -> h2p - h1p
            h2p - h1p > 180 -> h2p - h1p - 360
            else -> h2p - h1p + 360
        }
        val dH = 2 * sqrt(c1p * c2p) * sin(rad(dh) / 2)
        val lBar = (l1 + l2) / 2
        val cBarP = (c1p + c2p) / 2
        val hBar = when {
            c1p * c2p == 0.0 -> h1p + h2p
            abs(h1p - h2p) <= 180 -> (h1p + h2p) / 2
            h1p + h2p < 360 -> (h1p + h2p + 360) / 2
            else -> (h1p + h2p - 360) / 2
        }
        val t = 1 - 0.17 * cos(rad(hBar - 30)) + 0.24 * cos(rad(2 * hBar)) + 0.32 * cos(rad(3 * hBar + 6)) - 0.20 * cos(rad(4 * hBar - 63))
        val sL = 1 + 0.015 * (lBar - 50).pow(2) / sqrt(20 + (lBar - 50).pow(2))
        val sC = 1 + 0.045 * cBarP
        val sH = 1 + 0.015 * cBarP * t
        val rT = -2 * sqrt(cBarP.pow(7) / (cBarP.pow(7) + 25.0.pow(7))) * sin(rad(60 * exp(-(((hBar - 275) / 25).pow(2)))))
        return sqrt((dL / sL).pow(2) + (dC / sC).pow(2) + (dH / sH).pow(2) + rT * (dC / sC) * (dH / sH))
    }

    @Test
    fun theFourStatusColoursStayApartForEveryKindOfColourBlindness() {
        // The colours alone are never the only carrier (each has a shape and a word); this is the second line of defence.
        // Closest pair measured by this test: about 16.4 (dark) and 16.6 (light). The old green, amber, red and
        // slate palette had pairs at 1.8 and 2.6. Ten is a clear, deliberate difference; a regression to the old
        // look falls far under it.
        val minimum = 10.0
        for ((name, set) in sets) {
            val marks = statuses(set).map { (statusName, s) -> statusName to s.mark }
            for (kind in listOf(null) + machado.keys) {
                for (i in marks.indices) for (j in i + 1 until marks.size) {
                    val d = deltaE2000(lab(marks[i].second, kind), lab(marks[j].second, kind))
                    assertTrue(
                        d >= minimum,
                        "$name, ${kind ?: "typical vision"}: ${marks[i].first} and ${marks[j].first} are only ${"%.1f".format(d)} apart (need $minimum)",
                    )
                }
            }
        }
    }

    @Test
    fun theColourDistanceCheckItselfSeesTheOldPaletteAsTooClose() {
        // The checker has to be able to fail: the previous palette's amber and red were under 2 apart for a deutan reader.
        val oldWatch = 0xFF8F5700L
        val oldChanged = 0xFFB3261EL
        val d = deltaE2000(lab(oldWatch, "deutan"), lab(oldChanged, "deutan"))
        assertTrue(d < 5.0, "the old amber and red should look alike to a deutan reader, got ${"%.1f".format(d)}")
    }
}
