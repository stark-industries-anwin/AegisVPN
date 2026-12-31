package com.aegisvpn.app.vpn

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import com.aegisvpn.app.AegisApp
import com.aegisvpn.app.model.DnsProvider
import com.aegisvpn.app.model.SplitTunnelMode
import com.aegisvpn.app.model.VpnMode
import com.aegisvpn.app.model.VpnStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.SocketFactory

/**
 * Real zero-server Encrypted DNS VPN using Android VpnService + RFC 8484 DNS-over-HTTPS (DoH).
 *
 * Routes only virtual DNS IP 10.111.222.2/32 through the TUN interface so all regular
 * TCP/UDP traffic flows at native speed while every DNS lookup is encrypted over TLS 1.3
 * to Cloudflare, AdGuard, Quad9, or Google DNS.
 */
class DnsVpnService : VpnService() {

    companion object {
        private const val TAG = "AegisDnsVpn"
        const val ACTION_START = "com.aegisvpn.app.DNS_VPN_START"
        const val ACTION_STOP = "com.aegisvpn.app.DNS_VPN_STOP"
        const val EXTRA_PROVIDER_ID = "extra_provider_id"

        private const val TUN_ADDRESS = "10.111.222.1"
        private const val VIRTUAL_DNS = "10.111.222.2"
        private const val TUN_MTU = 1500
        private const val DNS_PORT = 53
        private const val MAX_PACKET_SIZE = 32767
        private const val CACHE_TTL_MS = 45_000L

        val isRunning = AtomicBoolean(false)
        val rxBytes = AtomicLong(0L)
        val txBytes = AtomicLong(0L)
        val dnsQueries = AtomicLong(0L)
        val dnsBlocked = AtomicLong(0L)
    }

    private data class CacheEntry(val payload: ByteArray, val expiresAtMs: Long)

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()
    private val querySemaphore = Semaphore(32)
    private val dnsCache = LruCache<String, CacheEntry>(256)

    private var tunInterface: ParcelFileDescriptor? = null
    private var readerJob: Job? = null
    private var activeProvider: DnsProvider = DnsProvider.CLOUDFLARE
    private var httpClient: OkHttpClient? = null
    private var connectedSinceMs: Long = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel(notifyController = true)
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val providerId = intent?.getStringExtra(EXTRA_PROVIDER_ID)
                val provider = DnsProvider.fromId(providerId)
                startTunnel(provider)
                return START_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onRevoke() {
        stopTunnel(notifyController = true)
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel(notifyController = false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTunnel(provider: DnsProvider) {
        stopTunnelInternal()
        activeProvider = provider
        dnsCache.evictAll()
        rxBytes.set(0L)
        txBytes.set(0L)
        dnsQueries.set(0L)
        dnsBlocked.set(0L)
        connectedSinceMs = System.currentTimeMillis()

        val notification = VpnNotifications.buildNotification(
            context = this,
            title = "ANWIN VPN • Encrypted DNS",
            subtitle = "Connecting to ${provider.displayName}…",
            connectedSinceMs = 0L,
            dnsQueries = 0L
        )
        VpnNotifications.startForegroundCompat(this, notification)

        val app = application as AegisApp
        app.vpnController.onExternalState(
            status = VpnStatus.CONNECTING,
            mode = VpnMode.ENCRYPTED_DNS,
            label = "${provider.displayName} DoH",
            endpoint = provider.hostname,
            connectedSinceMs = connectedSinceMs
        )

        serviceScope.launch {
            try {
                val settings = app.preferences.current()
                val builder = Builder()
                    .setSession("ANWIN VPN (${provider.displayName} DoH)")
                    .setMtu(TUN_MTU)
                    .addAddress(TUN_ADDRESS, 32)
                    .addDnsServer(VIRTUAL_DNS)
                    .addRoute(VIRTUAL_DNS, 32)
                    .setBlocking(true)

                // Apply split tunneling rules
                when (settings.splitTunnelMode) {
                    SplitTunnelMode.OFF -> {
                        runCatching { builder.addDisallowedApplication(packageName) }
                    }
                    SplitTunnelMode.EXCLUDE -> {
                        val excluded = settings.splitTunnelApps + packageName
                        for (pkg in excluded) {
                            runCatching { builder.addDisallowedApplication(pkg) }
                        }
                    }
                    SplitTunnelMode.INCLUDE -> {
                        val included = settings.splitTunnelApps.filter { it != packageName }
                        if (included.isEmpty()) {
                            runCatching { builder.addDisallowedApplication(packageName) }
                        } else {
                            for (pkg in included) {
                                runCatching { builder.addAllowedApplication(pkg) }
                            }
                        }
                    }
                }

                val tun = builder.establish()
                    ?: throw IllegalStateException("Android denied VPN tunnel interface")

                tunInterface = tun
                httpClient = createProtectedDohClient(provider)
                isRunning.set(true)

                // Update foreground notification to Connected
                val manager = getSystemService(android.app.NotificationManager::class.java)
                manager?.notify(
                    VpnNotifications.NOTIFICATION_ID,
                    VpnNotifications.buildNotification(
                        context = this@DnsVpnService,
                        title = "Protected • ${provider.displayName} DoH",
                        subtitle = "Encrypted DNS active",
                        connectedSinceMs = connectedSinceMs,
                        dnsQueries = 0L
                    )
                )

                app.vpnController.onExternalState(
                    status = VpnStatus.CONNECTED,
                    mode = VpnMode.ENCRYPTED_DNS,
                    label = "${provider.displayName} DoH",
                    endpoint = provider.hostname,
                    connectedSinceMs = connectedSinceMs
                )

                startPacketLoop(tun)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start DoH VPN", e)
                isRunning.set(false)
                app.vpnController.onExternalError(
                    mode = VpnMode.ENCRYPTED_DNS,
                    message = e.message ?: "Unable to start Encrypted DNS tunnel"
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startPacketLoop(tun: ParcelFileDescriptor) {
        readerJob = serviceScope.launch(Dispatchers.IO) {
            val input = FileInputStream(tun.fileDescriptor)
            val output = FileOutputStream(tun.fileDescriptor)
            val buffer = ByteArray(MAX_PACKET_SIZE)

            try {
                while (isActive && isRunning.get()) {
                    val length = input.read(buffer)
                    if (length <= 0) continue

                    val packet = buffer.copyOf(length)
                    handlePacket(packet, output)
                }
            } catch (e: Exception) {
                if (isRunning.get()) {
                    Log.w(TAG, "TUN packet loop stopped: ${e.message}")
                }
            }
        }
    }

    private fun handlePacket(packet: ByteArray, output: FileOutputStream) {
        if (packet.size < 28) return
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return

        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || packet.size < ihl + 8) return

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != 17) return // UDP only

        val dstPort = readUInt16(packet, ihl + 2)
        if (dstPort != DNS_PORT) return

        val udpLength = readUInt16(packet, ihl + 4)
        val dnsOffset = ihl + 8
        val dnsLength = udpLength - 8
        if (dnsLength <= 12 || dnsOffset + dnsLength > packet.size) return

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val srcPort = readUInt16(packet, ihl)
        val dnsQuery = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)

        txBytes.addAndGet(packet.size.toLong())
        dnsQueries.incrementAndGet()

        val cacheKey = extractCacheKey(dnsQuery)
        if (cacheKey != null) {
            val cached = dnsCache.get(cacheKey)
            if (cached != null && System.currentTimeMillis() < cached.expiresAtMs) {
                val reply = cached.payload.copyOf()
                // Rewrite 2-byte transaction ID to match incoming query
                reply[0] = dnsQuery[0]
                reply[1] = dnsQuery[1]
                writeUdpResponse(output, dstIp, srcIp, dstPort, srcPort, reply)
                return
            }
        }

        serviceScope.launch(Dispatchers.IO) {
            querySemaphore.withPermit {
                val dnsResponse = resolveOverHttps(dnsQuery) ?: return@withPermit
                if (looksBlockedResponse(dnsResponse)) {
                    dnsBlocked.incrementAndGet()
                }
                if (cacheKey != null && dnsResponse.size > 12) {
                    dnsCache.put(
                        cacheKey,
                        CacheEntry(
                            payload = dnsResponse.copyOf(),
                            expiresAtMs = System.currentTimeMillis() + CACHE_TTL_MS
                        )
                    )
                }
                writeUdpResponse(output, dstIp, srcIp, dstPort, srcPort, dnsResponse)
            }
        }
    }

    private fun resolveOverHttps(query: ByteArray): ByteArray? {
        val client = httpClient ?: return null
        val request = Request.Builder()
            .url(activeProvider.dohUrl)
            .header("Accept", "application/dns-message")
            .post(query.toRequestBody(DOH_MEDIA_TYPE))
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.bytes() else null
            }
        }.onFailure { err ->
            Log.d(TAG, "DoH lookup failed: ${err.message}")
        }.getOrNull()
    }

    private fun writeUdpResponse(
        output: FileOutputStream,
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ) {
        val ipHeaderLen = 20
        val udpLen = 8 + payload.size
        val totalLen = ipHeaderLen + udpLen
        val packet = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(packet)

        // IPv4 Header
        buf.put(0x45.toByte()) // Version 4, IHL 5 (20 bytes)
        buf.put(0x00.toByte()) // DSCP/ECN
        buf.putShort(totalLen.toShort())
        buf.putShort(0.toShort()) // Identification
        buf.putShort(0x4000.toShort()) // Don't Fragment
        buf.put(64.toByte()) // TTL
        buf.put(17.toByte()) // Protocol UDP
        buf.putShort(0.toShort()) // Checksum placeholder
        buf.put(srcIp)
        buf.put(dstIp)

        val ipChecksum = computeIpv4Checksum(packet, ipHeaderLen)
        packet[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        packet[11] = (ipChecksum and 0xFF).toByte()

        // UDP Header
        buf.putShort(srcPort.toShort())
        buf.putShort(dstPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0.toShort()) // Checksum placeholder
        buf.put(payload)

        val udpChecksum = computeUdpChecksum(srcIp, dstIp, packet, ipHeaderLen, udpLen)
        packet[ipHeaderLen + 6] = ((udpChecksum ushr 8) and 0xFF).toByte()
        packet[ipHeaderLen + 7] = (udpChecksum and 0xFF).toByte()

        synchronized(writeLock) {
            runCatching {
                output.write(packet)
                rxBytes.addAndGet(packet.size.toLong())
            }
        }
    }

    private fun createProtectedDohClient(provider: DnsProvider): OkHttpClient {
        val bootstrapAddresses = provider.bootstrapIps.mapNotNull { ip ->
            runCatching { InetAddress.getByName(ip) }.getOrNull()
        }

        // Prevent DNS circular deadlock while preserving full TLS SNI hostname verification
        val bootstrapDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (hostname.equals(provider.hostname, ignoreCase = true) && bootstrapAddresses.isNotEmpty()) {
                    return bootstrapAddresses
                }
                return Dns.SYSTEM.lookup(hostname)
            }
        }

        val protectingFactory = object : SocketFactory() {
            private val delegate = getDefault()

            override fun createSocket(): Socket = delegate.createSocket().also { protect(it) }
            override fun createSocket(host: String?, port: Int): Socket =
                delegate.createSocket(host, port).also { protect(it) }
            override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                delegate.createSocket(host, port, localHost, localPort).also { protect(it) }
            override fun createSocket(host: InetAddress?, port: Int): Socket =
                delegate.createSocket(host, port).also { protect(it) }
            override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                delegate.createSocket(address, port, localAddress, localPort).also { protect(it) }
        }

        return OkHttpClient.Builder()
            .socketFactory(protectingFactory)
            .dns(bootstrapDns)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private fun extractCacheKey(dnsQuery: ByteArray): String? {
        if (dnsQuery.size <= 17) return null
        val qdCount = readUInt16(dnsQuery, 4)
        if (qdCount != 1) return null
        var idx = 12
        val sb = StringBuilder()
        while (idx < dnsQuery.size) {
            val len = dnsQuery[idx].toInt() and 0xFF
            if (len == 0) {
                idx++
                break
            }
            if ((len and 0xC0) != 0) return null
            if (idx + 1 + len > dnsQuery.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(dnsQuery, idx + 1, len, Charsets.US_ASCII).lowercase())
            idx += 1 + len
        }
        if (idx + 4 > dnsQuery.size) return null
        val qType = readUInt16(dnsQuery, idx)
        val qClass = readUInt16(dnsQuery, idx + 2)
        return "$sb|$qType|$qClass"
    }

    /**
     * Best-effort detection for ad-blocking resolvers (AdGuard/Quad9) that respond with
     * sinkhole 0.0.0.0 or NXDOMAIN on blocked domains.
     */
    private fun looksBlockedResponse(dnsResponse: ByteArray): Boolean {
        if (dnsResponse.size < 16) return false
        val rcode = dnsResponse[3].toInt() and 0x0F
        if (rcode == 3 && activeProvider.blocksTrackers) return false // Normal NXDOMAIN shouldn't overcount
        val anCount = readUInt16(dnsResponse, 6)
        if (anCount >= 1 && dnsResponse.size >= 4) {
            // Check trailing 4 bytes for IPv4 0.0.0.0 sinkhole
            val n = dnsResponse.size
            if (dnsResponse[n - 4] == 0.toByte() &&
                dnsResponse[n - 3] == 0.toByte() &&
                dnsResponse[n - 2] == 0.toByte() &&
                dnsResponse[n - 1] == 0.toByte()
            ) {
                return true
            }
        }
        return false
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun computeIpv4Checksum(header: ByteArray, length: Int): Int {
        var sum = 0
        var i = 0
        while (i < length) {
            val high = header[i].toInt() and 0xFF
            val low = if (i + 1 < length) header[i + 1].toInt() and 0xFF else 0
            sum += (high shl 8) or low
            i += 2
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv() and 0xFFFF
    }

    private fun computeUdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        packet: ByteArray,
        udpOffset: Int,
        udpLen: Int
    ): Int {
        var sum = 0
        // Pseudo-header: srcIp, dstIp, zero, protocol(17), udpLen
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += 17
        sum += udpLen

        var i = 0
        while (i < udpLen) {
            val high = packet[udpOffset + i].toInt() and 0xFF
            val low = if (i + 1 < udpLen) packet[udpOffset + i + 1].toInt() and 0xFF else 0
            sum += (high shl 8) or low
            i += 2
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val result = sum.inv() and 0xFFFF
        return if (result == 0) 0xFFFF else result
    }

    private fun stopTunnelInternal() {
        isRunning.set(false)
        readerJob?.cancel()
        readerJob = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        httpClient?.dispatcher?.executorService?.shutdown()
        httpClient?.connectionPool?.evictAll()
        httpClient = null
    }

    private fun stopTunnel(notifyController: Boolean) {
        stopTunnelInternal()
        if (notifyController) {
            (application as AegisApp).vpnController.onExternalDisconnected(VpnMode.ENCRYPTED_DNS)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private val DOH_MEDIA_TYPE = "application/dns-message".toMediaType()
}
