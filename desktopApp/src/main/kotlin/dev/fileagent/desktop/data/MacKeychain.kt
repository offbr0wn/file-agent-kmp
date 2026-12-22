package dev.fileagent.desktop.data

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference

/** One secret in the Mac's Keychain, called [service] and [account]. */
class MacKeychain(service: String, account: String) {
    private val service = service.toByteArray()
    private val account = account.toByteArray()

    /** The saved key, or a new one saved now. Null when the person, or the Mac, says no. */
    fun keyOrNew(): ByteArray? {
        val length = IntByReference()
        val data = PointerByReference()
        return when (security.SecKeychainFindGenericPassword(null, service.size, service, account.size, account, length, data, null)) {
            FOUND -> try {
                data.value.getByteArray(0, length.value)
            } finally {
                security.SecKeychainItemFreeContent(null, data.value)
            }
            NOT_THERE -> KeyLock.newKey().takeIf { key ->
                security.SecKeychainAddGenericPassword(null, service.size, service, account.size, account, key.size, key, null) == FOUND
            }
            // Turned down, or the Keychain is locked. A new key here would lose what the old one locked.
            else -> null
        }
    }

    fun forget() {
        val item = PointerByReference()
        val found = security.SecKeychainFindGenericPassword(null, service.size, service, account.size, account, null, null, item)
        if (found == FOUND) security.SecKeychainItemDelete(item.value)
    }

    @Suppress("ktlint:standard:function-naming")
    private interface Security : Library {
        fun SecKeychainFindGenericPassword(
            keychain: Pointer?,
            serviceLength: Int,
            service: ByteArray,
            accountLength: Int,
            account: ByteArray,
            passwordLength: IntByReference?,
            password: PointerByReference?,
            item: PointerByReference?,
        ): Int

        fun SecKeychainAddGenericPassword(
            keychain: Pointer?,
            serviceLength: Int,
            service: ByteArray,
            accountLength: Int,
            account: ByteArray,
            passwordLength: Int,
            password: ByteArray,
            item: PointerByReference?,
        ): Int

        fun SecKeychainItemFreeContent(attributes: Pointer?, data: Pointer?): Int

        fun SecKeychainItemDelete(item: Pointer?): Int

        fun SecKeychainSetUserInteractionAllowed(allowed: Boolean): Int
    }

    companion object {
        private const val FOUND = 0
        private const val NOT_THERE = -25300

        private val security: Security by lazy { Native.load("Security", Security::class.java) }

        /** For tests on a Mac nobody is sitting at: a question on screen would wait for ever. */
        fun neverAsk() {
            security.SecKeychainSetUserInteractionAllowed(false)
        }
    }
}
