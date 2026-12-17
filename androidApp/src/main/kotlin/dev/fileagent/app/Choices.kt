package dev.fileagent.app

import androidx.annotation.StringRes

/** Light, dark, or follow the phone. [key] is what's saved. */
enum class ThemeMode(val key: String, @StringRes val label: Int) {
    System("system", R.string.theme_system),
    Light("light", R.string.theme_light),
    Dark("dark", R.string.theme_dark),
    ;

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: System
    }
}

/** How the AI talks. [key] is what's saved and what the agent reads. */
enum class ReplyStyle(val key: String, @StringRes val label: Int) {
    Short("short", R.string.reply_short),
    Detailed("detailed", R.string.reply_detailed),
    ;

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: Short
    }
}

/** The app's font, picked in Settings. [key] is what's saved. Original is the phone's own font. */
enum class AppFont(val key: String, @StringRes val label: Int, @StringRes val note: Int) {
    Original("original", R.string.font_original, R.string.font_original_note),
    Manrope("manrope", R.string.font_manrope, R.string.font_manrope_note),
    Inter("inter", R.string.font_inter, R.string.font_inter_note),
    Nunito("nunito", R.string.font_nunito, R.string.font_nunito_note),
    SpaceGrotesk("space_grotesk", R.string.font_space_grotesk, R.string.font_space_grotesk_note),
    Atkinson("atkinson", R.string.font_atkinson, R.string.font_atkinson_note),
    ;

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: Original
    }
}

/** How cards and bars look, picked in Settings. [key] is what's saved. Glass is in beta. */
enum class AppStyle(val key: String, @StringRes val label: Int, @StringRes val note: Int) {
    Classic("classic", R.string.style_classic, R.string.style_classic_note),
    Glass("glass", R.string.style_glass, R.string.style_glass_note),
    ;

    companion object {
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: Classic
    }
}

/** Where the on-phone model download stands. */
enum class ModelStatus { None, Downloading, Ready, Failed }
