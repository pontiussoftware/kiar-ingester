package ch.pontius.kiar.utilities

import com.github.benmanes.caffeine.cache.Caffeine
import io.ktor.server.sessions.*
import java.time.Duration

/**
 * An in-memory [SessionStorage] backed by a Caffeine cache that expires sessions after a period of inactivity.
 *
 * This reproduces the behaviour of a servlet container's in-memory session store (idle timeout, sessions are lost on restart).
 *
 * @author Ralph Gasser
 * @version 1.1.0
 */
class CaffeineSessionStorage(idleTimeout: Duration = Duration.ofMinutes(30)) : SessionStorage {

    /** The cache holding the serialized session data. */
    private val sessions = Caffeine.newBuilder().expireAfterAccess(idleTimeout).maximumSize(10_000).build<String, String>()

    override suspend fun write(id: String, value: String) {
        this.sessions.put(id, value)
    }

    override suspend fun read(id: String): String = this.sessions.getIfPresent(id) ?: throw NoSuchElementException("Session $id not found.")

    override suspend fun invalidate(id: String) {
        this.sessions.invalidate(id)
    }

    /**
     * Invalidates all sessions whose serialized data matches the [predicate], except the one with the ID [except].
     *
     * @param except The ID of a session to keep, if any.
     * @param predicate Decides, based on the serialized session data, whether a session is invalidated.
     * @return The number of sessions that were invalidated.
     */
    fun invalidateWhere(except: String?, predicate: (String) -> Boolean): Int {
        val ids = this.sessions.asMap().entries.filter { it.key != except && predicate(it.value) }.map { it.key }
        this.sessions.invalidateAll(ids)
        return ids.size
    }
}
