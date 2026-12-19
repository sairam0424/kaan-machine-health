package app.kaan.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import app.kaan.domain.Explainer
import app.kaan.domain.Language
import app.kaan.domain.Machine
import app.kaan.domain.MachineKind
import app.kaan.domain.SampleMachine
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** Opens this app's page in system settings, where a denied permission can be granted again. */
fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

object Ui {
    fun t(lang: Language, en: String, hi: String): String = if (lang == Language.EN) en else hi

    /** A machine's name for display: the example machine's name follows the app language; a name the user typed is theirs. */
    fun machineName(machine: Machine, lang: Language): String = if (machine.isSample) SampleMachine.displayName(lang) else machine.name

    fun kindName(kind: MachineKind, lang: Language): String = when (kind) {
        MachineKind.PUMP -> t(lang, "Pump", "पंप")
        MachineKind.MOTOR -> t(lang, "Motor", "मोटर")
        MachineKind.FAN -> t(lang, "Fan", "पंखा")
        MachineKind.MILL -> t(lang, "Mill", "चक्की")
        MachineKind.COMPRESSOR -> t(lang, "Compressor", "कंप्रेसर")
        MachineKind.OTHER -> t(lang, "Other", "अन्य")
    }

    /** "3 hours ago" style text for a check time. */
    fun ago(thenMs: Long, lang: Language): String =
        Explainer.relativeTime(thenMs, System.currentTimeMillis(), lang, ZoneId.systemDefault())

    // DateFormat is costly to build and not thread-safe; the UI formats on the main thread only.
    // The locale is part of the key so a language change at runtime is honoured.
    private var cachedLocale: Locale? = null
    private var cachedFormat: DateFormat? = null

    private val HINDI_LOCALE: Locale = Locale.forLanguageTag("hi-IN")
    private val ENGLISH_LOCALE: Locale = Locale.ENGLISH

    /** Day first, 24-hour clock: the same shape as the English old-date text in Explainer ("d MMM yyyy, HH:mm"). */
    private const val ENGLISH_DATE_TIME_PATTERN = "d MMM yyyy, HH:mm"

    /**
     * The date in the app's own language, never the phone's: a Hindi screen should not show English month
     * names, and an English screen should not show another script because the phone is set to another language.
     * English is day first with a 24-hour clock, like the rest of the app; Hindi follows the hi-IN style.
     */
    fun dateTime(epochMs: Long, lang: Language): String {
        val locale = if (lang == Language.HI) HINDI_LOCALE else ENGLISH_LOCALE
        val format = cachedFormat?.takeIf { cachedLocale == locale }
            ?: newDateTimeFormat(locale).also {
                cachedLocale = locale
                cachedFormat = it
            }
        return format.format(Date(epochMs))
    }

    private fun newDateTimeFormat(locale: Locale): DateFormat =
        if (locale == HINDI_LOCALE) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
        } else {
            SimpleDateFormat(ENGLISH_DATE_TIME_PATTERN, locale)
        }
}
