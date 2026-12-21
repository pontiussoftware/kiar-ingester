package ch.pontius.kiar

import ch.pontius.kiar.servers.oai.OaiServer
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** OAI-PMH `from` and `until` are evaluated against the constant datestamp `2024-01-01` (ADR-0011, #57). */
class OaiDatestampTest {

    @Test
    fun `no bounds select all records`() {
        assertTrue(OaiServer.datestampWithin(null, null))
    }

    @Test
    fun `bounds around the datestamp select all records`() {
        assertTrue(OaiServer.datestampWithin("2020-01-01", null))
        assertTrue(OaiServer.datestampWithin(null, "2030-01-01"))
        assertTrue(OaiServer.datestampWithin("2020-01-01", "2030-01-01"))
        assertTrue(OaiServer.datestampWithin("2024-01-01", "2024-01-01"))
    }

    @Test
    fun `bounds that exclude the datestamp select no records`() {
        assertFalse(OaiServer.datestampWithin("2024-01-02", null))
        assertFalse(OaiServer.datestampWithin(null, "2023-12-31"))
        assertFalse(OaiServer.datestampWithin("2025-06-01", "2025-06-30"))
    }
}
