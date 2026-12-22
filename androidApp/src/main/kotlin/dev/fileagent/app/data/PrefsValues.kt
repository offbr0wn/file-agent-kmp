package dev.fileagent.app.data

import android.content.SharedPreferences

/** The app's private settings, for the code the phone and the computer share. */
class PrefsValues(private val prefs: SharedPreferences) : SavedValues {
    override fun get(name: String): String? = prefs.getString(name, null)

    override fun put(vararg values: Pair<String, String?>) {
        val edit = prefs.edit()
        values.forEach { (name, value) -> if (value == null) edit.remove(name) else edit.putString(name, value) }
        edit.apply()
    }
}
