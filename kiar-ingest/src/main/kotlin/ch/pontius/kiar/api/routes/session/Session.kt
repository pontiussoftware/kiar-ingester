package ch.pontius.kiar.api.routes.session

import ch.pontius.kiar.api.model.session.LoginRequest
import ch.pontius.kiar.api.model.session.SessionStatus
import ch.pontius.kiar.api.model.status.ErrorStatusException
import ch.pontius.kiar.api.model.status.SuccessStatus
import ch.pontius.kiar.api.model.user.User
import ch.pontius.kiar.api.openapi.*
import ch.pontius.kiar.database.institutions.Users
import ch.pontius.kiar.database.institutions.Users.toUser
import ch.pontius.kiar.utilities.LoginThrottle
import ch.pontius.kiar.utilities.extensions.*
import com.github.benmanes.caffeine.cache.Caffeine
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.response.*
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import org.mindrot.jbcrypt.BCrypt
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

val loginDoc: RouteDoc = {
    operationId = "login"
    summary = "Attempts a login using the credentials provided in the request body."
    tags("Session")
    jsonBody<LoginRequest>()
    responses {
        json<SuccessStatus>(200)
        errors(400, 401, 429, 500)
    }
}

/**
 * A bcrypt hash that is checked against when the user does not exist, so that unknown and known usernames take the same
 * time to reject (prevents username enumeration through response timing).
 */
private val DUMMY_HASH: String = BCrypt.hashpw("not-a-real-password", BCrypt.gensalt(BCRYPT_COST))

suspend fun login(call: ApplicationCall) {
    val request = call.receiveOrThrow<LoginRequest>()
    val address = call.request.origin.remoteHost

    /* Count the attempt and reject it if this user or address has made too many; counted before verification, so that parallel requests cannot outrun the limit. */
    LoginThrottle.attempt(request.username, address)

    /* Credentials are always verified, even if a session exists; a successful login then replaces that session (see setUser). */

    /* Find active user with given username; the password hash is read from the row and never leaves this function. */
    val found = transaction {
        Users.selectAll().where {
            Users.name eq request.username and (Users.inactive eq false)
        }.map { it.toUser() to it[Users.password] }.firstOrNull()
    }

    /* Check password (against a dummy hash if the user is unknown, to keep timing uniform). */
    val valid = BCrypt.checkpw(request.password, found?.second ?: DUMMY_HASH) && found != null
    if (!valid) {
        throw ErrorStatusException(401, "The provided credentials are invalid.")
    }

    LoginThrottle.success(request.username, address)
    call.setUser(found.first)
    call.respond(SuccessStatus("Login successful!"))
}

val logoutDoc: RouteDoc = {
    operationId = "logout"
    summary = "Performs a logout for the currently logged-in user."
    tags("Session")
    responses {
        json<SuccessStatus>(200)
    }
}

suspend fun logout(call: ApplicationCall) {
    call.invalidateUser()
    call.respond(SuccessStatus("Logout successful!"))
}

val statusDoc: RouteDoc = {
    operationId = "status"
    summary = "Checks and returns the status of the current session."
    tags("Session")
    responses {
        json<SessionStatus>(200)
        errors(403)
    }
}

suspend fun status(call: ApplicationCall) {
    val user = transaction {
        call.currentUser()
    }
    call.respond(SessionStatus(user.username, user.role))
}


val getUserDoc: RouteDoc = {
    operationId = "getUser"
    summary = "Returns information about the currently logged-in user."
    tags("Session")
    responses {
        json<User>(200)
        errors(403)
    }
}

suspend fun getUser(call: ApplicationCall) {
    val user = transaction {
        call.currentUser()
    }
    call.respond(user)
}

/** Number of password changes with a wrong current password accepted per user before further attempts are refused for a while. */
private const val MAX_PASSWORD_CHANGE_ATTEMPTS = 5

/** Counts unsuccessful password changes per user ID; an entry expires 15 minutes after it was created and is removed by a successful change. */
private val passwordChangeAttempts = Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(15)).maximumSize(10_000).build<Int, AtomicInteger>()

val updateUserDoc: RouteDoc = {
    operationId = "putUpdateCurrentUser"
    summary = "Updates the currently active user."
    tags("Session")
    jsonBody<User>()
    responses {
        json<SessionStatus>(200)
        errors(400, 403, 429)
    }
}

suspend fun updateUser(call: ApplicationCall) {
    val request = call.receiveOrThrow<User>()

    val passwordChanged = transaction {
        val user = call.currentUser()
        if (user.id != request.id || user.username != request.username) {
            throw ErrorStatusException(400, "Provided user does not correspond with currently logged in user.")
        }

        /* A new password is only accepted together with the current one. */
        if (request.password != null) {
            /* The attempt is counted before the password is checked, so that parallel requests cannot exceed the limit. */
            if (passwordChangeAttempts.get(user.id!!) { AtomicInteger() }.incrementAndGet() > MAX_PASSWORD_CHANGE_ATTEMPTS) {
                throw ErrorStatusException(429, "Too many attempts to change the password. Please try again later.")
            }
            val hash = Users.select(Users.password).where { Users.id eq user.id }.map { it[Users.password] }.firstOrNull()
            if (request.currentPassword.isNullOrEmpty() || hash == null || !BCrypt.checkpw(request.currentPassword, hash)) {
                throw ErrorStatusException(403, "The current password is missing or incorrect.")
            }
            passwordChangeAttempts.invalidate(user.id)
        }

        /* Update users object. */
        Users.update( { Users.id eq request.id!! }) {
            if (request.password != null) {
                if(!request.password.validatePassword()) throw ErrorStatusException(400, "Invalid password. Password must have at least a length of eight characters and it must contain at least one upper- and lowercase letter and one digit.")
                it[Users.password] = BCrypt.hashpw(request.password, BCrypt.gensalt(BCRYPT_COST))
            }

            if (request.email != null) {
                if(!request.email.validateEmail()) throw ErrorStatusException(400, "Invalid e-mail address.")
                it[Users.email] =request.email.lowercase()
            }

            it[Users.modified] = Instant.now()
        }
        request.password != null
    }

    /* After a password change, every other session of this user ends; the session that made the change stays. */
    if (passwordChanged) {
        call.endOtherSessions(request.id!!)
    }

    call.respond(SuccessStatus("User ${request.username} updated successfully."))
}
