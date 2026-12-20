package ch.pontius.kiar

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/**
 * Checks that [BuildInfo] reports the version, commit and commit time the Gradle build derived (ADR-0020), and not
 * the fallback values used when `kiar-build.properties` is missing.
 */
class BuildInfoTest {

    /** Returns the value Gradle passed to the test task for [name]. */
    private fun expected(name: String): String =
        requireNotNull(System.getProperty("kiar.expected.$name")) { "Run through Gradle: kiar.expected.$name is not set" }

    @Test
    fun `reports the values derived by the build`() {
        val info = BuildInfo.CURRENT
        assertEquals(expected("version"), info.version)
        assertEquals(expected("commit"), info.commit)
        assertEquals(expected("committedAt"), info.committedAt)
    }

    @Test
    fun `reads the generated resource instead of falling back`() {
        assertNotEquals(null, BuildInfo::class.java.getResource("/kiar-build.properties"), "kiar-build.properties is not on the classpath")
    }
}
