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

/** Where the on-phone model download stands. */
enum class ModelStatus { None, Downloading, Ready, Failed }
