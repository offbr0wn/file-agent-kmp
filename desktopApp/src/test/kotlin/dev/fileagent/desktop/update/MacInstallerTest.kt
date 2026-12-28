package dev.fileagent.desktop.update

import com.sun.net.httpserver.HttpServer
import dev.fileagent.desktop.HostOs
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest

class MacInstallerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val http = HttpClient(OkHttp) { install(HttpTimeout) }
    private lateinit var server: HttpServer
    private var served = ByteArray(0)
    private val folder by lazy { File(tmp.root, "update files") }
    private val app by lazy { fakeApp(File(tmp.root, "Applications/File Agent.app"), 52) }
    private val installer by lazy { MacInstaller(http, folder, app, 52) }

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { call ->
            call.sendResponseHeaders(200, served.size.toLong())
            call.responseBody.use { it.write(served) }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
        http.close()
    }

    private fun fakeApp(at: File, build: Int, bundle: String = "dev.fileagent.desktop"): File {
        File(at, "Contents").mkdirs()
        File(at, "Contents/Info.plist").writeText(
            """<?xml version="1.0" encoding="UTF-8"?><plist version="1.0"><dict><key>CFBundleIdentifier</key><string>$bundle</string>""" +
                "<key>CFBundleShortVersionString</key><string>1.0.$build</string></dict></plist>",
        )
        return at
    }

    private fun version(build: Int, sha: String = MessageDigest.getInstance("SHA-256").digest(served).toHexString()) =
        NewVersion(build, emptyList(), "http://127.0.0.1:${server.address.port}/new.dmg", served.size.toLong(), sha)

    private fun run(vararg command: String): Int =
        ProcessBuilder(*command).redirectErrorStream(true).redirectOutput(tmp.newFile()).start().waitFor()

    /** Runs the script the way the app does, for a process that has already closed. */
    private fun swap(old: File, new: File, waiting: File, pid: Long = closedProcess()): Int {
        val script = File(tmp.root, "swap.sh").apply { writeText(MacInstaller.SWAP) }
        return run("/bin/sh", script.path, "$pid", old.path, new.path, waiting.path, "")
    }

    private fun closedProcess(): Long = ProcessBuilder("true").start().also { it.waitFor() }.pid()

    private fun buildOf(app: File) = Regex("1\\.0\\.(\\d+)").find(File(app, "Contents/Info.plist").readText())!!.groupValues[1].toInt()

    /** The script and a Mac's folders don't exist on Windows, where this code never runs. Linux has both. */
    private fun needsAMacsPaths() = assumeTrue(HostOs.current != HostOs.Windows)

    @Test
    fun knowsWhereItRunsFrom() {
        assertEquals(
            File("/Applications/File Agent.app"),
            MacInstaller.runningApp("/Applications/File Agent.app/Contents/MacOS/File Agent"),
        )
        assertNull(MacInstaller.runningApp(null))
        assertEquals(57, MacInstaller.buildOf("1.0.57"))
        assertNull(MacInstaller.buildOf("1.0.0"))
        assertNull(MacInstaller.buildOf(null))
    }

    @Test
    fun saysWhenItCannotReplaceItself() {
        needsAMacsPaths()
        fun at(path: String) = MacInstaller(http, folder, File(path), 52).obstacle()
        assertEquals(UpdateProblem.NotInApplications, at("/Volumes/File Agent/File Agent.app"))
        assertEquals(UpdateProblem.NotInApplications, at("/private/var/folders/x/AppTranslocation/1/d/File Agent.app"))
        assertEquals(UpdateProblem.NotAllowed, at("/nowhere/File Agent.app"))
        assertNull(installer.obstacle())
    }

    @Test
    fun aDamagedDownloadIsNeverUnpacked() = runBlocking {
        served = ByteArray(300_000) { 1 }
        val steps = mutableListOf<Long>()
        assertEquals(UpdateProblem.BrokeOff, installer.prepare(version(57, "00")) { steps += it })
        assertEquals(300_000L, steps.last())
        assertFalse(File(folder, "new").exists())
        assertFalse(installer.swap(false))
    }

    @Test
    fun theNewAppTakesTheOldOnesPlace() {
        needsAMacsPaths()
        val new = fakeApp(File(tmp.root, "new/File Agent.app"), 57)
        val waiting = File(tmp.root, "old.app")
        swap(app, new, waiting)
        assertEquals(57, buildOf(app))
        assertFalse(waiting.exists())
    }

    @Test
    fun theOldAppComesBackWhenTheNewOneIsNotThere() {
        needsAMacsPaths()
        swap(app, File(tmp.root, "missing.app"), File(tmp.root, "old.app"))
        assertEquals(52, buildOf(app))
    }

    @Test
    fun waitsUntilTheAppHasClosed() {
        needsAMacsPaths()
        val new = fakeApp(File(tmp.root, "new/File Agent.app"), 57)
        val running = ProcessBuilder("sleep", "1").start()
        // So that it doesn't stay behind as a process nobody has asked about.
        Thread { running.waitFor() }.start()
        val before = System.nanoTime()
        swap(app, new, File(tmp.root, "old.app"), running.pid())
        assertTrue(System.nanoTime() - before > 500_000_000)
        assertEquals(57, buildOf(app))
    }

    /** The whole way with the Mac's own tools: a real .dmg, downloaded, unpacked and put in place. */
    @Test
    fun aRealDownloadEndsUpInApplications() = runBlocking {
        assumeTrue(HostOs.current == HostOs.Mac)
        fun serve(build: Int, bundle: String = "dev.fileagent.desktop") {
            val source = File(tmp.root, "source").apply { deleteRecursively() }
            fakeApp(File(source, "File Agent.app"), build, bundle)
            val dmg = File(tmp.root, "made.dmg").apply { delete() }
            assertEquals(0, run("/usr/bin/hdiutil", "create", "-srcfolder", source.path, "-volname", "File Agent", dmg.path))
            served = dmg.readBytes()
        }
        serve(57, "someone.else")
        assertEquals(UpdateProblem.BrokeOff, installer.prepare(version(57)) {})
        serve(56)
        assertEquals(UpdateProblem.BrokeOff, installer.prepare(version(57)) {})
        serve(57)
        assertNull(installer.prepare(version(57)) {})
        assertFalse("the disk is still open", File(folder, "disk/File Agent.app").exists())
        assertEquals(52, buildOf(app))
        swap(app, File(folder, "new/File Agent.app"), File(folder, "old.app"))
        assertEquals(57, buildOf(app))
        installer.tidy()
        assertTrue(folder.listFiles().orEmpty().isEmpty())
    }
}
