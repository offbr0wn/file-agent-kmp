package dev.fileagent.app.nas

import dev.fileagent.app.FoundNas
import dev.fileagent.app.NasScanner
import dev.fileagent.app.ShareLookup
import dev.fileagent.app.nasReachable
import dev.fileagent.app.nbstat
import kotlinx.coroutines.flow.StateFlow

/** NAS drives on the Wi-Fi. Blocking calls must run off the main thread. */
interface NasRepository {
    val found: StateFlow<List<FoundNas>>
    val scanning: StateFlow<Boolean>

    fun startScan()

    fun stopScan()

    /** Signs in and lists the shares. Sign-in problems come back as a short error. */
    suspend fun listShares(host: String, user: String, password: String): ShareLookup

    /** Blocking: whether the NAS answers right now. */
    fun reachable(host: String): Boolean

    /** Blocking: the NAS's own name, if it says. */
    fun nameOf(host: String): String?
}

class LanNasRepository(private val scanner: NasScanner) : NasRepository {
    override val found = scanner.found
    override val scanning = scanner.scanning

    override fun startScan() = scanner.start()

    override fun stopScan() = scanner.stop()

    override suspend fun listShares(host: String, user: String, password: String) = NasScanner.listShares(host, user, password)

    override fun reachable(host: String) = nasReachable(host)

    override fun nameOf(host: String) = nbstat(host)
}
