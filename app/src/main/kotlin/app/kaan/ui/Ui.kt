package app.kaan.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.kaan.domain.CheckStatus
import app.kaan.domain.Language
import app.kaan.domain.MachineKind
import app.kaan.domain.Explainer
import java.text.DateFormat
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

    fun statusColor(status: CheckStatus): Color = when (status) {
        CheckStatus.NORMAL -> Color(0xFF2E7D32)
        CheckStatus.WATCH -> Color(0xFFB26A00)
        CheckStatus.CHANGED -> Color(0xFFC62828)
        CheckStatus.SIGNAL_LOST -> Color(0xFF546E7A)
    }

    fun kindName(kind: MachineKind, lang: Language): String = when (kind) {
        MachineKind.PUMP -> t(lang, "Pump", "पंप")
        MachineKind.MOTOR -> t(lang, "Motor", "मोटर")
        MachineKind.FAN -> t(lang, "Fan", "पंखा")
        MachineKind.MILL -> t(lang, "Mill", "चक्की")
        MachineKind.COMPRESSOR -> t(lang, "Compressor", "कंप्रेसर")
        MachineKind.OTHER -> t(lang, "Other", "अन्य")
    }

    // DateFormat is costly to build and not thread-safe; the UI formats on the main thread only.
    // The locale is part of the key so a language change at runtime is honoured.
    private var cachedLocale: Locale? = null
    private var cachedFormat: DateFormat? = null

    fun dateTime(epochMs: Long): String {
        val locale = Locale.getDefault()
        val format = cachedFormat?.takeIf { cachedLocale == locale }
            ?: DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).also {
                cachedLocale = locale
                cachedFormat = it
            }
        return format.format(Date(epochMs))
    }
}

@Composable
fun StatusBadge(status: CheckStatus, lang: Language, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Ui.statusColor(status), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            Explainer.statusLabel(status, lang),
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
