package ch.pontius.kiar

import kotlinx.serialization.Serializable
import java.util.Properties

/**
 * The product version of this build, with the commit it was built from and that commit's time (ADR-0020).
 *
 * The values are derived from git by the Gradle build and read from `kiar-build.properties` on the classpath, so the
 * distribution, the class files and the tests report the same values.
 *
 * @param version The product version, `X.Y.Z` for a release, the `git describe` form otherwise.
 * @param commit The full SHA of the commit, or `unknown`.
 * @param committedAt The commit time as ISO-8601 instant.
 */
@Serializable
data class BuildInfo(val version: String, val commit: String, val committedAt: String) {
    companion object {
        /** Name of the resource Gradle writes. */
        private const val RESOURCE = "/kiar-build.properties"

        /** The values used when the resource is missing, e.g. in a build that bypassed Gradle. */
        private val FALLBACK = BuildInfo("0.0.0-unknown", "unknown", "1970-01-01T00:00:00Z")

        /** The [BuildInfo] of the running build. */
        val CURRENT: BuildInfo by lazy {
            val stream = BuildInfo::class.java.getResourceAsStream(RESOURCE) ?: return@lazy FALLBACK
            val properties = stream.use { Properties().apply { load(it) } }
            BuildInfo(
                version = properties.getProperty("version") ?: FALLBACK.version,
                commit = properties.getProperty("commit") ?: FALLBACK.commit,
                committedAt = properties.getProperty("committedAt") ?: FALLBACK.committedAt
            )
        }
    }
}
