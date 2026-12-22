package dev.fileagent.desktop.data

import dev.fileagent.desktop.HostOs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ComputerLockTest {
    @get:Rule val tmp = TemporaryFolder()
    private val keychain = MacKeychain("File Agent test", "saved keys test")

    @After fun tidy() {
        if (HostOs.current == HostOs.Mac) keychain.forget()
    }

    @Test
    fun whatIsLockedOpensAgainOnlyWithTheSameKey() {
        val key = KeyLock.newKey()
        val sealed = KeyLock { key }.seal("sk-secret")!!
        assertFalse("sk-secret" in sealed)
        assertEquals("sk-secret", KeyLock { key }.open(sealed))
        assertEquals("", KeyLock { KeyLock.newKey() }.open(sealed))
        assertEquals("", KeyLock { key }.open("rubbish"))
        assertNotEquals("the same words never look the same twice", sealed, KeyLock { key }.seal("sk-secret"))
    }

    @Test
    fun withoutAKeyNothingIsSaved() {
        assertNull(KeyLock { null }.seal("sk-secret"))
        assertNull(KeyLock { error("no") }.seal("sk-secret"))
    }

    /** Windows and Linux: the real lock of this computer. */
    @Test
    fun thisComputersLockWorks() {
        assumeTrue(HostOs.current != HostOs.Mac)
        val sealed = computerLock(HostOs.current, tmp.root).seal("sk-secret")!!
        assertFalse("sk-secret" in sealed)
        assertEquals("sk-secret", computerLock(HostOs.current, tmp.root).open(sealed))
    }

    /** The real Keychain, under a name only this test uses. */
    @Test
    fun theMacKeychainKeepsTheKey() {
        assumeTrue(HostOs.current == HostOs.Mac)
        MacKeychain.neverAsk()
        val key = keychain.keyOrNew()
        assumeTrue("this Mac's keychain is locked", key != null)
        assertEquals(key!!.toList(), keychain.keyOrNew()!!.toList())
    }

    @Test
    fun settingsAreKeptInTheirFile() {
        val file = File(tmp.root, "settings.json")
        ValuesFile(file).put("a" to "1", "b" to "2")
        ValuesFile(file).put("a" to null)
        assertNull(ValuesFile(file).get("a"))
        assertEquals("2", ValuesFile(file).get("b"))
    }
}
