package dev.fileagent.app.data

/** Small pieces of text the app keeps between runs, each under a name. Settings on the phone, a file on a computer. */
interface SavedValues {
    fun get(name: String): String?

    /** Saves all of these at once. Null forgets the value. */
    fun put(vararg values: Pair<String, String?>)
}

/** Locks secrets, such as AI keys, before they are saved. */
interface SecretLock {
    /** [plain], locked. Null when it can't be locked, and then it must not be saved at all. */
    fun seal(plain: String): String?

    /** Unlocks a saved value. "" when it can't be unlocked. */
    fun open(stored: String): String
}
