package app.kaan.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Language { EN, HI }

class Explanation(
    val headline: String,
    val lines: List<String>,
    val footer: String,
    /** The part of [lines] that says what changed, one line per changed band. */
    val changeLines: List<String> = emptyList(),
    /** The rest of [lines]: where to look first, and cautions. Always `changeLines + adviceLines == lines`. */
    val adviceLines: List<String> = emptyList(),
)

/**
 * Plain-language text for a check, in English and Hindi. It describes what changed (which
 * channel, which frequency range, how many dB) and offers generic places to look first. It does not
 * diagnose: it never says a part is faulty, and the "look first" pointers are unvalidated heuristics
 * keyed on frequency range, not findings about this machine.
 *
 * The Hindi text should be read by a native speaker before it is shown to users.
 */
object Explainer {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val DAY_MS = 24 * HOUR_MS

    fun statusLabel(status: CheckStatus, lang: Language): String = when (lang) {
        Language.EN -> when (status) {
            CheckStatus.NORMAL -> "Normal for this machine"
            CheckStatus.WATCH -> "A little different from normal"
            CheckStatus.CHANGED -> "Clearly different from normal"
            CheckStatus.SIGNAL_LOST -> "No machine signal found"
        }
        Language.HI -> when (status) {
            CheckStatus.NORMAL -> "इस मशीन के लिए सामान्य"
            CheckStatus.WATCH -> "सामान्य से थोड़ा अलग"
            CheckStatus.CHANGED -> "सामान्य से साफ़ अलग"
            CheckStatus.SIGNAL_LOST -> "मशीन का संकेत नहीं मिला"
        }
    }

    /** One or two words, for pills and list rows where the full sentence does not fit. */
    fun shortStatusLabel(status: CheckStatus, lang: Language): String = when (lang) {
        Language.EN -> when (status) {
            CheckStatus.NORMAL -> "Normal"
            CheckStatus.WATCH -> "A little different"
            CheckStatus.CHANGED -> "Clearly different"
            CheckStatus.SIGNAL_LOST -> "No signal"
        }
        Language.HI -> when (status) {
            CheckStatus.NORMAL -> "सामान्य"
            CheckStatus.WATCH -> "थोड़ा अलग"
            CheckStatus.CHANGED -> "साफ़ अलग"
            CheckStatus.SIGNAL_LOST -> "संकेत नहीं"
        }
    }

    fun explain(record: CheckRecord, lang: Language): Explanation {
        val change = ArrayList<String>()
        val advice = ArrayList<String>()
        when (record.status) {
            CheckStatus.NORMAL -> advice += t(lang, "Sound and vibration are close to what this machine normally shows.",
                "आवाज़ और कंपन वैसे ही हैं जैसे यह मशीन आम तौर पर दिखाती है।")
            CheckStatus.SIGNAL_LOST -> advice += t(lang,
                "Is the machine running, and is the phone pressed flat on it? Try again.",
                "क्या मशीन चल रही है और फ़ोन उस पर सपाट दबा है? फिर से जाँचें।")
            else -> {
                record.notes.forEach { change += changeLine(it, lang) }
                // Where to look first follows the strongest change only, and only when it is an increase.
                record.notes.firstOrNull()?.takeIf { it.deltaDb > 0.0 }?.let { advice += pointer(it, lang) }
                if (record.notes.isNotEmpty() && record.notes.all { it.channel == Channel.SOUND }) {
                    advice += t(lang,
                        "Only the microphone noticed a change, and it hears the whole room. Check for other noise nearby, then repeat the check.",
                        "सिर्फ़ माइक्रोफ़ोन ने बदलाव पकड़ा है, और वह पूरे कमरे की आवाज़ सुनता है। आस-पास की दूसरी आवाज़ों पर ध्यान दें और जाँच दोबारा करें।")
                }
                if (record.notes.isNotEmpty() && record.notes.all { it.deltaDb < 0.0 }) {
                    advice += t(lang,
                        "Lower than normal: the machine may be running slower, without load, or be switched off.",
                        "सामान्य से कम: मशीन धीमी चल रही हो, बिना लोड के हो या बंद हो सकती है।")
                }
                if (record.flatChange) {
                    advice += t(lang,
                        "All frequencies moved together. Pressing the phone differently can do this, so repeat the check holding the phone the same way.",
                        "ऊँची और नीची, सभी तरह की आवाज़-कंपन साथ बदले। फ़ोन को अलग तरह से दबाने से भी ऐसा हो सकता है, इसलिए फ़ोन को पहले जैसा पकड़कर दोबारा जाँचें।")
                }
            }
        }
        return Explanation(statusLabel(record.status, lang), change + advice, footer(lang), change, advice)
    }

    /** "just now", "3 hours ago", "yesterday", or a date for older checks, in English or Hindi. */
    fun relativeTime(thenMs: Long, nowMs: Long, lang: Language, zone: ZoneId): String {
        val diff = nowMs - thenMs
        val minutes = diff / MINUTE_MS
        val hours = diff / HOUR_MS
        val days = diff / DAY_MS
        return when {
            diff < MINUTE_MS -> t(lang, "just now", "अभी")
            diff < HOUR_MS -> t(lang, "$minutes min ago", "$minutes मिनट पहले")
            diff < DAY_MS -> if (hours == 1L) t(lang, "1 hour ago", "1 घंटा पहले") else t(lang, "$hours hours ago", "$hours घंटे पहले")
            diff < 2 * DAY_MS -> t(lang, "yesterday", "कल")
            diff < 7 * DAY_MS -> t(lang, "$days days ago", "$days दिन पहले")
            else -> {
                val then = Instant.ofEpochMilli(thenMs).atZone(zone)
                val sameYear = then.year == Instant.ofEpochMilli(nowMs).atZone(zone).year
                DateTimeFormatter.ofPattern(if (sameYear) "d MMM" else "d MMM yyyy", if (lang == Language.HI) Locale.forLanguageTag("hi-IN") else Locale.ENGLISH).format(then)
            }
        }
    }

    /**
     * What went wrong and what to do about it. [channel] matters for UNSTEADY: a steady hand cannot
     * fix a microphone that hears changing room noise.
     */
    fun problemText(code: ProblemCode, lang: Language, channel: Channel? = null): String = when {
        code == ProblemCode.UNSTEADY && channel == Channel.SOUND -> t(lang,
            "The sound kept changing during the recording (other machines or people nearby). Wait for a steadier moment and try again.",
            "रिकॉर्डिंग के दौरान आवाज़ बदलती रही (पास की दूसरी मशीनें या लोग)। थोड़ी स्थिर आवाज़ का समय देखकर फिर कोशिश करें।")
        code == ProblemCode.TOO_QUIET && channel == Channel.SOUND -> t(lang,
            "The microphone heard almost nothing. Is the machine running? In a very quiet room, a quiet machine can be too faint for Kaan.",
            "माइक्रोफ़ोन को लगभग कुछ सुनाई नहीं दिया। क्या मशीन चल रही है? बहुत शांत कमरे में धीमी मशीन Kaan के लिए बहुत हल्की हो सकती है।")
        else -> genericProblemText(code, lang)
    }

    /**
     * The problems worth showing: duplicates removed, and no "no machine signal" for a channel whose
     * input is blocked (the blocked microphone is the real reason, and the better advice).
     */
    fun visibleProblems(problems: List<Problem>): List<Problem> {
        val blocked = problems.filter { it.code == ProblemCode.MICROPHONE_BLOCKED }.map { it.channel }.toSet()
        return problems
            .filterNot { it.code == ProblemCode.TOO_QUIET && it.channel in blocked }
            .distinctBy { it.code to it.channel }
    }

    private fun genericProblemText(code: ProblemCode, lang: Language): String = when (code) {
        ProblemCode.TOO_SHORT -> t(lang,
            "The recording was too short. Keep the phone on the machine for the full time.",
            "रिकॉर्डिंग बहुत छोटी थी। पूरे समय फ़ोन को मशीन पर रखें।")
        ProblemCode.TOO_QUIET -> t(lang,
            "Kaan felt almost no vibration, about what the phone gives off lying still. Is the machine running, and is the phone pressed flat on it? A very quiet machine may be too faint for Kaan.",
            "Kaan को लगभग कोई कंपन महसूस नहीं हुआ, उतना ही जितना शांत पड़ा फ़ोन खुद देता है। क्या मशीन चल रही है और फ़ोन उस पर सपाट दबा है? बहुत धीमी मशीन Kaan के लिए बहुत हल्की हो सकती है।")
        ProblemCode.UNSTEADY -> t(lang,
            "The vibration changed too much during the recording. Press the phone flat and hold it steady, then try again.",
            "रिकॉर्डिंग के दौरान कंपन बहुत बदलता रहा। फ़ोन को सपाट दबाकर स्थिर पकड़ें, फिर कोशिश करें।")
        ProblemCode.CLIPPING -> t(lang,
            "The sound was too loud and distorted. Keep the phone a little away from the loudest part and try again.",
            "आवाज़ बहुत तेज़ थी और बिगड़ गई। फ़ोन को सबसे तेज़ हिस्से से थोड़ा दूर रखकर फिर कोशिश करें।")
        ProblemCode.INVALID_DATA -> t(lang,
            "The phone returned unusable data. Try again.",
            "फ़ोन से इस्तेमाल लायक डेटा नहीं आया। फिर से कोशिश करें।")
        ProblemCode.RATE_MISMATCH -> t(lang,
            "The sensor ran at a different speed than when this machine's baseline was recorded. Try again.",
            "सेंसर की गति मशीन की बेसलाइन रिकॉर्ड करते समय से अलग थी। फिर से कोशिश करें।")
        ProblemCode.INCONSISTENT_BASELINE -> t(lang,
            "This check is very different from the earlier healthy checks. Press the phone in the same spot with the machine running normally and try again. If the machine really changed, use \"Learn normal again\".",
            "यह जाँच पहले की सही जाँचों से बहुत अलग है। मशीन के सामान्य चलते समय फ़ोन को उसी जगह दबाकर फिर कोशिश करें। अगर मशीन सच में बदल गई है तो \"सामान्य स्थिति फिर से सिखाएँ\" चुनें।")
        ProblemCode.UNSUPPORTED_DEVICE -> t(lang,
            "This phone's accelerometer or microphone is too slow for Kaan, so it cannot check machines. Trying again will not help.",
            "इस फ़ोन का एक्सेलेरोमीटर या माइक्रोफ़ोन Kaan के लिए बहुत धीमा है, इसलिए यह मशीनें नहीं जाँच सकता। दोबारा कोशिश से कुछ नहीं बदलेगा।")
        ProblemCode.MICROPHONE_BLOCKED -> t(lang,
            "The microphone gave no sound at all. It may be switched off in the phone's quick settings or privacy settings, in use by a call or another app, or its permission may be off. Fix that and try again.",
            "माइक्रोफ़ोन से बिल्कुल आवाज़ नहीं आई। वह फ़ोन की क्विक सेटिंग या प्राइवेसी सेटिंग में बंद हो सकता है, किसी कॉल या दूसरे ऐप में इस्तेमाल हो रहा हो सकता है, या उसकी अनुमति बंद हो सकती है। इसे ठीक करके फिर कोशिश करें।")
        ProblemCode.BASELINE_SETTINGS_CHANGED -> t(lang,
            "The microphone or sensor settings are not the same as when this machine was set up (for example the app was updated, or the phone used another microphone). Try again once; if it keeps happening, use \"Learn normal again\".",
            "माइक्रोफ़ोन या सेंसर की सेटिंग वैसी नहीं है जैसी इस मशीन को जोड़ते समय थी (जैसे ऐप अपडेट हुआ, या फ़ोन ने दूसरा माइक्रोफ़ोन इस्तेमाल किया)। एक बार फिर कोशिश करें; बार-बार हो तो \"सामान्य स्थिति फिर से सिखाएँ\" चुनें।")
    }

    /** Lines for a one-page health record: the machine, today's result, recent history. */
    fun reportLines(machine: Machine, record: CheckRecord?, lang: Language, zone: ZoneId): List<String> {
        // The record is read in the app's language, dates included: a Hindi record with English month names mixes two languages.
        val locale = if (lang == Language.HI) Locale.forLanguageTag("hi-IN") else Locale.ENGLISH
        val formatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", locale).withZone(zone)
        val lines = ArrayList<String>()
        lines += t(lang, "Machine health record: ${machine.name}", "मशीन स्वास्थ्य रिकॉर्ड: ${machine.name}")
        machine.nameplate?.let { np ->
            val parts = listOfNotNull(np.make, np.power, np.rpm?.let { "$it rpm" })
            if (parts.isNotEmpty()) lines += parts.joinToString(", ")
        }
        if (record != null) {
            val e = explain(record, lang)
            lines += formatter.format(Instant.ofEpochMilli(record.atEpochMs))
            lines += e.headline
            lines += e.lines
            // A record is passed on to a mechanic or a manager without the screen around it, so it carries the same evidence
            // line and the same caution.
            val flagged = record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED
            if (flagged) EvidenceStrength.line(record, lang)?.let { lines += it }
            if (flagged) lines += repeatAdvice(lang)
        }
        val recent = machine.checks.takeLast(6).reversed()
        if (recent.isNotEmpty()) {
            lines += t(lang, "Recent checks", "हाल की जाँचें")
            recent.forEach {
                lines += "${formatter.format(Instant.ofEpochMilli(it.atEpochMs))}  ${statusLabel(it.status, lang)}"
            }
        }
        lines += footer(lang)
        return lines
    }

    /** Said after a result that is not normal: one odd check is not a trend, so repeat before anyone acts. */
    fun repeatAdvice(lang: Language): String = t(lang,
        "Not sure? Check again in a few minutes, holding the phone the same way. One odd check is not a trend.",
        "पक्का नहीं? कुछ मिनट बाद फ़ोन को उसी तरह पकड़कर फिर जाँचें। एक अलग जाँच रुझान नहीं होती।")

    fun footer(lang: Language): String = t(lang,
        "Kaan shows what changed, not why. If it keeps changing, ask a mechanic.",
        "Kaan बदलाव बताता है, कारण नहीं। अगर यह बदलता रहे तो मैकेनिक को दिखाएँ।")

    private fun changeLine(n: ChangeNote, lang: Language): String {
        val range = "${n.lowHz.roundToInt()}-${n.highHz.roundToInt()} Hz"
        val amount = String.format(Locale.US, "%.0f", abs(n.deltaDb))
        val up = n.deltaDb > 0.0
        return when (lang) {
            Language.EN -> "${channelName(n.channel, lang)} at $range: $amount dB ${if (up) "higher" else "lower"} than this machine's normal."
            Language.HI -> "${channelName(n.channel, lang)} $range पर: इस मशीन की सामान्य स्थिति से $amount dB ${if (up) "ज़्यादा" else "कम"}।"
        }
    }

    fun channelName(c: Channel, lang: Language): String = when (lang) {
        Language.EN -> if (c == Channel.VIBRATION) "Vibration" else "Sound"
        Language.HI -> if (c == Channel.VIBRATION) "कंपन" else "आवाज़"
    }

    /** Where to look first, by channel and frequency range. These are pointers, not diagnoses. */
    private fun pointer(n: ChangeNote, lang: Language): String {
        val centre = (n.lowHz + n.highHz) / 2.0
        return when (n.channel) {
            Channel.VIBRATION -> when {
                centre < 40.0 -> t(lang,
                    "Look first at mounting bolts, the base, the coupling, and balance (blades or pulley).",
                    "सबसे पहले माउंटिंग बोल्ट, आधार, कपलिंग और संतुलन (पंखे के ब्लेड या पुली) देखें।")
                centre < 100.0 -> t(lang,
                    "Look first at belts, the coupling and loose parts.",
                    "सबसे पहले बेल्ट, कपलिंग और ढीले हिस्से देखें।")
                else -> t(lang,
                    "Look first at bearings and lubrication.",
                    "सबसे पहले बेयरिंग और चिकनाई देखें।")
            }
            Channel.SOUND -> when {
                centre < 500.0 -> t(lang,
                    "Look first at mounting and loose covers.",
                    "सबसे पहले माउंटिंग और ढीले कवर देखें।")
                centre < 2000.0 -> t(lang,
                    "Look first at belts, blades and rattling parts.",
                    "सबसे पहले बेल्ट, पंखे के ब्लेड और खड़खड़ाते हिस्से देखें।")
                else -> t(lang,
                    "Look first at bearings, lubrication and air leaks.",
                    "सबसे पहले बेयरिंग, चिकनाई और हवा के रिसाव देखें।")
            }
        }
    }

    private fun t(lang: Language, en: String, hi: String): String = if (lang == Language.EN) en else hi
}
