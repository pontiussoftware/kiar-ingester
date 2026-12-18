package ch.pontius.kiar.ingester.parsing.values.images.providers

import org.eclipse.jetty.client.HttpClient
import org.eclipse.jetty.util.Promise
import org.eclipse.jetty.util.SocketAddressResolver
import org.eclipse.jetty.util.thread.QueuedThreadPool
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException

/**
 * The HTTP clients used to download images.
 *
 * Whether a host may be contacted is decided where its name is resolved: the [publicOnly] client resolves a host
 * through [PublicAddressResolver] and connects to exactly the addresses that resolver returned. There is no second
 * lookup between the check and the connection that could yield a different address.
 *
 * Neither client follows redirects; [URLImageProvider] follows them itself, so that every hop passes the same checks.
 *
 * @author Ralph Gasser
 * @version 1.0.0
 */
internal object ImageHttpClients {

    /** Time to wait for a TCP connection in milliseconds. */
    private const val CONNECT_TIMEOUT_MS = 5_000L

    /** Time a connection may stay idle (no bytes received) in milliseconds before the download is aborted. */
    private const val IDLE_TIMEOUT_MS = 30_000L

    /** Client for untrusted hosts: refuses hosts that resolve to a non-public address. */
    val publicOnly: HttpClient by lazy { newClient("image-http-public", PublicAddressResolver) }

    /** Client for hosts an administrator has vouched for (the mapping's trusted host, or 'allowPrivateHosts'). */
    val unrestricted: HttpClient by lazy { newClient("image-http-trusted", null) }

    private fun newClient(name: String, resolver: SocketAddressResolver?): HttpClient {
        val client = HttpClient()
        client.executor = QueuedThreadPool().apply {
            this.name = name
            this.isDaemon = true
        }
        client.isFollowRedirects = false
        client.connectTimeout = CONNECT_TIMEOUT_MS
        client.idleTimeout = IDLE_TIMEOUT_MS
        if (resolver != null) {
            client.socketAddressResolver = resolver
        }
        client.start()
        return client
    }

    /**
     * A [SocketAddressResolver] that fails for hosts with a non-public address.
     *
     * A host is refused as a whole if any of its addresses is non-public; otherwise a host with a public and a private
     * address could be used to reach the private one.
     */
    object PublicAddressResolver : SocketAddressResolver {
        override fun resolve(host: String, port: Int, promise: Promise<List<InetSocketAddress>>) {
            try {
                val addresses = InetAddress.getAllByName(host)
                if (addresses.isEmpty()) {
                    throw UnknownHostException("Host '$host' could not be resolved.")
                }
                if (addresses.any { it.isNonPublic() }) {
                    throw NonPublicHostException(host)
                }
                promise.succeeded(addresses.map { InetSocketAddress(it, port) })
            } catch (e: Throwable) {
                promise.failed(e)
            }
        }
    }

    /** Thrown when a host is refused because it resolves to a non-public address. */
    class NonPublicHostException(host: String) : UnknownHostException("Host '$host' resolves to a non-public address.")

    /**
     * Returns true if this [InetAddress] is not a public unicast address: loopback, link-local (which includes the cloud
     * metadata address), private, wildcard, multicast, "this network" (0.0.0.0/8), carrier-grade NAT (100.64.0.0/10) or
     * IPv6 unique local (fc00::/7).
     */
    fun InetAddress.isNonPublic(): Boolean {
        if (this.isLoopbackAddress || this.isLinkLocalAddress || this.isSiteLocalAddress || this.isAnyLocalAddress || this.isMulticastAddress) {
            return true
        }
        val bytes = this.address
        return when (bytes.size) {
            4 -> {
                val first = bytes[0].toInt() and 0xFF
                val second = bytes[1].toInt() and 0xFF
                first == 0 || (first == 100 && (second and 0xC0) == 64)
            }
            16 -> (bytes[0].toInt() and 0xFE) == 0xFC
            else -> false
        }
    }
}
