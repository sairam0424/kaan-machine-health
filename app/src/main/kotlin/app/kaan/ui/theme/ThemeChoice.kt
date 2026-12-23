package app.kaan.ui.theme

/**
 * Which look the app wears. Light is the first look (it reads best in sunlight, and a workshop is usually bright);
 * Dark is a choice, for a dim room or an OLED phone; System follows the phone's own setting.
 */
enum class ThemeChoice {
    LIGHT,
    DARK,
    SYSTEM,
    ;

    /** Whether the dark look applies now, given the phone's own setting. */
    fun isDark(systemIsDark: Boolean): Boolean = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> systemIsDark
    }

    companion object {
        val DEFAULT = LIGHT

        /** The saved name, or the default for nothing saved or a name this version does not know. */
        fun fromSaved(name: String?): ThemeChoice = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
