package app.kaan.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kaan.AppController
import app.kaan.domain.CheckEngine
import app.kaan.domain.Language
import app.kaan.ui.components.KCard
import app.kaan.ui.components.KaanMark
import app.kaan.ui.components.PlacementIllustration
import app.kaan.ui.components.PrimaryButton
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.StepDots
import app.kaan.ui.components.TextAction

private const val PAGES = 3

/**
 * Three short pages shown once: pick a language, see how a check is taken, and read what Kaan can
 * and cannot do. Every page can be skipped, and nothing is asked of the phone here: the microphone
 * permission is requested only when the user first records, where its reason is obvious.
 */
@Composable
fun OnboardingScreen(c: AppController) {
    val lang = c.language
    var page by remember { mutableIntStateOf(0) }
    BackHandler(enabled = page > 0) { page -= 1 }

    ScreenFrame(
        title = "Kaan",
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        bottomBar = {
            val last = page == PAGES - 1
            PrimaryButton(
                if (last) Ui.t(lang, "Start", "शुरू करें") else Ui.t(lang, "Next", "आगे"),
                onClick = { if (last) c.finishOnboarding() else page += 1 },
            )
            if (!last) TextAction(Ui.t(lang, "Skip", "छोड़ें"), onClick = c::finishOnboarding)
        },
    ) {
        StepDots(done = page + 1, total = PAGES, modifier = Modifier.padding(top = 4.dp))
        when (page) {
            0 -> Welcome(c, lang)
            1 -> HowItWorks(lang)
            else -> HonestLimits(lang)
        }
    }
}

@Composable
private fun Welcome(c: AppController, lang: Language) {
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        KaanMark(size = 120.dp)
        Text(
            Ui.t(lang, "Know when a machine changes", "पता करें कि मशीन में कब बदलाव आया"),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            Ui.t(lang, "Press your phone on a pump, mill or motor. Kaan listens and feels, learns how that machine normally behaves, and tells you when it drifts.",
                "फ़ोन को पंप, चक्की या मोटर पर दबाएँ। Kaan सुनता और महसूस करता है, सीखता है कि वह मशीन आम तौर पर कैसे चलती है, और बदलाव होने पर बताता है।"),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
    Text(
        Ui.t(lang, "Choose your language", "अपनी भाषा चुनें"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        LanguageChoice("English", selected = lang == Language.EN, modifier = Modifier.weight(1f)) { c.chooseLanguage(Language.EN) }
        LanguageChoice("हिन्दी", selected = lang == Language.HI, modifier = Modifier.weight(1f)) { c.chooseLanguage(Language.HI) }
    }
}

/** The chosen language carries a tick as well as a different look. */
@Composable
private fun LanguageChoice(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (selected) {
        PrimaryButton("✓ $label", onClick = onClick, modifier = modifier)
    } else {
        SecondaryButton(label, onClick = onClick, modifier = modifier)
    }
}

@Composable
private fun HowItWorks(lang: Language) {
    Text(
        Ui.t(lang, "How a check works", "जाँच कैसे होती है"),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    PlacementIllustration(
        description = Ui.t(lang, "A phone lying flat on the body of a machine.", "मशीन की बॉडी पर सपाट रखा हुआ फ़ोन।"),
        height = 170.dp,
    )
    KCard {
        Point("1", Ui.t(lang, "Press the phone flat on the machine body while it runs normally.", "मशीन के सामान्य रूप से चलते समय फ़ोन को उसकी बॉडी पर सपाट दबाएँ।"))
        Point("2", Ui.t(lang, "Hold steady for 30 seconds. Mark the spot with tape and use it every time.", "30 सेकंड स्थिर रखें। जगह पर टेप से निशान लगाएँ और हर बार वही इस्तेमाल करें।"))
        Point("3", Ui.t(lang, "Record ${CheckEngine.BASELINE_CHECKS} healthy checks. After that, each check tells you if it is still normal.",
            "${CheckEngine.BASELINE_CHECKS} ठीक-ठाक जाँचें रिकॉर्ड करें। उसके बाद हर जाँच बताती है कि वह अब भी सामान्य है या नहीं।"))
    }
}

@Composable
private fun Point(marker: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Text(marker, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun HonestLimits(lang: Language) {
    Text(
        Ui.t(lang, "What to expect", "क्या उम्मीद रखें"),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    KCard {
        Text(Ui.t(lang, "Kaan shows what changed, not why", "Kaan बताता है क्या बदला, क्यों नहीं"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            Ui.t(lang, "It never says a part is faulty. It can raise false alarms and can miss real problems. Your own ears and a mechanic come first.",
                "यह कभी नहीं कहता कि कोई पुर्ज़ा ख़राब है। यह झूठा अलार्म दे सकता है और असली समस्या चूक भी सकता है। आपके अपने कान और मैकेनिक पहले आते हैं।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    KCard {
        Text(Ui.t(lang, "Private by design", "निजता पहले"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            Ui.t(lang, "Everything is analysed on this phone. The app has no internet access, and ordinary checks keep no sound recording.",
                "सब कुछ इसी फ़ोन पर जाँचा जाता है। ऐप में इंटरनेट नहीं है, और आम जाँचों में आवाज़ की रिकॉर्डिंग नहीं रखी जाती।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    KCard {
        Text(Ui.t(lang, "The microphone, when you record", "माइक्रोफ़ोन, जब आप रिकॉर्ड करें"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            Ui.t(lang, "Kaan asks for the microphone only when you first record a check. No machine nearby? Try the sample machine first.",
                "Kaan माइक्रोफ़ोन तभी माँगता है जब आप पहली बार जाँच रिकॉर्ड करते हैं। पास में मशीन नहीं है? पहले सैंपल मशीन आज़माएँ।"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
