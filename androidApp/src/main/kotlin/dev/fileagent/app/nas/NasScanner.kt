package dev.fileagent.app.nas

import android.content.Context
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMBApiException
import com.rapid7.client.dcerpc.mssrvs.ServerService
import com.rapid7.client.dcerpc.transport.SMBTransportFactories
import dev.fileagent.fs.Smb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.CoroutineContext

/** A file-sharing device found on the Wi-Fi. */
data class FoundNas(val name: String, val host: String)

/** What signing in to a NAS gave back: its shares, or a short reason it failed. */
data class ShareLookup(val shares: List<String>, val error: String? = null, val serverName: String? = null)

/**
 * Finds NAS drives on the local network, the way File Manager+ does:
 * listens for SMB services (mDNS `_smb._tcp`), and also probes the
 * common NetBIOS/SMB port across the phone's subnet as a fallback.
 */
class NasScanner internal constructor(
    private val context: Context,
    private val scanContext: CoroutineContext,
    private val ownAddress: () -> String?,
) {
    constructor(context: Context) : this(context, Dispatchers.IO, { wifiAddress(context) })

    private val _found = MutableStateFlow<List<FoundNas>>(emptyList())
    val found: StateFlow<List<FoundNas>> = _found
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    private var scope: CoroutineScope? = null
    private var listener: NsdManager.DiscoveryListener? = null
    private val resolving = kotlinx.coroutines.sync.Mutex()

    /**
     * Searches once, for up to 12 seconds. Drives are listed as soon as they answer; the search
     * ends early (after about 3 seconds) only once a NAS has announced itself. Starting again
     * after that searches afresh.
     */
    fun start() {
        if (_scanning.value) return
        stop()
        val s = CoroutineScope(SupervisorJob() + scanContext).also { scope = it }
        startedAt = System.currentTimeMillis()
        _found.value = emptyList()
        announced.clear()
        probed.clear()
        showProbed = false
        router = gateway()
        _scanning.value = true
        startNsd(s)
        val probe = s.launch { probeSubnet(s) }
        // Give announcements a moment before falling back to the port scan.
        s.launch {
            delay(SHOW_PROBED_MS)
            showProbed = true
            publish()
        }
        s.launch {
            // Finish early only once a NAS has announced itself. A port-scan answer may be a PC
            // or a TV, and stopping on that cut off the NAS's own announcement,
            // which can take several seconds to arrive and resolve.
            withTimeoutOrNull(MAX_SCAN_MS) {
                probe.join()
                delay((MIN_SCAN_MS - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0))
                while (announced.isEmpty()) delay(250)
            }
            _scanning.value = false
            // Listening on after that only keeps the Wi-Fi radio awake, even with the app in the
            // background, so stop once the scan is over.
            stopNsd()
        }
    }

    fun stop() {
        stopNsd()
        scope?.cancel()
        scope = null
        _scanning.value = false
    }

    private fun stopNsd() {
        runCatching { listener?.let { nsd()?.stopServiceDiscovery(it) } }
        listener = null
    }

    private fun nsd() = context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    // Drives that announce themselves as file servers (mDNS), and hosts that only have the SMB port open.
    private val announced = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val probed = java.util.concurrent.ConcurrentHashMap<String, String>()

    @Volatile private var router: String? = null

    @Volatile private var showProbed = false

    @Volatile private var startedAt = 0L

    /**
     * NAS boxes (Synology, UGREEN, QNAP, TrueNAS...) announce themselves on the Wi-Fi, so when any
     * do, only those are shown. PCs and the router also share files, so the plain port scan is
     * only a fallback, and the router is never shown.
     */
    private fun publish() {
        val pick = if (announced.isNotEmpty()) {
            announced
        } else if (showProbed) {
            probed
        } else {
            emptyMap()
        }
        _found.value = pick.filterKeys { it != router }.map { (host, name) -> FoundNas(name, host) }.sortedBy { it.name.lowercase() }
    }

    private fun add(name: String, host: String) {
        announced[host] = name
        publish()
    }

    private fun startNsd(s: CoroutineScope) {
        val manager = nsd() ?: return
        val l = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                // Before Android 14 the phone resolves one service at a time and fails any other
                // with FAILURE_ALREADY_ACTIVE, so with two drives on the Wi-Fi only one showed up.
                s.launch { resolving.withLock { resolve(manager, serviceInfo) } }
            }
        }
        listener = l
        runCatching { manager.discoverServices("_smb._tcp.", NsdManager.PROTOCOL_DNS_SD, l) }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(manager: NsdManager, info: NsdServiceInfo) {
        val host = withTimeoutOrNull(RESOLVE_MS) {
            kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
                manager.resolveService(
                    info,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            if (cont.isActive) cont.resume(null) {}
                        }
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            if (cont.isActive) cont.resume(ipv4Of(serviceInfo)) {}
                        }
                    },
                )
            }
        } ?: return
        add(info.serviceName, host)
    }

    /** The IPv4 address of a found service. IPv6 link-local addresses do not work for SMB here. */
    @Suppress("DEPRECATION")
    private fun ipv4Of(info: NsdServiceInfo): String? {
        val all = if (android.os.Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
        return all.firstOrNull { it is java.net.Inet4Address }?.hostAddress
    }

    /**
     * Checks every address on the phone's /24 for an open SMB port: 250 ms each, in parallel. If
     * nothing answers that quickly (a busy Wi-Fi, or a NAS waking its disks), checks again with
     * more patience. Names are looked up after.
     */
    private suspend fun probeSubnet(scan: CoroutineScope) {
        val mine = ownAddress() ?: return
        probePass(scan, mine, 250)
        if (probed.isEmpty() && announced.isEmpty()) probePass(scan, mine, 900)
    }

    private suspend fun probePass(scan: CoroutineScope, mine: String, timeoutMs: Int) {
        val prefix = mine.substringBeforeLast('.')
        // The probes are children of this scan, so stop() cancels them. Reading the `scope` field
        // here instead crashed the app when the scan was stopped (leaving the Files home, e.g. via
        // "Tidy this folder") while the phone's address was still being looked up.
        coroutineScope {
            for (n in 1..254) {
                val ip = "$prefix.$n"
                launch {
                    if (ip == mine || ip == router || probed.containsKey(ip)) return@launch
                    val open = runCatching {
                        Socket().use {
                            it.connect(InetSocketAddress(ip, 445), timeoutMs)
                            true
                        }
                    }.getOrDefault(false)
                    if (open) {
                        // List it straight away by address, then swap in its name. Looking the name
                        // up first held every drive back by up to several seconds.
                        probed[ip] = ip
                        publish()
                        scan.launch {
                            netbiosName(ip)?.let {
                                probed[ip] = it
                                publish()
                            }
                        }
                    }
                }
            }
        }
    }

    /** The device's own name (NetBIOS, like SHASHANK-NAS); falls back to reverse DNS. */
    private fun netbiosName(ip: String): String? = nbstat(ip) ?: runCatching {
        InetAddress.getByName(ip).canonicalHostName.takeIf { it != ip }?.substringBefore('.')
    }.getOrNull()

    /** The router's address, so it can be left out. */
    private fun gateway(): String? = runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        cm.getLinkProperties(cm.activeNetwork)?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is java.net.Inet4Address }?.gateway?.hostAddress
    }.getOrNull()

    companion object {
        private const val SHOW_PROBED_MS = 1_500L
        private const val MIN_SCAN_MS = 3_000L
        private const val MAX_SCAN_MS = 12_000L
        private const val RESOLVE_MS = 5_000L

        /**
         * Signs in to a NAS and lists its shares.
         * Sign-in errors come back as a short reason. If sign-in works but the NAS
         * will not list shares, the list is empty with no error, so the user can type one.
         */
        suspend fun listShares(host: String, user: String, password: String): ShareLookup = withContext(Dispatchers.IO) {
            try {
                Smb.client().connect(host.trim()).use { conn ->
                    val session = conn.authenticate(Smb.auth(user, password))
                    Smb.markUp(host.trim())
                    val shares = runCatching {
                        val transport = SMBTransportFactories.SRVSVC.getTransport(session)
                        ServerService(transport).shares0
                            .map { it.netName }
                            .filter { !it.endsWith("$") }
                            .sorted()
                    }.getOrDefault(emptyList())
                    ShareLookup(shares, serverName = serverNameOf(conn) ?: nbstat(host.trim()))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                ShareLookup(emptyList(), reason(e))
            }
        }

        private fun reason(e: Throwable): String {
            var t: Throwable? = e
            while (t != null) {
                when (t) {
                    is SMBApiException -> return when (t.status) {
                        NtStatus.STATUS_LOGON_FAILURE -> "Wrong username or password"
                        NtStatus.STATUS_ACCOUNT_DISABLED -> "This account can't sign in"
                        NtStatus.STATUS_ACCESS_DENIED -> "The NAS said no access"
                        NtStatus.STATUS_PASSWORD_EXPIRED -> "Password has expired"
                        else -> "NAS error: ${t.status}"
                    }
                    is java.net.UnknownHostException -> return "Can't find that address"
                    is java.net.ConnectException, is java.net.NoRouteToHostException -> return "Can't reach the NAS. Same Wi-Fi?"
                    is java.net.SocketTimeoutException -> return "The NAS took too long to answer"
                }
                t = t.cause
            }
            val msg = e.message.orEmpty()
            return when {
                "SMB1" in msg || "dialect" in msg.lowercase() -> "Turn on SMB 2 or 3 on the NAS"
                msg.isNotBlank() -> "Couldn't sign in: ${msg.take(80)}"
                else -> "Couldn't sign in"
            }
        }
    }
}

/** NetBIOS "node status" query on UDP 137: the same way Windows and file apps learn a device's name. */
internal fun nbstat(ip: String): String? = runCatching {
    val q = java.io.ByteArrayOutputStream().apply {
        write(byteArrayOf(0x13, 0x37, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        write(0x20)
        // "*" padded to 16 bytes, each half-byte written as 'A' + value.
        val nm = ByteArray(16).also { it[0] = '*'.code.toByte() }
        nm.forEach { b ->
            val v = b.toInt() and 0xff
            write('A'.code + (v shr 4))
            write('A'.code + (v and 0xf))
        }
        write(0)
        write(byteArrayOf(0, 0x21, 0, 1))
    }.toByteArray()
    java.net.DatagramSocket().use { sock ->
        sock.soTimeout = 700
        sock.send(java.net.DatagramPacket(q, q.size, InetAddress.getByName(ip), 137))
        val buf = ByteArray(1024)
        val pkt = java.net.DatagramPacket(buf, buf.size)
        sock.receive(pkt)
        val count = buf[56].toInt() and 0xff
        (0 until count).map { 57 + it * 18 }.firstNotNullOfOrNull { off ->
            if (off + 18 > pkt.length) return@firstNotNullOfOrNull null
            val suffix = buf[off + 15].toInt() and 0xff
            val group = (buf[off + 16].toInt() and 0x80) != 0
            if (suffix == 0 && !group) String(buf, off, 15, Charsets.US_ASCII).trim() else null
        }?.takeIf { it.isNotBlank() }
    }
}.getOrNull()

/** True when something answers on the file-sharing port: the NAS is on and on this network. */
internal fun nasReachable(host: String): Boolean = runCatching {
    Socket().use {
        it.connect(InetSocketAddress(host, 445), 700)
        true
    }
}.getOrDefault(false)

/** The name the NAS gives itself during sign-in, read loosely so library changes can't break the build. */
private fun serverNameOf(conn: Any): String? = runCatching {
    val ctx = conn.javaClass.methods.firstOrNull { it.name == "getConnectionContext" || it.name == "getConnectionInfo" }
        ?.invoke(conn) ?: return null
    (ctx.javaClass.methods.firstOrNull { it.name == "getNetBiosName" }?.invoke(ctx) as? String)?.takeIf { it.isNotBlank() }
}.getOrNull()

/**
 * The phone's own address on the Wi-Fi. Asks for the Wi-Fi (or Ethernet) network itself first:
 * the first private address on any interface can belong to a VPN or hotspot, and then the wrong
 * network was searched.
 */
private fun wifiAddress(context: Context): String? = lanAddress(context) ?: anyLocalAddress()

private fun lanAddress(context: Context): String? = runCatching {
    val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
    @Suppress("DEPRECATION")
    cm.allNetworks.asSequence()
        .filter { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@filter false
            val lan = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            lan && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
        .flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty().asSequence() }
        .map { it.address }
        .firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }
        ?.hostAddress
}.getOrNull()

private fun anyLocalAddress(): String? = runCatching {
    java.net.NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }
        ?.hostAddress
}.getOrNull()
