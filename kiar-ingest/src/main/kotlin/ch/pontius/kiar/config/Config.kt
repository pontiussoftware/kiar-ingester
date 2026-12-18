package ch.pontius.kiar.config

import ch.pontius.kiar.utilities.serialization.PathSerializer
import kotlinx.serialization.Serializable
import java.nio.file.Path

/**
 * Configuration file for Ingester Pipeline.
 *
 * @author Ralph Gasser
 * @version 1.0.0
 */
@Serializable
data class Config(
    /** Flag indicating whether the CLI should be started. */
    val cli: Boolean = true,

    /** Flag indicating whether the web server should be started. */
    val web: Boolean = true,

    /** The port to start the web server under.*/
    val webPort: Int = 7070,

    /**
     * Number of requests per minute a single client address may send to the public OAI-PMH and SRU endpoints; further
     * requests are answered with HTTP 429 until the minute is over. 0 disables the limit.
     */
    val publicRateLimitPerMinute: Int = 600,

    /** Path to database folder. */
    @Serializable(with = PathSerializer::class)
    val dbPath: Path,

    /** Path to ingest main folder. */
    @Serializable(with = PathSerializer::class)
    val ingestPath: Path,

    /** Path to log file. */
    @Serializable(with = PathSerializer::class)
    val logPath: Path,

    /** Number of day to retain job logs. */
    val jobLogRetentionDays: Int = 30,

    /** Number of input files to retain. */
    val inputRetentionCount: Int = 1,

    /** Maximum size in bytes of a job's input file as uploaded through the dashboard (all chunks together). Defaults to 20 GiB. */
    val maxJobUploadBytes: Long = 20L * 1024 * 1024 * 1024,

    /**
     * Whether the session cookie is marked 'Secure' (only sent over HTTPS). Enable this whenever the dashboard is served
     * over TLS (typically behind a reverse proxy); leave it disabled only for plain-HTTP development setups.
     */
    val secureCookies: Boolean = false,

    /**
     * Whether the client address is taken from the X-Forwarded-* headers. Enable this only when the server is reachable
     * exclusively through a reverse proxy that sets these headers; the address of the last proxy hop is used, since
     * earlier values can be set by the client. When disabled, the address of the TCP connection is used, which behind a
     * proxy is the same for all clients (and makes the login throttle count them as one).
     */
    val trustForwardedHeaders: Boolean = false,

    /**
     * Origins (e.g. "http://localhost:4200") that may call the API cross-origin with credentials. The dashboard is served
     * from the same origin as the API, so this is only needed for development (e.g. the Angular dev server). When empty,
     * CORS is disabled entirely.
     */
    val allowedOrigins: List<String> = emptyList()
)