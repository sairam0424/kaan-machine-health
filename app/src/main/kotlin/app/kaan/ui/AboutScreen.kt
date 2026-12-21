package app.kaan.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.kaan.AppController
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
        onBack = c::closeAbout,
    ) {
        WhatKaanDoes(lang)
        RepeatRule(lang)
        SectionTitle(Ui.t(lang, "Limits", "सीमाएँ"), modifier = Modifier.asHeading())
        LimitsCards(lang)
        PrototypeStatus(lang)
        WhatIsStored(lang)
        HowToDelete(lang)
        FontCredits(lang)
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
            "यह कभी नहीं कहता कि किसी पुर्ज़े में गड़बड़ है। यह झूठा अलार्म दे सकता है और असली समस्या चूक भी सकता है। आपके अपने कान और मैकेनिक पहले आते हैं।"),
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
            "यह नहीं बताता कि गड़बड़ क्या है, और मैकेनिक की जगह नहीं लेता।"),
    )
}

/**
 * The repeat rule in plain words (see Confirmation and EvidenceStrength in the domain): a first check that stands out
 * is shown as "A little different" and a repeat is asked for; "Clearly different" needs a check that is far from normal
 * and the check just before it, within [Confirmation.WINDOW_MS] (14 days), also flagged; the evidence line is a word
 * (low, medium or strong) with the number of checks behind it and is not a probability.
 */
@Composable
private fun RepeatRule(lang: Language) {
    SectionTitle(
        Ui.t(lang, "Why Kaan asks you to check again", "Kaan दोबारा जाँच करने को क्यों कहता है"),
        modifier = Modifier.asHeading(),
    )
    BodyCard(
        Ui.t(lang, "One odd check is not an answer. The first time a check stands out, Kaan says 'A little different' and asks you to check again.",
            "एक अलग जाँच से कुछ पक्का नहीं होता। जब कोई जाँच पहली बार अलग दिखती है, तो Kaan 'थोड़ा अलग' बताता है और दोबारा जाँचने को कहता है।"),
        Ui.t(lang, "Kaan says 'Clearly different' only when a check is far from normal and the check just before it, made within the last 14 days, also stood out.",
            "Kaan 'साफ़ अलग' तभी कहता है जब कोई जाँच सामान्य से बहुत दूर हो और उससे ठीक पहले की जाँच, पिछले 14 दिन के अंदर की, भी अलग दिखी हो।"),
        Ui.t(lang, "A result that shows a difference also has a line that starts 'Evidence that it changed'. It is a word (low, medium or strong) with the number of checks behind it, not a percentage or a chance.",
            "जिस नतीजे में फ़र्क दिखे, उसमें 'बदलाव का प्रमाण' नाम की एक पंक्ति भी होती है। यह एक शब्द (कम, मध्यम या मज़बूत) और उसके पीछे की जाँचों की गिनती है, कोई प्रतिशत या संभावना नहीं।"),
    )
}

@Composable
private fun PrototypeStatus(lang: Language) {
    SectionTitle(Ui.t(lang, "Prototype status", "प्रोटोटाइप की स्थिति"), modifier = Modifier.asHeading())
    BodyCard(
        Ui.t(lang, "Sensitivity is not yet calibrated on running machines. Kaan has been tested on made-up test signals and on a phone lying still. It has not yet been tried on a real running machine.",
            "Kaan कितने छोटे बदलाव पकड़ता है, यह अभी चलती हुई मशीनों पर ठीक से जाँचा नहीं गया है। इसे बनावटी परीक्षण-संकेतों पर और स्थिर पड़े फ़ोन पर परखा गया है। इसे अभी किसी असली चलती मशीन पर आज़माया नहीं गया है।"),
    )
}

@Composable
private fun WhatIsStored(lang: Language) {
    SectionTitle(Ui.t(lang, "What is stored on this phone", "इस फ़ोन में क्या रहता है"), modifier = Modifier.asHeading())
    BodyCard(
        Ui.t(lang, "Each machine's own normal and its history of checks are kept on this phone. An ordinary check never keeps a recording.",
            "हर मशीन का अपना सामान्य और उसकी जाँचों का इतिहास इसी फ़ोन में रहता है। आम जाँच में कोई रिकॉर्डिंग नहीं रखी जाती।"),
        Ui.t(lang, "Only the Field recording screen can save a raw recording, and only when you ask it to. That screen also has Delete all recordings.",
            "सिर्फ़ फ़ील्ड रिकॉर्डिंग स्क्रीन आपके कहने पर पूरी रिकॉर्डिंग सहेज सकती है। उसी स्क्रीन में 'Delete all recordings' (सारी रिकॉर्डिंग हटाएँ) का बटन है।"),
    )
}

@Composable
private fun HowToDelete(lang: Language) {
    SectionTitle(Ui.t(lang, "How to delete", "कैसे हटाएँ"), modifier = Modifier.asHeading())
    BodyCard(
        Ui.t(lang, "To delete a machine, open it and choose Delete this machine from its menu.",
            "मशीन हटाने के लिए उसे खोलें और उसके मेनू में 'यह मशीन हटाएँ' चुनें।"),
        Ui.t(lang, "To delete saved recordings, open Field recording from the menu on the machine list and tap Delete all recordings.",
            "सहेजी हुई रिकॉर्डिंग हटाने के लिए मशीनों की सूची के मेनू से 'फ़ील्ड रिकॉर्डिंग' खोलें और 'Delete all recordings' (सारी रिकॉर्डिंग हटाएँ) दबाएँ।"),
    )
}

/**
 * The two typefaces and their licence. The SIL Open Font License asks that the copyright notice travel with the font:
 * the full licence texts are in the app's assets (assets/licenses) and in the project, and the notice is here.
 */
@Composable
private fun FontCredits(lang: Language) {
    SectionTitle(Ui.t(lang, "Typefaces", "अक्षर"), modifier = Modifier.asHeading())
    BodyCard(
        Ui.t(lang, "English is set in Atkinson Hyperlegible Next. Copyright 2020-2024 The Atkinson Hyperlegible Next Project Authors.",
            "अंग्रेज़ी Atkinson Hyperlegible Next में है। Copyright 2020-2024 The Atkinson Hyperlegible Next Project Authors."),
        Ui.t(lang, "Hindi is set in Noto Sans Devanagari. Copyright 2022 The Noto Project Authors.",
            "हिन्दी Noto Sans Devanagari में है। Copyright 2022 The Noto Project Authors."),
        Ui.t(lang, "Both are used under the SIL Open Font License, Version 1.1 (openfontlicense.org).",
            "दोनों SIL Open Font License, Version 1.1 (openfontlicense.org) के तहत इस्तेमाल हुए हैं।"),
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
