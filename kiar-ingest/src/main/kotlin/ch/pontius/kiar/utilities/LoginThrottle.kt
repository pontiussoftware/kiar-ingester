package ch.pontius.kiar.utilities

import ch.pontius.kiar.api.model.status.ErrorStatusException
import ch.pontius.kiar.utilities.LoginThrottle.WINDOW
import com.github.benmanes.caffeine.cache.Caffeine
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/**
 * In-memory throttling of login attempts.
 *
 * Attempts are counted within a [WINDOW], per combination of (lower-cased) username and client address, and per
 * client address. Every attempt is counted before the credentials are verified, in a single atomic step, so that
 * requests sent in parallel cannot get past the limit. A successful login clears the counter of its username and
 * address and takes the attempt off the address counter again.
 *
 * The per-user limit is deliberately tied to the client address: a limit per username alone would let anybody lock
 * an account for everybody by sending wrong passwords. The price is that guessing from many addresses is only bound by
 * the per-address limit of each of them.
 *
 * Note: the client address is only meaningful if it is the client's. Behind a reverse proxy, enable
 * [ch.pontius.kiar.config.Config.trustForwardedHeaders]; otherwise all clients share the proxy's address.
 *
 * @author Ralph Gasser
 * @version 2.0.0
 */
object LoginThrottle {

    /** Attempts per username and client address before further attempts are rejected. */
    const val MAX_ATTEMPTS_PER_USER_AND_ADDRESS = 5

    /** Attempts per client address (for any username) before further attempts are rejected. */
    const val MAX_ATTEMPTS_PER_ADDRESS = 100

    /** The window after which attempt counters expire. */
    private val WINDOW: Duration = Duration.ofMinutes(15)

    /** Attempt counters by username and client address. */
    private val byUserAndAddress = Caffeine.newBuilder().expireAfterWrite(WINDOW).maximumSize(100_000).build<String, AtomicInteger>()

    /** Attempt counters by client address. */
    private val byAddress = Caffeine.newBuilder().expireAfterWrite(WINDOW).maximumSize(100_000).build<String, AtomicInteger>()

    /**
     * Counts a login attempt for [username] from [address] and ensures that it is permitted.
     *
     * Must be called before the credentials are verified.
     *
     * @throws ErrorStatusException (429) if either limit has been exceeded.
     */
    fun attempt(username: String, address: String) {
        val forUser = this.byUserAndAddress.get(this.key(username, address)) { AtomicInteger(0) }.incrementAndGet()
        val forAddress = this.byAddress.get(address) { AtomicInteger(0) }.incrementAndGet()
        if (forUser > MAX_ATTEMPTS_PER_USER_AND_ADDRESS || forAddress > MAX_ATTEMPTS_PER_ADDRESS) {
            throw ErrorStatusException(429, "Too many login attempts. Please try again in ${WINDOW.toMinutes()} minutes.")
        }
    }

    /**
     * Records a successful login: clears the counter for [username] and [address] and takes the attempt off the
     * address counter, so that regular logins from a shared address do not add up.
     */
    fun success(username: String, address: String) {
        this.byUserAndAddress.invalidate(this.key(username, address))
        this.byAddress.getIfPresent(address)?.updateAndGet { if (it > 0) it - 1 else 0 }
    }

    private fun key(username: String, address: String): String = "${username.trim().lowercase()}\u0000$address"
}
