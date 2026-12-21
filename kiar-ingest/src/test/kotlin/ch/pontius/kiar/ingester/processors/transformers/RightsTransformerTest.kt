package ch.pontius.kiar.ingester.processors.transformers

import ch.pontius.kiar.api.model.masterdata.RightStatement
import ch.pontius.kiar.ingester.solrj.Field
import org.apache.solr.common.SolrInputDocument
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Checks the rights statements and the aliases the [RightsTransformer] resolves (#48). */
class RightsTransformerTest {

    @Test
    fun `CC0 and PDM point to their own URLs`() {
        assertEquals("https://creativecommons.org/publicdomain/zero/1.0/", RightStatement.byShortName("CC0").url)
        assertEquals("https://creativecommons.org/publicdomain/mark/1.0/", RightStatement.byShortName("PDM").url)
    }

    @Test
    fun `every short name is listed once`() {
        val duplicates = RightStatement.DEFAULT.groupBy { it.shortName }.filterValues { it.size > 1 }.keys
        assertEquals(emptySet<String>(), duplicates)
    }

    @Test
    fun `aliases resolve to the intended statements`() {
        val expected = mapOf(
            "Urheberrechtsschutz" to "InC",
            "Freier Zugriff, keine Nachnutzung" to "InC",
            "Alle Rechte vorbehalten" to "InC",
            "Urheberrechtsschutz - Nutzung zu Bildungszwecken erlaubt" to "InC-EDU",
            "Urheberrechtsschutz nicht bewertet" to "CNE",
            "Public Domain Mark" to "PDM",
            "CC BY-SA-NC 4.0" to "CC BY-NC-SA 4.0",
        )
        assertEquals(expected, RightsTransformer.ALIASES)
        expected.forEach { (alias, shortName) -> assertEquals(shortName, RightsTransformer.RIGHTS.getValue(alias).shortName, alias) }
        RightStatement.DEFAULT.forEach { assertEquals(it, RightsTransformer.RIGHTS.getValue(it.shortName)) }
    }

    /** A document with the given rights value, or none. */
    private fun document(rights: String?) = SolrInputDocument().apply { if (rights != null) setField(Field.RIGHTS_STATEMENT.solr, rights) }

    @Test
    fun `an alias is replaced by the short name, with long name and URL`() {
        val doc = document("Public Domain Mark")
        assertEquals("PDM", RightsTransformer.normalise(doc)?.shortName)
        assertEquals("PDM", doc.getFieldValue(Field.RIGHTS_STATEMENT.solr))
        assertEquals("The Public Domain Mark (PDM)", doc.getFieldValue(Field.RIGHTS_STATEMENT_LONG.solr))
        assertEquals("https://creativecommons.org/publicdomain/mark/1.0/", doc.getFieldValue(Field.RIGHTS_STATEMENT_URL.solr))
    }

    @Test
    fun `a document without rights gets CNE`() {
        val doc = document(null)
        assertEquals("CNE", RightsTransformer.normalise(doc)?.shortName)
        assertEquals("https://rightsstatements.org/vocab/CNE/1.0/", doc.getFieldValue(Field.RIGHTS_STATEMENT_URL.solr))
    }

    @Test
    fun `an unknown value is rejected and left unchanged`() {
        val doc = document("Alles erlaubt")
        assertNull(RightsTransformer.normalise(doc))
        assertEquals("Alles erlaubt", doc.getFieldValue(Field.RIGHTS_STATEMENT.solr))
        assertNull(doc.getFieldValue(Field.RIGHTS_STATEMENT_URL.solr))
    }
}
