package ch.pontius.kiar.utilities.extensions

import ch.pontius.kiar.SESSION_STORAGE
import ch.pontius.kiar.api.UserSession
import ch.pontius.kiar.api.model.status.ErrorStatusException
import ch.pontius.kiar.api.model.user.User
import ch.pontius.kiar.database.institutions.Users
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.request.*
import io.ktor.server.routing.*
import io.ktor.server.sessions.*
import io.ktor.util.*
import io.ktor.utils.io.jvm.javaio.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** The minimum length of a password. */
const val MIN_LENGTH_PASSWORD = 8

/** The minimum length of a username. */
const val MIN_LENGTH_USERNAME = 5

/** The bcrypt cost factor (log2 rounds) used when hashing passwords. A fresh salt is generated for every hash. */
const val BCRYPT_COST = 12

/**
 * Executes the given block on [Dispatchers.IO]. Used for blocking database and file system work within request handlers.
 *
 * @param block The block to execute.
 * @return The result of [block].
 */
suspend inline fun <T> blocking(crossinline block: () -> T): T = withContext(Dispatchers.IO) { block() }

/**
 * Parses the [ApplicationCall]s request body as type [T] and throws an [ErrorStatusException] if parsing fails.
 *
 * @return [T]
 */
suspend inline fun <reified T : Any> ApplicationCall.receiveOrThrow(): T = try {
    this.receive<T>()
} catch (_: ContentTransformationException) {
    throw ErrorStatusException(400, "Failed to parse request body; malformed request.")
} catch (_: BadRequestException) {
    throw ErrorStatusException(400, "Failed to parse request body; malformed request.")
} catch (_: SerializationException) {
    throw ErrorStatusException(400, "Failed to parse request body; malformed request.")
}

/**
 * Returns the named path parameter of this [ApplicationCall].
 *
 * @param name The name of the path parameter.
 * @return The parameter value.
 */
fun ApplicationCall.pathParam(name: String): String = ((this as? RoutingCall)?.pathParameters ?: this.parameters)[name] ?: throw ErrorStatusException(400, "Missing path parameter '$name'.")

/**
 * Returns the named query parameter of this [ApplicationCall] or null, if it is absent.
 *
 * @param name The name of the query parameter.
 * @return The parameter value or null.
 */
fun ApplicationCall.queryParam(name: String): String? = this.request.queryParameters[name]

/** The largest page size a client may request from a list endpoint. The UI loads institution lists for dropdowns with 1000. */
const val MAX_PAGE_SIZE = 1000

/**
 * Reads and clamps the 'page' and 'pageSize' query parameters of this [ApplicationCall].
 *
 * The page index is clamped to a non-negative value (and kept small enough that page * pageSize cannot overflow), the
 * page size to 1..[MAX_PAGE_SIZE]. Malformed values fall back to the defaults.
 *
 * @param defaultPageSize The page size used when the parameter is absent or malformed.
 * @return [Pair] of page index and page size.
 */
fun ApplicationCall.pagination(defaultPageSize: Int = 50): Pair<Int, Int> {
    val page = (this.queryParam("page")?.toIntOrNull() ?: 0).coerceIn(0, Int.MAX_VALUE / MAX_PAGE_SIZE)
    val pageSize = (this.queryParam("pageSize")?.toIntOrNull() ?: defaultPageSize).coerceIn(1, MAX_PAGE_SIZE)
    return page to pageSize
}

/** The attribute under which Ktor's [io.ktor.server.sessions.SessionTrackerById] keeps the current session ID (internal to Ktor, but stable). */
private val SESSION_ID_KEY = AttributeKey<String>("SessionId")

/**
 * A convenience method used to set the currently active [User] in the session.
 *
 * Any session that arrived with the request is invalidated first and detached from the call, so that Ktor issues a
 * fresh session ID for the authenticated session (prevents session fixation).
 */
suspend fun ApplicationCall.setUser(user: User) {
    val current = this.sessionId
    if (current != null) {
        this.sessions.clear<UserSession>(current)
        this.attributes.remove(SESSION_ID_KEY)
    }
    this.sessions.set(UserSession(user.id!!, user.username))
}

/**
 * Ends all sessions of the user with the given ID, except the session of this call.
 *
 * @param userId The ID of the user whose other sessions should end.
 * @return The number of sessions that were ended.
 */
fun ApplicationCall.endOtherSessions(userId: Int): Int {
    val serializer = defaultSessionSerializer<UserSession>()
    return SESSION_STORAGE.invalidateWhere(this.sessionId) { data ->
        try {
            serializer.deserialize(data).userId == userId
        } catch (_: Throwable) {
            false
        }
    }
}

/**
 * A convenience method used to invalidate the currently active [User] in the session.
 */
fun ApplicationCall.invalidateUser() {
    this.sessions.clear<UserSession>()
}

/**
 * A convenience method used to access the currently active [User] from the session.
 *
 * Requires an ongoing database transaction.
 *
 * @return [User]
 */
fun ApplicationCall.currentUser(): User {
    val session = this.sessions.get<UserSession>() ?: throw ErrorStatusException(403, "Your are not logged in.")
    try {
        return Users.getById(session.userId) ?: throw ErrorStatusException(403, "Unable to find user associated with session.")
    } catch (e: Throwable) {
        this.sessions.clear<UserSession>()
        throw e
    }
}

/**
 * A file uploaded via multipart/form-data, buffered in a temporary file.
 *
 * @param fieldName The name of the form field the file was submitted with.
 * @param filename The original filename as submitted by the client.
 * @param path The [Path] to the temporary file holding the content.
 */
class UploadedFile(val fieldName: String?, val filename: String?, val path: Path) {
    /** Opens an [InputStream] to the uploaded content. */
    fun content(): InputStream = Files.newInputStream(this.path, StandardOpenOption.READ)

    /** Deletes the temporary file. */
    fun delete() {
        try {
            Files.deleteIfExists(this.path)
        } catch (_: IOException) {
            /* No op. */
        }
    }
}

/**
 * Reads the files submitted with this multipart/form-data request and buffers them in temporary files.
 *
 * The request is refused as soon as a file grows beyond [maxFileBytes] (HTTP 413) or more than [maxFiles] files have
 * been submitted (HTTP 400). Temporary files written up to that point, or up to any other failure, are removed.
 *
 * @param fieldName Optional name of the form field to filter by.
 * @param maxFileBytes The maximum size of a single file in bytes.
 * @param maxFiles The maximum number of files accepted.
 * @return [List] of [UploadedFile]s. The caller is responsible for deleting them.
 */
suspend fun ApplicationCall.uploadedFiles(fieldName: String? = null, maxFileBytes: Long, maxFiles: Int): List<UploadedFile> {
    val files = mutableListOf<UploadedFile>()
    val multipart = try {
        this.receiveMultipart(formFieldLimit = Long.MAX_VALUE) /* The limit that matters is enforced per file while copying. */
    } catch (_: UnsupportedMediaTypeException) {
        return files
    }
    try {
        multipart.forEachPart { part ->
            try {
                if (part is PartData.FileItem && (fieldName == null || part.name == fieldName)) {
                    if (files.size >= maxFiles) {
                        throw ErrorStatusException(400, "Too many files in one request; at most $maxFiles allowed.")
                    }
                    val tmp = Files.createTempFile("kiar-upload-", ".tmp")
                    files.add(UploadedFile(part.name, part.originalFileName, tmp)) /* Registered before copying, so that a partial file is cleaned up as well. */
                    withContext(Dispatchers.IO) {
                        part.provider().toInputStream().use { input ->
                            Files.newOutputStream(tmp).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var total = 0L
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    total += read
                                    if (total > maxFileBytes) {
                                        throw ErrorStatusException(413, "Uploaded file is too large; at most $maxFileBytes bytes allowed.")
                                    }
                                    output.write(buffer, 0, read)
                                }
                            }
                        }
                    }
                }
            } finally {
                part.release()
            }
        }
    } catch (e: Throwable) {
        files.forEach { it.delete() }
        throw e
    }
    return files
}
