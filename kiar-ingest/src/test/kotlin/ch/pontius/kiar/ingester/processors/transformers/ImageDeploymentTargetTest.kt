package ch.pontius.kiar.ingester.processors.transformers

import ch.pontius.kiar.api.model.config.image.ImageDeployment
import ch.pontius.kiar.api.model.config.image.ImageFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/**
 * Tests for [checkDeploymentTarget]: a job must not start with an image deployment target it cannot write to
 * (doc/specs/62-published-docker-image.md, R6 and A7).
 *
 * @author Ralph Gasser
 * @version 1.0.0
 */
class ImageDeploymentTargetTest {

    /** Creates an [ImageDeployment] that deploys to [path]. */
    private fun deployment(path: Path) = ImageDeployment(
        name = "preview",
        format = ImageFormat.JPEG,
        source = "_raw_",
        path = path.toString(),
        server = null,
        maxSize = 1024
    )

    @Test
    fun `accepts an existing, writable folder`(@TempDir dir: Path) {
        assertEquals(dir, checkDeploymentTarget(deployment(dir)))
    }

    @Test
    fun `rejects a folder that does not exist`(@TempDir dir: Path) {
        val missing = dir.resolve("missing")
        val e = assertThrows(IllegalArgumentException::class.java) { checkDeploymentTarget(deployment(missing)) }
        assertTrue(e.message!!.contains(missing.toString()))
        assertTrue(e.message!!.contains("'preview'"))
        assertTrue(e.message!!.contains("does not exist"))
    }

    @Test
    fun `rejects a file instead of a folder`(@TempDir dir: Path) {
        val file = Files.createFile(dir.resolve("file"))
        assertThrows(IllegalArgumentException::class.java) { checkDeploymentTarget(deployment(file)) }
    }

    @Test
    fun `rejects a folder that is not writable`(@TempDir dir: Path) {
        /* Needs POSIX permissions that apply to this process: not on Windows, and not for root, who may write anyway. */
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "No POSIX permissions.")
        val readOnly = Files.createDirectory(dir.resolve("read-only"))
        Files.setPosixFilePermissions(readOnly, PosixFilePermissions.fromString("r-xr-xr-x"))
        try {
            assumeFalse(Files.isWritable(readOnly), "The permissions do not apply to this user (root).")
            val e = assertThrows(IllegalArgumentException::class.java) { checkDeploymentTarget(deployment(readOnly)) }
            assertTrue(e.message!!.contains(readOnly.toString()))
            assertTrue(e.message!!.contains("'preview'"))
            assertTrue(e.message!!.contains("is not writable"))
        } finally {
            /* Lets @TempDir clean up. */
            Files.setPosixFilePermissions(readOnly, PosixFilePermissions.fromString("rwxr-xr-x"))
        }
    }
}
