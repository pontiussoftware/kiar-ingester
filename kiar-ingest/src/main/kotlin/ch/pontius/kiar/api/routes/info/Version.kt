package ch.pontius.kiar.api.routes.info

import ch.pontius.kiar.BuildInfo
import ch.pontius.kiar.api.openapi.*
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond

val getVersionDoc: RouteDoc = {
    operationId = "getVersion"
    summary = "Returns the product version of the running server, the commit it was built from and the commit time. Public."
    tags("Info")
    responses {
        json<BuildInfo>(200)
        errors(429, 500)
    }
}

/**
 * Answers with the [BuildInfo] of the running build (ADR-0020). Needs no session, so that the dashboard can compare
 * its own version on every page and operators can check a deployment.
 */
suspend fun getVersion(call: ApplicationCall) = call.respond(BuildInfo.CURRENT)
