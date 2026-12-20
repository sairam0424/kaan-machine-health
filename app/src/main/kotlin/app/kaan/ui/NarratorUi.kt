package app.kaan.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import app.kaan.AppController
import app.kaan.domain.CheckRecord
import app.kaan.domain.CheckStatus
import app.kaan.domain.Language
import app.kaan.domain.narrator.NarrationSource
import app.kaan.domain.narrator.NarrationTracker
import app.kaan.domain.narrator.NarratorModelStore
import app.kaan.narrator.NarratorService
import app.kaan.ui.components.KCard
import app.kaan.ui.components.SecondaryButton
import app.kaan.ui.components.SectionTitle
import app.kaan.ui.components.TextAction
import app.kaan.ui.theme.Dimens

private const val BYTES_PER_MB = 1_000_000L

/**
 * About-screen section for the optional AI explanation. It says what the feature is and is not, and lets the owner
 * switch it on and choose the model file. Nothing here downloads anything.
 */
@Composable
fun NarratorSettingsSection(c: AppController, lang: Language) {
    val narrator = c.narrator
    var askRemove by remember { mutableStateOf(false) }
    // The file can change while the app is away, so look again each time the screen opens.
    LaunchedEffect(c.resumeCount) { narrator.refreshStatus() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) narrator.importModel(uri)
    }

    SectionTitle(Ui.t(lang, "AI explanation (experimental)", "AI व्याख्या (प्रायोगिक)"), modifier = Modifier.asHeading())
    KCard {
        Text(
            Ui.t(lang,
                "Kaan can ask a small AI model that runs only on this phone to word the explanation of a flagged check. " +
                    "The model is told not to name a fault or a cause, and Kaan checks its numbers, units and wording against the findings. " +
                    "If anything does not match, or the model cannot run, Kaan shows its normal text. " +
                    "That check is a list of rules and words, so a small model can still get things wrong: like the rest of Kaan, it shows what changed, not why. " +
                    "Nothing leaves the phone. The model runtime is open source (Apache-2.0); its licence and notices are inside the app package, in the assets/licenses folder.",
                "Kaan एक छोटे AI मॉडल से, जो सिर्फ़ इसी फ़ोन पर चलता है, चिह्नित जाँच की व्याख्या के शब्द लिखवा सकता है। " +
                    "मॉडल को कहा गया है कि वह किसी खराबी या कारण का नाम न ले, और Kaan उसकी संख्याएँ, इकाइयाँ और शब्द जाँच के नतीजों से मिलाता है। " +
                    "जाँच के नतीजों से कुछ भी अलग निकले, या मॉडल न चल पाए, तो Kaan अपना सामान्य पाठ दिखाता है। " +
                    "यह जाँच नियमों और शब्दों की सूची है, इसलिए छोटा मॉडल फिर भी गलती कर सकता है: Kaan की बाकी बातों की तरह यह बताता है क्या बदला, क्यों नहीं। " +
                    "कुछ भी फ़ोन से बाहर नहीं जाता। मॉडल चलाने वाला सॉफ़्टवेयर ओपन सोर्स (Apache-2.0) है; उसका लाइसेंस और नोटिस ऐप पैकेज के assets/licenses फ़ोल्डर में हैं।"),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        SwitchRow(
            label = Ui.t(lang, "Use the AI explanation", "AI व्याख्या इस्तेमाल करें"),
            checked = narrator.enabled,
            onChange = narrator::switchTo,
        )
        Text(
            modelStatusText(narrator, lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.announce(),
        )
        val copying = narrator.importState is NarratorService.ImportState.Copying
        SecondaryButton(
            Ui.t(lang, "Choose model file", "मॉडल फ़ाइल चुनें"),
            onClick = { picker.launch(arrayOf("*/*")) },
            enabled = !copying,
        )
        if (narrator.modelStatus !is NarratorModelStore.Status.NotInstalled && !copying) {
            TextAction(Ui.t(lang, "Remove model file", "मॉडल फ़ाइल हटाएँ"), onClick = { askRemove = true }, destructive = true)
        }
        narrator.lastFallback?.let { reason ->
            Text(
                Ui.t(lang, "The last explanation used Kaan's normal text: ${reasonText(reason, lang)}.",
                    "पिछली व्याख्या में Kaan का सामान्य पाठ इस्तेमाल हुआ: ${reasonText(reason, lang)}।"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (askRemove) {
        AlertDialog(
            onDismissRequest = { askRemove = false },
            title = {
                Text(Ui.t(lang, "Remove the model file?", "मॉडल फ़ाइल हटाएँ?"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.asHeading())
            },
            text = {
                Text(
                    Ui.t(lang, "The AI explanation stops working until you choose a model file again.",
                        "जब तक आप फिर से मॉडल फ़ाइल नहीं चुनते, AI व्याख्या काम नहीं करेगी।"),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                TextButton(onClick = { askRemove = false; narrator.removeModel() }, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "Remove", "हटाएँ"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { askRemove = false }, modifier = Modifier.heightIn(min = Dimens.touch)) {
                    Text(Ui.t(lang, "Keep it", "रहने दें"), style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.touch)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        // The row carries the click and the semantics, so the switch itself is not a second tap target.
        Switch(checked = checked, onCheckedChange = null)
    }
}

private fun modelStatusText(narrator: NarratorService, lang: Language): String {
    val import = narrator.importState
    if (import is NarratorService.ImportState.Copying) {
        return Ui.t(lang, "Copying the model file. Keep the app open.", "मॉडल फ़ाइल कॉपी हो रही है। ऐप खुला रखें।")
    }
    val parts = ArrayList<String>()
    if (import is NarratorService.ImportState.Failed) {
        val earlier = narrator.modelStatus is NarratorModelStore.Status.Ready
        parts += Ui.t(lang, "That file could not be used: ${reasonText(import.reason, lang)}." + if (earlier) " The model file you had before is still in place." else "",
            "वह फ़ाइल इस्तेमाल नहीं हो सकी: ${reasonText(import.reason, lang)}।" + if (earlier) " पहले वाली मॉडल फ़ाइल अपनी जगह है।" else "")
    }
    narrator.modelProblem?.let { problem ->
        parts += if (problem == "crashed-last-time") {
            Ui.t(lang, "${reasonText(problem, lang).replaceFirstChar { it.uppercase() }}. Switch the explanation on to try again.",
                "${reasonText(problem, lang)}। फिर कोशिश करने के लिए व्याख्या चालू करें।")
        } else {
            Ui.t(lang, "The model file could not run: ${reasonText(problem, lang)}. Choose another file, or switch the explanation off and on to try again.",
                "मॉडल फ़ाइल चल नहीं सकी: ${reasonText(problem, lang)}। दूसरी फ़ाइल चुनें, या व्याख्या बंद करके फिर चालू करें।")
        }
    }
    if (parts.isNotEmpty()) return parts.joinToString(" ")
    return when (val status = narrator.modelStatus) {
        NarratorModelStore.Status.NotInstalled ->
            Ui.t(lang, "No model file yet. Kaan never downloads one: copy a .litertlm model file onto the phone and choose it here.",
                "अभी कोई मॉडल फ़ाइल नहीं है। Kaan कुछ डाउनलोड नहीं करता: .litertlm मॉडल फ़ाइल फ़ोन में कॉपी करें और यहाँ चुनें।")
        is NarratorModelStore.Status.Invalid ->
            Ui.t(lang, "The model file on this phone looks wrong: ${reasonText(status.reason, lang)}. Choose it again.",
                "इस फ़ोन की मॉडल फ़ाइल ठीक नहीं लगती: ${reasonText(status.reason, lang)}। उसे फिर से चुनें।")
        is NarratorModelStore.Status.Ready -> {
            val megabytes = status.bytes / BYTES_PER_MB
            val print = narrator.modelFingerprint
            Ui.t(lang, "Model file ready ($megabytes MB)." + (print?.let { " SHA-256 starts with $it." } ?: ""),
                "मॉडल फ़ाइल तैयार है ($megabytes MB)।" + (print?.let { " SHA-256 की शुरुआत $it है।" } ?: ""))
        }
    }
}

/** A reason code in plain words. Unknown codes are shown as they are, so nothing is hidden. */
private fun reasonText(code: String, lang: Language): String = when {
    code.startsWith("unfaithful") -> Ui.t(lang, "its text did not match the findings", "उसका पाठ जाँच के नतीजों से नहीं मिला")
    code == "not-json" -> Ui.t(lang, "its reply was not in the expected form", "उसका जवाब अपेक्षित रूप में नहीं था")
    code.startsWith("model-error") || code.startsWith("service-error") ->
        Ui.t(lang, "the model could not run on this phone", "मॉडल इस फ़ोन पर चल नहीं सका")
    code == "timeout" -> Ui.t(lang, "it took too long", "इसमें बहुत देर लगी")
    code == "no-model" -> Ui.t(lang, "there is no model", "कोई मॉडल नहीं है")
    code == "crashed-last-time" ->
        Ui.t(lang, "the app stopped while the model was loading or running last time (a crash, or the app was closed), so the feature was switched off", "पिछली बार मॉडल लोड होते या चलते समय ऐप रुक गया (क्रैश, या ऐप बंद किया गया), इसलिए सुविधा बंद कर दी गई")
    code == "too-small" -> Ui.t(lang, "the file is too small to be a model", "फ़ाइल मॉडल होने के लिए बहुत छोटी है")
    code == "too-large" -> Ui.t(lang, "the file is larger than 4 GB", "फ़ाइल 4 GB से बड़ी है")
    code == "no-space" -> Ui.t(lang, "there is not enough free space on the phone", "फ़ोन में पर्याप्त खाली जगह नहीं है")
    code == "not-litertlm" -> Ui.t(lang, "the file name must end in .litertlm", "फ़ाइल का नाम .litertlm पर खत्म होना चाहिए")
    code == "cannot-open" || code.startsWith("io:") || code.startsWith("open:") ->
        Ui.t(lang, "the file could not be read", "फ़ाइल पढ़ी नहीं जा सकी")
    else -> code
}

/**
 * Shown under a flagged result when the feature is on: a short "writing" line while the model works, then its text
 * only if it passed every check. When the fixed text was used instead, nothing is added (the normal explanation above
 * already says it).
 */
@Composable
fun NarratorCard(c: AppController, record: CheckRecord, lang: Language) {
    val narrator = c.narrator
    val flagged = record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED
    val key = record.atEpochMs
    // resumeCount: leaving the app cancels a running explanation, so ask again when the app comes back to this result.
    LaunchedEffect(key, narrator.isActive, c.resumeCount) {
        if (flagged && narrator.isActive) narrator.request(record)
    }
    if (!flagged || !narrator.isActive) return

    when (val slot = narrator.narration) {
        is NarrationTracker.Slot.Working -> if (slot.key == key) {
            KCard(container = MaterialTheme.colorScheme.surfaceVariant) {
                Text(
                    Ui.t(lang, "Writing an explanation on this phone…", "इसी फ़ोन पर व्याख्या लिखी जा रही है…"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.announce(),
                )
            }
        }
        is NarrationTracker.Slot.Done -> if (slot.key == key && slot.narration.source == NarrationSource.ON_DEVICE_MODEL) {
            KCard(container = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.announce()) {
                Text(
                    Ui.t(lang, "AI explanation (written on this phone, experimental)", "AI व्याख्या (इसी फ़ोन पर लिखी गई, प्रायोगिक)"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(slot.narration.text(lang), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    Ui.t(lang, "A small model worded this from the findings above. Kaan checked its numbers and wording against them, but it does not know the cause.",
                        "एक छोटे मॉडल ने इसे ऊपर के नतीजों से लिखा। Kaan ने उसकी संख्याएँ और शब्द उनसे मिलाए, पर उसे कारण नहीं पता।"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        NarrationTracker.Slot.Idle -> Unit
    }
}
