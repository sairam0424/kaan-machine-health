package app.kaan.ui.theme

/*
 * The raw colour numbers of the "Ink and Signal" look, as plain 0xAARRGGBB values. They live apart from the
 * Compose colour types so a plain JVM test can check them (contrast, and how far apart the four status colours
 * look to a colour-blind owner) without starting an Android device.
 *
 * The rule behind all of it: colour means status and nothing else. Page, cards, text, buttons and edges are warm
 * paper and ink; only the four status colours carry colour, and each one always comes with a shape and a word.
 */

/** Page, card, text and edge colours. */
class NeutralColors(
    /** The page. */
    val paper: Long,
    /** A card: slightly off the page so a hairline is enough to separate them. */
    val surface: Long,
    /** An inset: the empty part of a bar, a meter cell, a hint box. */
    val dim: Long,
    /** Main text, the primary button, filled marks. */
    val ink: Long,
    /** Second-level text. */
    val ink2: Long,
    /** Third-level text and the usual-band edge. */
    val ink3: Long,
    /** Edges of controls and empty tracks (3:1 or better against the page). */
    val outline: Long,
    /** A card's quiet edge and the dividers. */
    val hairline: Long,
)

/**
 * One status. [mark] is the status colour itself (glyph fill, chart point). [tint] is the soft background
 * behind the status word and [onTint] the text on it. [glyphMark] is the tick or exclamation drawn on the glyph.
 * [line] is the status colour as a thin line or a border (the amber needs a darker one in the light theme).
 * [edge] is a dark outline around the glyph, used by the amber triangle so it keeps its shape on a pale page.
 */
class StatusColors(
    val mark: Long,
    val tint: Long,
    val onTint: Long,
    val glyphMark: Long,
    val line: Long = mark,
    val edge: Long? = null,
)

class PaletteSet(
    val neutral: NeutralColors,
    val normal: StatusColors,
    val watch: StatusColors,
    val changed: StatusColors,
    val lost: StatusColors,
    /** The amber of the app icon's centre bar. Small highlights only, never text. */
    val accent: Long,
)

object Palette {
    val Light = PaletteSet(
        neutral = NeutralColors(
            paper = 0xFFF4F1EA, surface = 0xFFFCFBF7, dim = 0xFFE8E4DA,
            ink = 0xFF1B1A17, ink2 = 0xFF47443B, ink3 = 0xFF5E5A50,
            outline = 0xFF6F6B5F, hairline = 0xFFCFC9BA,
        ),
        normal = StatusColors(mark = 0xFF346879, tint = 0xFFDCE9EE, onTint = 0xFF12313B, glyphMark = 0xFFFCFBF7),
        watch = StatusColors(
            mark = 0xFFE8A100, tint = 0xFFFFEFC0, onTint = 0xFF4A3000, glyphMark = 0xFF1B1A17,
            line = 0xFF9A6A00, edge = 0xFF1B1A17,
        ),
        changed = StatusColors(mark = 0xFF881207, tint = 0xFFF6D6CF, onTint = 0xFF450A05, glyphMark = 0xFFFCFBF7),
        lost = StatusColors(mark = 0xFF86827E, tint = 0xFFE9E7E0, onTint = 0xFF2A2923, glyphMark = 0xFFFCFBF7),
        accent = 0xFFFFB300,
    )

    val Dark = PaletteSet(
        neutral = NeutralColors(
            paper = 0xFF141311, surface = 0xFF1C1B18, dim = 0xFF0E0D0C,
            ink = 0xFFECE8DE, ink2 = 0xFFBDB8AA, ink3 = 0xFFA29D90,
            outline = 0xFF8C877A, hairline = 0xFF3A3730,
        ),
        normal = StatusColors(mark = 0xFF5E88B8, tint = 0xFF17303F, onTint = 0xFFD3E6F2, glyphMark = 0xFF0E0D0C),
        watch = StatusColors(
            mark = 0xFFFFDB70, tint = 0xFF3F2E00, onTint = 0xFFFFE7A6, glyphMark = 0xFF141311,
            line = 0xFFFFDB70, edge = 0xFF141311,
        ),
        changed = StatusColors(mark = 0xFFFF98A9, tint = 0xFF4A1620, onTint = 0xFFFFD9DF, glyphMark = 0xFF2A0A10),
        lost = StatusColors(mark = 0xFF787470, tint = 0xFF2C2B27, onTint = 0xFFE1DFD6, glyphMark = 0xFF0E0D0C),
        accent = 0xFFFFC857,
    )
}
