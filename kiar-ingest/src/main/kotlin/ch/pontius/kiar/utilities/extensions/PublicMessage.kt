package ch.pontius.kiar.utilities.extensions

/** Matches an absolute URL up to the next whitespace, quote or closing bracket. */
private val URL_PATTERN = Regex("""\b[a-zA-Z][a-zA-Z0-9+.-]*://[^\s"'<>)\]]+""")

/** Maximum length of a message shown to users. */
private const val MAX_PUBLIC_MESSAGE_LENGTH = 500

/**
 * Returns the message of this [Throwable] in a form that can be shown to users of the dashboard, e.g., in a job log.
 *
 * Exception messages of clients such as SolrJ contain the address of the server they talked to. Those addresses are
 * internal and are replaced by a placeholder; the complete exception belongs in the server log.
 *
 * @return The message without server addresses, or the exception's class name if it has no message.
 */
fun Throwable.publicMessage(): String {
    val message = this.message?.takeIf { it.isNotBlank() } ?: return this.javaClass.simpleName
    return URL_PATTERN.replace(message, "[server address]").take(MAX_PUBLIC_MESSAGE_LENGTH)
}
