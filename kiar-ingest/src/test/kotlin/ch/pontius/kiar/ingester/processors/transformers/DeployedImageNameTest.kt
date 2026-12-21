package ch.pontius.kiar.ingester.processors.transformers

import ch.pontius.kiar.api.model.config.image.ImageFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A deployed image's file extension follows the format it is written in (#64). */
class DeployedImageNameTest {

    private val uuid = "0b5e7c1e-3f7a-4c3e-9a51-2f0c8d6b4e21"

    @Test
    fun `JPEG deployments write jpg files`() {
        assertEquals("${uuid}_001.jpg", deployedImageName(uuid, 1, ImageFormat.JPEG))
    }

    @Test
    fun `PNG deployments write png files`() {
        assertEquals("${uuid}_012.png", deployedImageName(uuid, 12, ImageFormat.PNG))
    }

    @Test
    fun `every format has its own extension`() {
        val names = ImageFormat.entries.map { deployedImageName(uuid, 1, it).substringAfterLast('.') }
        assertEquals(names.size, names.toSet().size)
    }
}
