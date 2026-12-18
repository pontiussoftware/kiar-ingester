package ch.pontius.kiar.ingester.parsing.values.images.providers

import ch.pontius.kiar.api.model.job.JobLog
import ch.pontius.kiar.api.model.job.JobLogContext
import ch.pontius.kiar.api.model.job.JobLogLevel
import ch.pontius.kiar.ingester.media.MediaProvider
import ch.pontius.kiar.ingester.processors.ProcessingContext
import ch.pontius.kiar.utilities.SafeImageLoader
import com.sksamuel.scrimage.ImmutableImage
import org.eclipse.jetty.client.InputStreamResponseListener
import org.eclipse.jetty.http.HttpHeader
import java.net.URL
import java.util.*
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * A [MediaProvider.Image] that downloads an image from a [URL].
 *
 * URLs typically originate from the records being ingested, i.e., they are untrusted. This provider therefore only
 * fetches `http(s)` resources, only sends credentials to the [trustedHost] configured in the mapping, refuses to follow
 * redirects to a different host, and (unless [allowPrivateHosts] is set) refuses hosts that resolve to loopback,
 * link-local or private addresses, so that the ingest cannot be used to probe the server's internal network.
 *
 * That last check is made by the HTTP client while it resolves the host, and the connection goes to the addresses
 * that were checked (see [ImageHttpClients]).
 *
 * @author Ralph Gasser
 * @version 2.0.0
 */
class URLImageProvider(
    private val uuid: String?,
    private val url: URL,
    private val context: ProcessingContext,
    private val username: String? = null,
    private val password: String? = null,
    private val trustedHost: String? = null,
    private val allowPrivateHosts: Boolean = false
): MediaProvider.Image {

    companion object {
        /** Maximum number of redirects followed. */
        private const val MAX_REDIRECTS = 3

        /** Maximum size of an image download in bytes (when the server announces a Content-Length). */
        private const val MAX_CONTENT_LENGTH = 100L * 1024 * 1024

        /** Time to wait for the response headers in seconds. */
        private const val RESPONSE_TIMEOUT_SECONDS = 35L
    }

    override fun open(): ImmutableImage? = try {
        var current = this.url
        var image: ImmutableImage? = null
        var redirects = 0
        while (image == null) {
            /* Validate URL before connecting. */
            val rejection = this.validate(current)
            if (rejection != null) {
                this.warn("Refused to download image from '$current': $rejection")
                break
            }

            /* Hosts an administrator vouched for are not restricted; all others must resolve to public addresses, which the client checks when it resolves them. */
            val trusted = this.isTrusted(current)
            val client = if (trusted || this.allowPrivateHosts) ImageHttpClients.unrestricted else ImageHttpClients.publicOnly
            val request = client.newRequest(current.toURI())
            if (this.username != null && this.password != null && trusted) {
                /* Credentials are only ever sent to the trusted host. */
                val credentials = Base64.getEncoder().encodeToString("${this.username}:${this.password}".toByteArray())
                request.headers { it.put(HttpHeader.AUTHORIZATION, "Basic $credentials") }
            }

            val listener = InputStreamResponseListener()
            request.send(listener)
            try {
                val response = try {
                    listener.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                } catch (e: ExecutionException) {
                    if (e.cause is ImageHttpClients.NonPublicHostException) {
                        this.warn("Refused to download image from '$current': host resolves to a non-public address.")
                        break
                    }
                    throw e.cause ?: e
                }
                val status = response.status
                when {
                    status == 200 -> {
                        val contentLength = response.headers.getLongField(HttpHeader.CONTENT_LENGTH)
                        if (contentLength > MAX_CONTENT_LENGTH) {
                            this.warn("Refused to download image from '$current': content length $contentLength exceeds limit of $MAX_CONTENT_LENGTH bytes.")
                            break
                        }
                        image = SafeImageLoader.load(listener.inputStream)
                    }
                    status in 300..399 -> {
                        val location = response.headers.get(HttpHeader.LOCATION)
                        if (location == null || ++redirects > MAX_REDIRECTS) {
                            this.warn("Failed to download image from '$current': too many or malformed redirects.")
                            break
                        }
                        current = current.toURI().resolve(location).toURL()
                    }
                    else -> {
                        this.warn("Failed to download image from '$current'. Service responded with HTTP status $status.")
                        break
                    }
                }
            } finally {
                /* Closing the stream releases the connection, and aborts the response if it was not read to the end. */
                listener.inputStream.close()
            }
        }
        image
    } catch (e: Exception) {
        this.warn("Failed to download image from '${this.url}'. An exception occurred: ${e.message}")
        null
    }

    /**
     * Returns true if the given [URL] points to the trusted host configured in the mapping.
     */
    private fun isTrusted(url: URL): Boolean = this.trustedHost != null && url.host.equals(this.trustedHost, ignoreCase = true)

    /**
     * Validates the form of a [URL] before it is contacted. Whether its host may be contacted is checked by the HTTP client.
     *
     * @param url The [URL] to validate.
     * @return A reason for rejection or null, if the [URL] is acceptable.
     */
    private fun validate(url: URL): String? {
        if (url.protocol != "http" && url.protocol != "https") {
            return "unsupported scheme '${url.protocol}'."
        }
        if (url.host.isNullOrBlank()) {
            return "missing host."
        }
        return null
    }

    /**
     * Logs a warning for this [URLImageProvider].
     */
    private fun warn(message: String) {
        this.context.log(JobLog(this.context.jobId, this.uuid, null, JobLogContext.RESOURCE, JobLogLevel.WARNING, message))
    }
}
