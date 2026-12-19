package app.kaan.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.kaan.AppController
import app.kaan.Screen
import app.kaan.domain.Language
import app.kaan.ui.components.KCard
import app.kaan.ui.components.ScreenFrame
import app.kaan.ui.components.SectionTitle

/**
 * One place that says plainly what Kaan does, what it cannot do, how far it has been tested, what it
 * keeps on the phone and how to delete it. Welcome pages can be skipped, so this stays reachable.
 */
@Composable
fun AboutScreen(c: AppController) {
    val lang = c.language
    val title = Ui.t(lang, "About and limits", "जानकारी और सीमाएँ")
    ScreenFrame(
        title = title,
        lang = lang,
        onToggleLanguage = c::toggleLanguage,
        modifier = Modifier.paneTitled(title),
        onBack = { c.open(Screen.MachineList) },
        backLabel = Ui.t(lang, "Back to machines", "मशीनों की सूची पर वापस"),
    ) {
        WhatKaanDoes(lang)
        SectionTitle(Ui.t(lang, "Limits", "सीमाएँ"), modifier = Modifier.asHeading())
        LimitsCards(lang)
        PrototypeStatus(lang)
        WhatIsStored(lang)
        HowToDelete(lang)
    }
}

/**
 * The three honesty cards: Kaan shows what changed and not why, it works on the phone alone, and it
 * asks for the microphone only when you first record. Shared by the welcome pages and the About screen.
 */
@Composable
fun LimitsCards(lang: Language) {
    LimitCard(
        Ui.t(lang, "Kaan shows what changed, not why", "Kaan बताता है क्या बदला, क्यों नहीं"),
        Ui.t(lang, "It never says a part is faulty. It can raise false alarms and can miss real problems. Your own ears and a mechanic come first.",
            "यह कभी नहीं कहता कि कोई पुर्ज़ा ख़राब है। यह झूठा अलार्म दे सकता है और असली समस्या चूक भी सकता है। आपके अपने कान और मैकेनिक पहले आते हैं।"),
    )
    LimitCard(
        Ui.t(lang, "Private by design", "निजता पहले"),
        Ui.t(lang, "Everything is analysed on this phone. The app has no internet access, and ordinary checks keep no sound recording.",
            "सब कुछ इसी फ़ोन पर जाँचा जाता है। ऐप में इंटरनेट नहीं है, और आम जाँचों में आवाज़ की रिकॉर्डिंग नहीं रखी जाती।"),
    )
    LimitCard(
        Ui.t(lang, "The microphone, when you record", "माइक्रोफ़ोन, जब आप रिकॉर्ड करें"),
        Ui.t(lang, "Kaan asks for the microphone only when you first record a check. No machine nearby? Try the sample machine first.",
            "Kaan माइक्रोफ़ोन तभी माँगता है जब आप पहली बार जाँच रिकॉर्ड करते हैं। पास में मशीन नहीं है? पहले सैंपल मशीन आज़माएँ।"),
    )
}

@Composable
private fun LimitCard(title: String, body: String) {
    KCard {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.asHeading())
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WhatKaanDoes(lang: Language) {
    SectionTitle(Ui.t(lang, "What Kaan does", "Kaan क्या करता है"), modifier = Modifier.asHeading())
    BodyCard(
        Ui.t(lang, "Kaan listens to a machine and feels its vibration. It learns how that machine normally runs and tells you when it changes from its own normal.",
            "Kaan मशीन की आवाज़ सुनता है और उसका कंपन महसूस करता है। वह सीखता है कि मशीन आम तौर पर कैसे चलती है, और उसके अपने सामान्य से बदलाव होने पर बताता है।"),
        Ui.t(lang, "It does not say what is wrong, and it does not replace a mechanic.",
            "यह नहीं बताता कि ख़राबी क्या है, और मैकेनिक की जगह नहीं लेता।"),
    )
}

@Composable
private fun PrototypeStatus(lang: Language) {
    SectionTitle(Ui.t(lang, "Prototype status", "प्रोटोटाइप की स्थिति"), modifier = Modifier.asHeading())
    BodyCard(
        Ui.t(lang, "Sensitivity is not yet calibrated on running machines. Kaan has been tested on recordings made on a phone and on a machine-free phone, not on many real machines.",
            "Kaan कितने छोटे बदलाव पकड़ता है, यह अभी चलती हुई मशीनों पर ठीक से जाँचा नहीं गया है। इसे फ़ोन से बनी रिकॉर्डिंग पर और बिना मशीन वाले फ़ोन पर परखा गया है, बहुत सारी असली मशीनों पर नहीं।"),
    )
}

@Composable
private fun WhatIsStored(lang: Language) {
    SectionTitle(Ui.t(lang, "What is stored on this phone", "इस फ़ोन में क्या रहता है"), modifier = Modifier.asHeading())
    BodyCard(
        Ui.t(lang, "Each machine's own normal and its history of checks are kept on this phone. An ordinary check never keeps a recording.",
            "हर मशीन का अपना सामान्य और उसकी जाँचों का इतिहास इसी फ़ोन में रहता है। आम जाँच में कोई रिकॉर्डिंग नहीं रखी जाती।"),
        Ui.t(lang, "Only the Lab (Field recording) screen can save a raw recording, and only when you ask it to. That screen also has Delete all recordings.",
            "सिर्फ़ Lab (फ़ील्ड रिकॉर्डिंग) स्क्रीन आपके कहने पर पूरी रिकॉर्डिंग सहेज सकती है। उसी स्क्रीन में 'Delete all recordings' (सारी रिकॉर्डिंग हटाएँ) का बटन है।"),
    )
}

@Composable
private fun HowToDelete(lang: Language) {
    SectionTitle(Ui.t(lang, "How to delete", "कैसे हटाएँ"), modifier = Modifier.asHeading())
    BodyCard(
        Ui.t(lang, "To delete a machine, open it and choose Delete this machine from its menu.",
            "मशीन हटाने के लिए उसे खोलें और उसके मेनू में 'यह मशीन हटाएँ' चुनें।"),
        Ui.t(lang, "To delete Lab recordings, open Field recording (Lab) from the menu on the machine list and tap Delete all recordings.",
            "Lab की रिकॉर्डिंग हटाने के लिए मशीनों की सूची के मेनू से 'फ़ील्ड रिकॉर्डिंग (Lab)' खोलें और 'Delete all recordings' (सारी रिकॉर्डिंग हटाएँ) दबाएँ।"),
    )
}

/** A card of plain paragraphs in the larger body size. */
@Composable
private fun BodyCard(vararg paragraphs: String) {
    KCard {
        paragraphs.forEach { paragraph ->
            Text(paragraph, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
