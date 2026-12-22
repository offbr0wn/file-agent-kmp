package dev.fileagent.desktop.data

import com.sun.jna.platform.win32.Crypt32Util
import dev.fileagent.app.data.SecretLock
import dev.fileagent.desktop.HostOs
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Locks AI keys and the account key with the computer's own safe, so a copy of the settings file is no use
 * to anyone: Windows ties it to the person's sign-in, and a Mac keeps the key to it in the Keychain.
 */
fun computerLock(os: HostOs, dataFolder: File): SecretLock = when (os) {
    HostOs.Windows -> WindowsLock
    HostOs.Mac -> KeyLock(MacKeychain("File Agent", "saved keys")::keyOrNew)
    // Only for development: there is no Linux app.
    HostOs.Linux -> KeyLock { keyFile(File(dataFolder, "lock.key")) }
}

private object WindowsLock : SecretLock {
    override fun seal(plain: String): String? =
        runCatching { Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(plain.toByteArray())) }.getOrNull()

    override fun open(stored: String): String {
        if (stored.isEmpty()) return ""
        return runCatching { String(Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(stored))) }.getOrDefault("")
    }
}

/** AES-GCM with a key that [findKey] keeps somewhere safe. Null when it can't, and then nothing is saved. */
class KeyLock(private val findKey: () -> ByteArray?) : SecretLock {
    private val random = SecureRandom()

    // Asked for once, and only when there is something to lock or unlock: a Mac may ask the person about it.
    private val key: SecretKeySpec? by lazy { runCatching(findKey).getOrNull()?.let { SecretKeySpec(it, "AES") } }

    override fun seal(plain: String): String? = runCatching {
        val start = ByteArray(START).also(random::nextBytes)
        val cipher = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, key!!, GCMParameterSpec(TAG_BITS, start)) }
        Base64.getEncoder().encodeToString(start + cipher.doFinal(plain.toByteArray()))
    }.getOrNull()

    override fun open(stored: String): String {
        if (stored.isEmpty()) return ""
        return runCatching {
            val all = Base64.getDecoder().decode(stored)
            val cipher = Cipher.getInstance(AES).apply { init(Cipher.DECRYPT_MODE, key!!, GCMParameterSpec(TAG_BITS, all, 0, START)) }
            String(cipher.doFinal(all, START, all.size - START))
        }.getOrDefault("")
    }

    companion object {
        private const val AES = "AES/GCM/NoPadding"
        private const val START = 12
        private const val TAG_BITS = 128

        fun newKey(): ByteArray = ByteArray(32).also(SecureRandom()::nextBytes)
    }
}

private fun keyFile(file: File): ByteArray {
    if (file.isFile) return file.readBytes()
    file.parentFile.mkdirs()
    Files.createFile(file.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
    return KeyLock.newKey().also(file::writeBytes)
}
