package app.kaan.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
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
    /**
     * The "Look first at ..." sentence, or null when there is none. It is also one of [adviceLines] (and so
     * of [lines]); a screen can match it there to show it apart from the plain advice. It is a general
     * pointer, not a finding about this machine.
     */
    val pointerLine: String? = null,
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
    private const val DAYS_IN_WEEK = 7L

    /** A baseline of one or two checks is still being learned: the earlier check may be the odd one. */
    private val EARLY_BASELINE_CHECKS = 1 until CheckEngine.BASELINE_CHECKS

    private val EN_DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val EN_DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    /** Month names in plain everyday Hindi, so a Hindi screen never shows an English month. */
    private val HINDI_MONTHS = listOf(
        "जनवरी", "फ़रवरी", "मार्च", "अप्रैल", "मई", "जून",
        "जुलाई", "अगस्त", "सितंबर", "अक्टूबर", "नवंबर", "दिसंबर",
    )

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

    /**
     * The big word of a result card. A normal result and a lost signal keep their whole label ("Normal for this
     * machine" must not shrink to "Normal": a machine taught while faulty would read Normal); a change uses the
     * short word and says what it is a change from in [statusQualifier], so no word is said twice.
     */
    fun heroWord(status: CheckStatus, lang: Language): String = when (status) {
        CheckStatus.NORMAL, CheckStatus.SIGNAL_LOST -> statusLabel(status, lang)
        CheckStatus.WATCH, CheckStatus.CHANGED -> shortStatusLabel(status, lang)
    }

    /** The line under [heroWord] for a change: what it is different from. Null when the word already says everything. */
    fun statusQualifier(status: CheckStatus, lang: Language): String? = when (status) {
        CheckStatus.WATCH, CheckStatus.CHANGED -> t(lang, "from this machine's normal", "इस मशीन की सामान्य स्थिति से")
        CheckStatus.NORMAL, CheckStatus.SIGNAL_LOST -> null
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
        val change = if (showsChange(record.status)) record.notes.map { changeLine(it, lang) } else emptyList()
        // Where to look first follows the strongest change only, and only when it is an increase.
        val pointerText = if (showsChange(record.status)) pointerFor(record, lang) else null
        val advice = adviceFor(record, lang, pointerText)
        return Explanation(statusLabel(record.status, lang), change + advice, footer(lang), change, advice, pointerText)
    }

    /** NORMAL and SIGNAL_LOST have no changed bands to describe; every other status does. */
    private fun showsChange(status: CheckStatus): Boolean =
        status != CheckStatus.NORMAL && status != CheckStatus.SIGNAL_LOST

    private fun pointerFor(record: CheckRecord, lang: Language): String? =
        record.notes.firstOrNull()?.takeIf { it.deltaDb > 0.0 }?.let { pointer(it, lang) }

    private fun adviceFor(record: CheckRecord, lang: Language, pointerText: String?): List<String> = when (record.status) {
        CheckStatus.NORMAL -> listOf(t(lang,
            "Sound and vibration are close to what this machine normally shows.",
            "आवाज़ और कंपन उसके क़रीब हैं जो यह मशीन आम तौर पर दिखाती है।"))
        CheckStatus.SIGNAL_LOST -> listOf(t(lang,
            "Is the machine running, and is the phone pressed flat on it? Try again.",
            "क्या मशीन चल रही है और फ़ोन उस पर सपाट दबा है? फिर से जाँचें।"))
        else -> changeAdvice(record, lang, pointerText)
    }

    private fun changeAdvice(record: CheckRecord, lang: Language, pointerText: String?): List<String> = buildList {
        pointerText?.let { add(it) }
        if (record.notes.isNotEmpty() && record.notes.all { it.channel == Channel.SOUND }) {
            add(t(lang,
                "Only the microphone noticed a change, and it hears the whole room. Check for other noise nearby, then repeat the check.",
                "सिर्फ़ माइक्रोफ़ोन ने बदलाव पकड़ा है, और वह पूरे कमरे की आवाज़ सुनता है। आस-पास की दूसरी आवाज़ों पर ध्यान दें और जाँच दोबारा करें।"))
        }
        if (record.notes.isNotEmpty() && record.notes.all { it.deltaDb < 0.0 }) {
            add(t(lang,
                "Lower than normal: the machine may be running slower, without load, or be switched off.",
                "सामान्य से कम: मशीन धीमी चल रही हो, बिना लोड के हो या बंद हो सकती है।"))
        }
        if (record.flatChange) {
            add(t(lang,
                "The whole sound and vibration moved together. Pressing the phone differently can do this, so repeat the check holding the phone the same way.",
                "पूरी आवाज़ और कंपन एक साथ बदले। फ़ोन को अलग तरह से दबाने से भी ऐसा हो सकता है, इसलिए फ़ोन को पहले जैसा पकड़कर दोबारा जाँचें।"))
        }
    }

    /**
     * "just now", "3 minutes ago", "3 hours ago", "yesterday", "3 days ago", or a date (in the chosen language) for
     * older checks. Past the first hour the words follow the calendar in [zone], not the length of the gap: a check
     * from the date before today is "yesterday" even when it was under 24 hours ago, and one from two dates back is
     * "2 days ago" even when it was only just over 24 hours ago.
     */
    fun relativeTime(thenMs: Long, nowMs: Long, lang: Language, zone: ZoneId): String {
        val diff = nowMs - thenMs
        if (diff < MINUTE_MS) return t(lang, "just now", "अभी")
        // Under an hour is always minutes, even across midnight: "yesterday" for a check made 20 minutes ago would be wrong.
        if (diff < HOUR_MS) {
            val minutes = diff / MINUTE_MS
            return t(lang, "$minutes min ago", "$minutes मिनट पहले")
        }
        val then = Instant.ofEpochMilli(thenMs).atZone(zone)
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        val daysBack = ChronoUnit.DAYS.between(then.toLocalDate(), now.toLocalDate())
        return when {
            daysBack <= 0L -> hoursAgo(diff / HOUR_MS, lang)
            daysBack == 1L -> t(lang, "yesterday", "कल")
            daysBack < DAYS_IN_WEEK -> t(lang, "$daysBack days ago", "$daysBack दिन पहले")
            else -> dateText(then, lang, withYear = then.year != now.year)
        }
    }

    private fun hoursAgo(hours: Long, lang: Language): String =
        if (hours == 1L) t(lang, "1 hour ago", "1 घंटा पहले") else t(lang, "$hours hours ago", "$hours घंटे पहले")

    /** "12 Dec" or "12 Dec 2025" in English; "12 दिसंबर" or "12 दिसंबर 2025" in Hindi. */
    private fun dateText(then: ZonedDateTime, lang: Language, withYear: Boolean): String = when (lang) {
        Language.EN -> (if (withYear) EN_DAY_MONTH_YEAR else EN_DAY_MONTH).format(then)
        Language.HI -> "${then.dayOfMonth} ${HINDI_MONTHS[then.monthValue - 1]}" + if (withYear) " ${then.year}" else ""
    }

    /** "12 Dec 2025, 14:05" in English; the Hindi form uses a Hindi month name and the same 24-hour clock. */
    fun dateTimeText(epochMs: Long, lang: Language, zone: ZoneId): String {
        val at = Instant.ofEpochMilli(epochMs).atZone(zone)
        return "${dateText(at, lang, withYear = true)}, ${CLOCK.format(at)}"
    }

    /**
     * What went wrong and what to do about it. [channel] matters for UNSTEADY: a steady hand cannot
     * fix a microphone that hears changing room noise. [earlierChecks] is how many normal checks the machine
     * holds (null when not known) and matters for INCONSISTENT_BASELINE: with only one or two, the earlier check
     * may be the odd one, so the text says so and offers to start over. Every other code ignores it.
     */
    fun problemText(code: ProblemCode, lang: Language, channel: Channel? = null, earlierChecks: Int? = null): String = when {
        code == ProblemCode.INCONSISTENT_BASELINE && earlierChecks != null && earlierChecks in EARLY_BASELINE_CHECKS ->
            earlyInconsistentBaselineText(lang)
        code == ProblemCode.UNSTEADY && channel == Channel.SOUND -> t(lang,
            "The sound kept changing during the recording (other machines or people nearby). Wait for a steadier moment and try again.",
            "रिकॉर्डिंग के दौरान आवाज़ बदलती रही (पास की दूसरी मशीनें या लोग)। आवाज़ ज़्यादा स्थिर होने तक रुकें और फिर कोशिश करें।")
        code == ProblemCode.TOO_QUIET && channel == Channel.SOUND -> t(lang,
            "The microphone heard almost nothing. Is the machine running? In a very quiet room, a quiet machine can be too faint for Kaan.",
            "माइक्रोफ़ोन को लगभग कुछ सुनाई नहीं दिया। क्या मशीन चल रही है? बहुत शांत कमरे में धीमी मशीन Kaan के लिए बहुत हल्की हो सकती है।")
        else -> genericProblemText(code, lang)
    }

    /**
     * The problems worth showing: duplicates removed, and no "could not feel the machine" for a channel
     * whose input is blocked (the blocked microphone is the real reason, and the better advice).
     */
    fun visibleProblems(problems: List<Problem>): List<Problem> {
        val blocked = problems.filter { it.code == ProblemCode.MICROPHONE_BLOCKED }.map { it.channel }.toSet()
        return problems
            .filterNot { it.code == ProblemCode.TOO_QUIET && it.channel in blocked }
            .distinctBy { it.code to it.channel }
    }

    /**
     * The refusal while the baseline holds only one or two checks. The second sentence is the one the result card
     * shows under its headline (at most 20 words), so it carries the way out and says where it is: the result card has
     * no such button, "Learn normal again" is in the machine's menu. The third sentence stands on its own because the
     * card moves it under "More details", away from the instruction; it is the old advice (press in the same spot).
     */
    private fun earlyInconsistentBaselineText(lang: Language): String = t(lang,
        "This check is very different from the earlier normal checks. An earlier check may be the odd one: in the machine's menu, choose \"Learn normal again\". You can also press the phone in the same spot with the machine running normally and try again.",
        "यह जाँच पहले की सामान्य जाँचों से बहुत अलग है। शायद पहले की कोई जाँच अलग रही हो: मशीन के मेनू में \"सामान्य स्थिति फिर से सिखाएँ\" चुनें। आप मशीन के सामान्य चलते समय फ़ोन को उसी जगह दबाकर भी फिर कोशिश कर सकते हैं।")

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
            "The sensor ran at a different speed than when this machine's normal was learned. Try again.",
            "सेंसर की गति मशीन की सामान्य स्थिति सीखते समय से अलग थी। फिर से कोशिश करें।")
        ProblemCode.INCONSISTENT_BASELINE -> t(lang,
            "This check is very different from the earlier normal checks. Press the phone in the same spot with the machine running normally and try again. If the machine really changed, use \"Learn normal again\".",
            "यह जाँच पहले की सामान्य जाँचों से बहुत अलग है। मशीन के सामान्य चलते समय फ़ोन को उसी जगह दबाकर फिर कोशिश करें। अगर मशीन सच में बदल गई है तो \"सामान्य स्थिति फिर से सिखाएँ\" चुनें।")
        ProblemCode.UNSUPPORTED_DEVICE -> t(lang,
            "This phone's vibration sensor or microphone is too slow for Kaan, so it cannot check machines. Trying again will not help.",
            "इस फ़ोन का कंपन सेंसर या माइक्रोफ़ोन Kaan के लिए बहुत धीमा है, इसलिए यह मशीनें नहीं जाँच सकता। दोबारा कोशिश से कुछ नहीं बदलेगा।")
        ProblemCode.MICROPHONE_BLOCKED -> t(lang,
            "No sound from the microphone. Check it is on, not in use by a call, and that Kaan has microphone permission. Then try again.",
            "माइक्रोफ़ोन से आवाज़ नहीं आई। देखें कि वह चालू है, किसी कॉल में इस्तेमाल नहीं हो रहा, और Kaan को माइक्रोफ़ोन की अनुमति है। फिर कोशिश करें।")
        ProblemCode.BASELINE_SETTINGS_CHANGED -> t(lang,
            "The microphone or sensor settings are not the same as when this machine was set up (for example the app was updated, or the phone used another microphone). Try again once; if it keeps happening, use \"Learn normal again\".",
            "माइक्रोफ़ोन या सेंसर की सेटिंग वैसी नहीं है जैसी इस मशीन को जोड़ते समय थी (जैसे ऐप अपडेट हुआ, या फ़ोन ने दूसरा माइक्रोफ़ोन इस्तेमाल किया)। एक बार फिर कोशिश करें; बार-बार हो तो \"सामान्य स्थिति फिर से सिखाएँ\" चुनें।")
    }

    /** Lines for a one-page check record: the machine, today's result, recent history. */
    fun reportLines(machine: Machine, record: CheckRecord?, lang: Language, zone: ZoneId): List<String> {
        val lines = ArrayList<String>()
        // A name saved before the length limit can be hundreds of characters: cut it so it cannot flood the shared record.
        // A blank name is left as it is (the cap would make it empty).
        val name = MachineNames.capped(machine.name, MachineNames.MAX_CHARS).ifEmpty { machine.name }
        lines += t(lang, "Machine check record: $name", "मशीन की जाँच का रिकॉर्ड: $name")
        machine.nameplate?.let { np ->
            val parts = listOfNotNull(np.make, np.power, np.rpm?.let { "$it rpm" })
            if (parts.isNotEmpty()) lines += parts.joinToString(", ")
        }
        if (record != null) {
            val e = explain(record, lang)
            lines += dateTimeText(record.atEpochMs, lang, zone)
            lines += e.headline
            lines += e.changeLines
            // The "look first" pointer is a guess, so the record shows it only for a clear change, and says what it is.
            if (record.status == CheckStatus.CHANGED) e.pointerLine?.let { lines += pointerLabel(lang) + it }
            lines += e.adviceLines.filterNot { it == e.pointerLine }
            // A record is passed on to a mechanic or a manager without the screen around it, so it carries the same evidence
            // line and the same caution.
            val flagged = record.status == CheckStatus.WATCH || record.status == CheckStatus.CHANGED
            if (flagged) EvidenceStrength.line(record, lang)?.let { lines += it }
            if (flagged) lines += repeatAdvice(lang)
        }
        // Only checks against the machine's current normal: after "Learn normal again" the older ones belong to a discarded normal.
        val recent = machine.currentChecks.takeLast(6).reversed()
        if (recent.isNotEmpty()) {
            lines += t(lang, "Recent checks", "हाल की जाँचें")
            recent.forEach {
                lines += "${dateTimeText(it.atEpochMs, lang, zone)}  ${statusLabel(it.status, lang)}"
            }
        }
        lines += footer(lang)
        return lines
    }

    /** Said after a result that is not normal: one odd check is not a trend, so repeat before anyone acts. */
    fun repeatAdvice(lang: Language): String = t(lang,
        "Not sure? Check again in a few minutes, holding the phone the same way. One odd check is not a trend.",
        "पक्का नहीं? कुछ मिनट बाद फ़ोन को उसी तरह पकड़कर फिर जाँचें। एक अलग जाँच रुझान नहीं होती।")

    /** Put in front of the "Look first at ..." pointer wherever it is shown outside the result screen's own framing. */
    fun pointerLabel(lang: Language): String = t(lang,
        "A general place to start (a guess, not a finding): ",
        "शुरू करने की एक आम जगह (अनुमान, निष्कर्ष नहीं): ")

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
