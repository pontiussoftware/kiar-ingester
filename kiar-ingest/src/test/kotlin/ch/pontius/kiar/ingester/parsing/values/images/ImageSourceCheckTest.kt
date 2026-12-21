package ch.pontius.kiar.ingester.parsing.values.images

import ch.pontius.kiar.api.model.config.mappings.AttributeMapping
import ch.pontius.kiar.api.model.config.mappings.EntityMapping
import ch.pontius.kiar.api.model.config.mappings.MappingFormat
import ch.pontius.kiar.api.model.config.mappings.ValueParser
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow

/**
 * Tests for [checkImageSources]: a job must not start with an image file mapping that has no `source` parameter, since
 * such a mapping loads no images and the job would otherwise end green with empty image deployments (#80).
 *
 * @author Ralph Gasser
 * @version 1.0.0
 */
class ImageSourceCheckTest {

    /** Creates an [EntityMapping] named 'kim' with the given [attributes]. */
    private fun mapping(vararg attributes: AttributeMapping) = EntityMapping(
        name = "kim",
        description = null,
        type = MappingFormat.XML,
        attributes = attributes.toList()
    )

    /** Creates an [AttributeMapping] for the field [destination] with the given [parser] and [parameters]. */
    private fun attribute(destination: String, parser: ValueParser, parameters: Map<String, String> = emptyMap()) = AttributeMapping(
        source = "/objects/object/$destination",
        destination = destination,
        parser = parser,
        multiValued = true,
        parameters = parameters
    )

    @Test
    fun `accepts image file mappings with a source`() {
        assertDoesNotThrow {
            checkImageSources(mapping(attribute("_raw_", ValueParser.IMAGE_FILE, mapOf("source" to "/mnt/kimmedia"))))
        }
    }

    @Test
    fun `ignores other parsers without a source`() {
        assertDoesNotThrow {
            checkImageSources(mapping(
                attribute("title", ValueParser.STRING),
                attribute("_raw_", ValueParser.IMAGE_URL),
                attribute("_raw_", ValueParser.IMAGE_MPLUS)
            ))
        }
    }

    @Test
    fun `refuses image file mappings without a source and names them`() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            checkImageSources(mapping(
                attribute("_raw_", ValueParser.IMAGE_FILE, mapOf("search" to "^x", "replace" to "/mnt/kimmedia")),
                attribute("_raw2_", ValueParser.IMAGE_FILE, mapOf("source" to "/mnt/kimmedia")),
                attribute("_raw3_", ValueParser.IMAGE_FILE, mapOf("source" to " "))
            ))
        }
        val message = e.message ?: ""
        assertTrue(message.contains("'kim'") && message.contains("'_raw_'") && message.contains("'_raw3_'"), message)
        assertTrue(!message.contains("'_raw2_'"), message)
    }
}
