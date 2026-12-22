package dev.fileagent.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Locks secrets (AI keys, NAS passwords) before they are saved. The lock's key lives in the
 * phone's secure hardware (Android Keystore) and never leaves it, so a copy of the app's
 * saved data is useless on its own.
 */
object Vault : SecretLock {
    private const val ALIAS = "file_agent_vault"
    private const val PREFIX = "v1:"

    // Loading the keystore and unlocking a value each take a trip to the phone's secure
    // hardware. The key handle and unlocked values are kept for the app's life, so screens that
    // check every saved AI key (AI settings, start-up) don't wait on that hardware each time.
    @Volatile private var cachedKey: SecretKey? = null
    private val opened = java.util.concurrent.ConcurrentHashMap<String, String>()

    @Synchronized
    private fun key(): SecretKey {
        cachedKey?.let { return it }
        return loadKey().also { cachedKey = it }
    }

    private fun loadKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    fun isSealed(stored: String): Boolean = stored.startsWith(PREFIX)

    /**
     * Locks [plain]. Returns null when the phone's keystore can't lock it: callers then don't
     * save the secret at all, so it is never written to disk as plain text.
     */
    override fun seal(plain: String): String? {
        if (plain.isEmpty() || isSealed(plain)) return plain
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
            val out = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            (PREFIX + Base64.encodeToString(out, Base64.NO_WRAP)).also { opened[it] = plain }
        }.getOrNull()
    }

    /** Unlocks a saved value. Values saved before locking existed come back unchanged. */
    override fun open(stored: String): String {
        if (!isSealed(stored)) return stored
        opened[stored]?.let { return it }
        return runCatching {
            val raw = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
            String(cipher.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8).also { opened[stored] = it }
        }.getOrDefault("")
    }
}
