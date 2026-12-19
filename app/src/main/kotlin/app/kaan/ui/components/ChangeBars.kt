package app.kaan.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kaan.domain.ChangeNote
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.ui.Ui
import kotlin.math.abs
import kotlin.math.roundToInt

/** A change of this many dB fills the bar. Larger changes are shown as full, and the number still says the truth. */
private const val FULL_BAR_DB = 15.0

/**
 * What changed, one row per band: where (channel and frequency range), which way, and how far.
 * The direction is written ("higher" or "lower") and drawn as an arrow, not left to colour.
 */
@Composable
fun ChangeBars(notes: List<ChangeNote>, lang: Language, modifier: Modifier = Modifier) {
    if (notes.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        for (n in notes) {
            val up = n.deltaDb > 0.0
            val db = abs(n.deltaDb).roundToInt()
            val where = "${Explainer.channelName(n.channel, lang)}, ${n.lowHz.roundToInt()}-${n.highHz.roundToInt()} Hz"
            val direction = if (up) Ui.t(lang, "higher", "ज़्यादा") else Ui.t(lang, "lower", "कम")
            val spoken = "$where: $db dB $direction"
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(where, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        (if (up) "▲ " else "▼ ") + "$db dB $direction",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((abs(n.deltaDb) / FULL_BAR_DB).coerceIn(0.04, 1.0).toFloat())
                            .height(12.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}
