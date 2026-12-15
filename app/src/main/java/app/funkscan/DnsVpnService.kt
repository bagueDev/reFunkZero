package app.funkscan

import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * Lokaler DNS-Log: Ein VPN, das nur die Adresse des (virtuellen) DNS-Servers durch die App leitet. Jede Namensanfrage wird
 * protokolliert, gesperrte Namen bekommen "gibt es nicht", alles andere geht unverändert an den DNS-Server des Netzes.
 * Der übrige Datenverkehr läuft am VPN vorbei. Es verlässt nichts das Handy außer den normalen DNS-Anfragen.
 */
class DnsVpnService : VpnService() {
    companion object {
        const val VIRTUAL_DNS = "10.111.34.2"
        @Volatile var instance: DnsVpnService? = null
        @Volatile var lastError: String? = null
        val running get() = instance != null
        fun stop() { instance?.shutdown() }
    }

    private var tun: ParcelFileDescriptor? = null
    private var reader: Thread? = null
    private val pool = Executors.newFixedThreadPool(6) { r -> Thread(r).apply { isDaemon = true } }
    private val virtualIp = byteArrayOf(10, 111, 34, 2)
    @Volatile private var upstream: InetAddress? = null
    @Volatile private var upstreamAt = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (instance == null) start()
        return START_NOT_STICKY
    }

    private fun start() {
        Blocklist.init(this)
        lastError = null
        if (findUpstream() == null) { lastError = "Kein DNS-Server im Netz gefunden"; stopSelf(); return }
        val fd = try {
            Builder().setSession("reFunkZero DNS-Log").setMtu(1500)
                .addAddress("10.111.34.1", 32)
                .addDnsServer(VIRTUAL_DNS)
                .addRoute(VIRTUAL_DNS, 32)
                .establish()
        } catch (e: Exception) { lastError = "VPN nicht möglich: ${e.message}"; null }
        if (fd == null) { if (lastError == null) lastError = "VPN-Erlaubnis fehlt"; stopSelf(); return }
        tun = fd
        instance = this
        reader = Thread({ loop(fd) }, "dns-vpn").apply { isDaemon = true; start() }
    }

    private fun loop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)
        try {
            while (!Thread.currentThread().isInterrupted) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                val pkt = DnsPacket.parseIpUdp(buf.copyOf(n)) ?: continue
                if (pkt.dstPort != 53 || !pkt.dst.contentEquals(virtualIp)) continue
                val q = DnsPacket.parseQuestion(pkt.payload) ?: continue
                if (Blocklist.blocks(q.name)) {
                    DnsPacket.nxdomain(pkt.payload)?.let { reply(output, pkt, it) }
                    DnsLog.add(DnsObs(System.currentTimeMillis(), q.name, q.type, true, 3, emptyList()))
                } else {
                    pool.execute { forward(output, pkt, q) }
                }
            }
        } catch (_: Exception) {
            // Tunnel geschlossen
        } finally {
            shutdown()
        }
    }

    private fun reply(out: FileOutputStream, req: DnsPacket.IpUdp, payload: ByteArray) {
        val p = DnsPacket.wrapIpUdp(virtualIp, req.src, 53, req.srcPort, payload)
        synchronized(out) { try { out.write(p) } catch (_: Exception) {} }
    }

    private fun forward(out: FileOutputStream, req: DnsPacket.IpUdp, q: DnsPacket.Question) {
        val now = System.currentTimeMillis()
        val up = findUpstream()
        if (up == null) { DnsLog.add(DnsObs(now, q.name, q.type, false, -1, emptyList())); return }
        try {
            DatagramSocket().use { s ->
                protect(s) // diese Anfrage darf nicht wieder durch den Tunnel laufen
                s.soTimeout = 3000
                s.connect(InetSocketAddress(up, 53))
                s.send(DatagramPacket(req.payload, req.payload.size))
                val rb = ByteArray(4096)
                val dp = DatagramPacket(rb, rb.size)
                s.receive(dp)
                val resp = rb.copyOf(dp.length)
                val a = DnsPacket.parseResponse(resp)
                DnsLog.add(DnsObs(now, q.name, q.type, false, a?.rcode ?: -1, a?.ips ?: emptyList(), a?.names ?: emptyList()))
                reply(out, req, resp)
            }
        } catch (_: Exception) {
            DnsLog.add(DnsObs(now, q.name, q.type, false, -1, emptyList())) // keine Antwort vom DNS-Server
        }
    }

    /** DNS-Server des echten Netzes (WLAN zuerst), nicht der des VPN. */
    private fun findUpstream(): InetAddress? {
        val t = System.currentTimeMillis()
        upstream?.let { if (t - upstreamAt < 5000) return it }
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val found = try {
            cm.allNetworks.mapNotNull { n ->
                val caps = cm.getNetworkCapabilities(n) ?: return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return@mapNotNull null
                val dns = cm.getLinkProperties(n)?.dnsServers?.firstOrNull { it is Inet4Address } ?: return@mapNotNull null
                (if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) 0 else 1) to dns
            }.minByOrNull { it.first }?.second
        } catch (_: Exception) { null }
        if (found != null) { upstream = found; upstreamAt = t }
        return found ?: upstream
    }

    fun shutdown() {
        if (instance === this) instance = null
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        reader?.interrupt()
        pool.shutdownNow()
        stopSelf()
    }

    override fun onRevoke() { shutdown() }   // Nutzer hat das VPN in den Android-Einstellungen beendet
    override fun onDestroy() { shutdown(); super.onDestroy() }
}
