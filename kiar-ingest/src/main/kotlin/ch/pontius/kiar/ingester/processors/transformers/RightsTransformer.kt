package ch.pontius.kiar.ingester.processors.transformers

import ch.pontius.kiar.api.model.job.JobLog
import ch.pontius.kiar.api.model.job.JobLogContext
import ch.pontius.kiar.api.model.job.JobLogLevel
import ch.pontius.kiar.api.model.masterdata.RightStatement
import ch.pontius.kiar.ingester.processors.ProcessingContext
import ch.pontius.kiar.ingester.processors.sources.Source
import ch.pontius.kiar.ingester.solrj.*
import ch.pontius.kiar.servers.sru.SruServer
import io.github.oshai.kotlinlogging.KLogger
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import org.apache.solr.common.SolrInputDocument

/** The [KLogger] instance for [SruServer]. */
private val logger: KLogger = KotlinLogging.logger {}

/**
 * A [Transformer] that enriches incoming [SolrInputDocument]s with rights information.
 *
 * @author Ralph Gasser
 * @version 1.2.0
 */
class RightsTransformer(override val input: Source<SolrInputDocument>): Transformer<SolrInputDocument, SolrInputDocument> {

    companion object {
        /** Other names used for a [RightStatement] by some participants (KIM.bl, AMBL), mapped to its short name. */
        internal val ALIASES = mapOf(
            "Urheberrechtsschutz" to "InC",
            "Freier Zugriff, keine Nachnutzung" to "InC",
            "Alle Rechte vorbehalten" to "InC",
            "Urheberrechtsschutz - Nutzung zu Bildungszwecken erlaubt" to "InC-EDU",
            "Urheberrechtsschutz nicht bewertet" to "CNE",
            "Public Domain Mark" to "PDM",
            "CC BY-SA-NC 4.0" to "CC BY-NC-SA 4.0",
        )

        /** The [RightStatement] entries by short name and by alias. */
        internal val RIGHTS: Map<String, RightStatement> =
            RightStatement.DEFAULT.associateBy { it.shortName } + ALIASES.mapValues { RightStatement.byShortName(it.value) }

        /**
         * Sets the rights fields of [doc] to the [RightStatement] its rights value names, by short name or alias, and
         * to `CNE` if it has none (ADR-0015).
         *
         * @return The [RightStatement], or null if the value is unknown. [doc] is then left unchanged.
         */
        internal fun normalise(doc: SolrInputDocument): RightStatement? {
            val entry = if (doc.has(Field.RIGHTS_STATEMENT)) {
                doc.asString(Field.RIGHTS_STATEMENT)?.let { RIGHTS[it] } ?: return null
            } else {
                RightStatement.byShortName("CNE")
            }
            doc.setField(Field.RIGHTS_STATEMENT, entry.shortName)
            doc.setField(Field.RIGHTS_STATEMENT_LONG, entry.longName)
            doc.setField(Field.RIGHTS_STATEMENT_URL, entry.url)
            return entry
        }
    }

    /**
     * Converts this [InstitutionTransformer] to a [Flow]
     *
     * @param context The [ProcessingContext] for the [Flow]
     * @return [Flow]
     */
    override fun toFlow(context: ProcessingContext): Flow<SolrInputDocument> = this.input.toFlow(context).filter { doc ->
        /* Fetch UUID field from document. */
        val uuid = doc.get<String>(Field.UUID)
        if (uuid == null) {
            logger.error { "Failed to verify document: Field 'uuid' is missing (jobId = ${context.jobId}, participantId = ${context.jobTemplate.participantName}, docId = $uuid)." }
            context.log(JobLog(null, null, null, JobLogContext.METADATA, JobLogLevel.VALIDATION, "Document skipped: Field 'uuid' is missing."))
            return@filter false
        }

        /* Normalise rights statement entry. */
        if (normalise(doc) == null) {
            val value = doc.asString(Field.RIGHTS_STATEMENT)
            logger.warn { "Failed to verify document: Rights statement '$value' is unknown (jobId = ${context.jobId}, participantId = ${context.jobTemplate.participantName}, docId = $uuid)." }
            context.log(JobLog(null, uuid, null, JobLogContext.METADATA, JobLogLevel.VALIDATION, "Document skipped: Rights statement '$value' is unknown."))
            return@filter false
        }
        true
    }
}