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
import java.time.ZoneId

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

    /**
     * The date and time in the app's own language, never the phone's. English is day first with a 24-hour clock
     * ("19 Dec 2026, 20:03"); Hindi has Hindi month names and the same clock. One implementation (in the domain,
     * where it is tested) serves the history list and the shared record, and it reads the phone's time zone each time.
     */
    fun dateTime(epochMs: Long, lang: Language): String = Explainer.dateTimeText(epochMs, lang, ZoneId.systemDefault())
}
