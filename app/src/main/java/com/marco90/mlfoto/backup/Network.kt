package com.marco90.mlfoto.backup

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** true se c'è un Wi-Fi (o un cavo) senza limiti, anche con la VPN di Tailscale sopra. */
fun unmetered(ctx: Context): Boolean {
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    @Suppress("DEPRECATION")
    return cm.allNetworks.any { n ->
        val c = cm.getNetworkCapabilities(n) ?: return@any false
        !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}

/** Tailscale: la VPN per raggiungere il server anche fuori casa. */
object Tailscale {
    private const val PACKAGE = "com.tailscale.ipn"

    fun isTailscaleIp(ip: String): Boolean {
        val p = ip.split('.').mapNotNull { it.toIntOrNull() }
        return p.size == 4 && p[0] == 100 && p[1] in 64..127
    }

    private fun active(): Boolean = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && it.name.startsWith("tun") }
            .flatMap { it.inetAddresses.toList() }
            .any { it is Inet4Address && isTailscaleIp(it.hostAddress.orEmpty()) }
    } catch (_: Exception) {
        false
    }

    /** Chiede a Tailscale di collegarsi e aspetta al massimo 8 secondi. */
    fun connectAndWait(ctx: Context) {
        if (active() || ctx.packageManager.getLaunchIntentForPackage(PACKAGE) == null) return
        try {
            ctx.sendBroadcast(Intent("$PACKAGE.CONNECT_VPN").setClassName(PACKAGE, "$PACKAGE.IPNReceiver"))
        } catch (_: Exception) {
            return
        }
        repeat(16) {
            if (active()) return
            Thread.sleep(500)
        }
    }
}

/**
 * Ritrova il server MLFileManager quando il suo indirizzo è cambiato: prima in rete locale (mDNS),
 * poi oltre il modem (telefono in tethering USB su un router). Bloccante.
 */
object Finder {
    /** Un server trovato in rete. */
    data class Found(val name: String, val host: String, val port: Int) {
        val viaTailscale get() = Tailscale.isTailscaleIp(host)
    }

    /** Cerca tutti i server MLFileManager con l'Accesso da rete acceso; [onFound] arriva man mano. Bloccante. */
    fun search(ctx: Context, port: Int, known: List<Pair<String, String>> = emptyList(), onFound: (Found) -> Unit) {
        val own = ownAddresses()
        val report = { f: Found -> if (f.host !in own) onFound(f) }
        // Con Tailscale gli annunci non passano: si provano gli indirizzi già conosciuti
        known.forEach { (name, ip) -> probe(ip, port, name)?.let(report) }
        nearby(ctx, report)
        // Oltre il modem non arriva l'annuncio: si prova indirizzo per indirizzo
        val external = routerExternalIp(ctx) ?: return
        val prefix = external.substringBeforeLast('.')
        val pool = Executors.newFixedThreadPool(48)
        try {
            pool.invokeAll((1..254).map { "$prefix.$it" }.filter { it != external }.map { ip ->
                Callable { greeting(ip, port)?.let { report(Found(it.ifEmpty { ip }, ip, port)) } }
            })
        } finally {
            pool.shutdownNow()
        }
    }

    /** C'è un server MLFileManager a questo indirizzo? (Attesa più lunga, per Tailscale.) */
    fun probe(ip: String, port: Int, fallback: String = ""): Found? =
        greeting(ip, port, 3000)?.let { Found(it.ifEmpty { fallback.ifEmpty { ip } }, ip, port) }

    private fun ownAddresses(): Set<String> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .flatMap { it.inetAddresses.toList() }.mapNotNull { it.hostAddress }.toSet()
    } catch (_: Exception) {
        emptySet()
    }

    /** Ascolta gli annunci per qualche secondo, poi chiede l'indirizzo di ognuno (uno alla volta). */
    private fun nearby(ctx: Context, onFound: (Found) -> Unit) {
        val nsd = ctx.getSystemService(NsdManager::class.java) ?: return
        val services = java.util.concurrent.LinkedBlockingQueue<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) {}
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
            override fun onServiceLost(s: NsdServiceInfo) {}
            override fun onServiceFound(s: NsdServiceInfo) {
                services.add(s)
            }
        }
        try {
            nsd.discoverServices("_mlfilemanager._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
            return
        }
        try {
            val end = System.currentTimeMillis() + 5000
            while (true) {
                val left = end - System.currentTimeMillis()
                if (left <= 0) break
                val service = services.poll(left, TimeUnit.MILLISECONDS) ?: break
                val done = CountDownLatch(1)
                @Suppress("DEPRECATION")
                nsd.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, code: Int) = done.countDown()
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        hostOf(info)?.let { onFound(Found(info.serviceName, it, info.port)) }
                        done.countDown()
                    }
                })
                done.await(3, TimeUnit.SECONDS)
            }
        } catch (_: Exception) {
        } finally {
            try { nsd.stopServiceDiscovery(listener) } catch (_: Exception) { }
        }
    }

    fun find(ctx: Context, name: String, port: Int): String? = mdns(ctx, name) ?: behindModem(ctx, name, port)

    private fun mdns(ctx: Context, name: String): String? {
        val nsd = ctx.getSystemService(NsdManager::class.java) ?: return null
        var host: String? = null
        val done = CountDownLatch(1)
        var resolving = false
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) = done.countDown()
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
            override fun onServiceLost(s: NsdServiceInfo) {}
            override fun onServiceFound(s: NsdServiceInfo) {
                if (s.serviceName != name || resolving) return
                resolving = true
                @Suppress("DEPRECATION")
                nsd.resolveService(s, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, code: Int) = done.countDown()
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        host = hostOf(info)
                        done.countDown()
                    }
                })
            }
        }
        return try {
            nsd.discoverServices("_mlfilemanager._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
            done.await(6, TimeUnit.SECONDS)
            try { nsd.stopServiceDiscovery(listener) } catch (_: Exception) { }
            host
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun hostOf(info: NsdServiceInfo): String? {
        if (Build.VERSION.SDK_INT >= 34) {
            info.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress?.let { return it }
        }
        return info.host?.hostAddress
    }

    /** Chiede al router (UPnP) il suo indirizzo esterno e cerca il server in quella rete. */
    private fun behindModem(ctx: Context, name: String, port: Int): String? {
        val external = routerExternalIp(ctx) ?: return null
        val prefix = external.substringBeforeLast('.')
        val pool = Executors.newFixedThreadPool(48)
        return try {
            pool.invokeAll((1..254).map { "$prefix.$it" }.filter { it != external }.map { ip ->
                Callable { if (greeting(ip, port) == name) ip else null }
            }).firstNotNullOfOrNull { try { it.get() } catch (_: Exception) { null } }
        } finally {
            pool.shutdownNow()
        }
    }

    /** Nome del telefono nel saluto di un server MLFileManager. */
    private fun greeting(ip: String, port: Int, wait: Int = 700): String? = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(ip, port), wait)
            s.soTimeout = maxOf(1500, wait)
            val hello = s.getInputStream().bufferedReader().readLine().orEmpty()
            if (hello.startsWith("220 MLFileManager")) hello.substringAfter('|', "").trim() else null
        }
    } catch (_: Exception) {
        null
    }

    private fun routerExternalIp(ctx: Context): String? = try {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val gateway = (listOfNotNull(cm.activeNetwork) + cm.allNetworks)
            .filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == false }
            .firstNotNullOfOrNull { n ->
                cm.getLinkProperties(n)?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
            }
        if (gateway == null) null else Socket().use { s ->
            s.connect(InetSocketAddress(gateway, 49000), 1500)
            s.soTimeout = 2500
            val body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
                "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>" +
                "<u:GetExternalIPAddress xmlns:u=\"urn:schemas-upnp-org:service:WANIPConnection:1\"/></s:Body></s:Envelope>"
            val request = "POST /igdupnp/control/WANIPConn1 HTTP/1.1\r\nHost: $gateway:49000\r\n" +
                "Content-Type: text/xml; charset=\"utf-8\"\r\n" +
                "SOAPAction: \"urn:schemas-upnp-org:service:WANIPConnection:1#GetExternalIPAddress\"\r\n" +
                "Content-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
            s.getOutputStream().write(request.toByteArray())
            s.getOutputStream().flush()
            val reply = StringBuilder()
            val reader = s.getInputStream().bufferedReader()
            val buf = CharArray(1024)
            while (reply.length < 16_000 && "</NewExternalIPAddress>" !in reply) {
                val n = reader.read(buf)
                if (n < 0) break
                reply.appendRange(buf, 0, n)
            }
            Regex("<NewExternalIPAddress>([0-9.]+)</NewExternalIPAddress>").find(reply)?.groupValues?.get(1)
                ?.takeIf { InetAddress.getByName(it).isSiteLocalAddress }
        }
    } catch (_: Exception) {
        null
    }
}
