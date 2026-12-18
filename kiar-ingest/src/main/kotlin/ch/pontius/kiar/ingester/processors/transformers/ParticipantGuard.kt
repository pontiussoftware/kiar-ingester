package ch.pontius.kiar.ingester.processors.transformers

import ch.pontius.kiar.api.model.job.JobLog
import ch.pontius.kiar.api.model.job.JobLogContext
import ch.pontius.kiar.api.model.job.JobLogLevel
import ch.pontius.kiar.ingester.processors.ProcessingContext
import ch.pontius.kiar.ingester.processors.sources.Source
import ch.pontius.kiar.ingester.solrj.Field
import ch.pontius.kiar.ingester.solrj.asString
import ch.pontius.kiar.ingester.solrj.setField
import ch.pontius.kiar.ingester.solrj.uuidOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import org.apache.solr.common.SolrInputDocument

/**
 * A [Transformer] that ties every [SolrInputDocument] to the participant of the job that delivers it.
 *
 * It is part of every pipeline (see [ch.pontius.kiar.api.model.job.Job.toPipeline]) and runs after the configured
 * transformers, so that it has the last word regardless of source type, mapping and transformer configuration:
 *
 * - The participant field is always set to the job template's participant. A value that came from the delivered data,
 *   from a mapping or from the institution is overwritten. The purge that precedes an ingest selects by this field, so
 *   a document must never carry another participant's name.
 * - A document that names an institution of another participant is rejected. The institution decides which
 *   collections a document is published to and under whose name.
 *
 * Documents without an institution, or with an unknown one, are passed on; the sinks do not publish them.
 *
 * @author Ralph Gasser
 * @version 1.0.0
 */
class ParticipantGuard(override val input: Source<SolrInputDocument>): Transformer<SolrInputDocument, SolrInputDocument> {
    /**
     * Converts this [ParticipantGuard] to a [Flow]
     *
     * @param context The [ProcessingContext] for the [Flow]
     * @return [Flow]
     */
    override fun toFlow(context: ProcessingContext): Flow<SolrInputDocument> {
        val participant = context.jobTemplate.participantName
        return this.input.toFlow(context).filter { doc ->
            /* The participant is given by the job, never by the data. */
            doc.setField(Field.PARTICIPANT, participant)

            /* The institution must belong to that participant. */
            val institutionName = doc.asString(Field.INSTITUTION) ?: return@filter true
            val institution = context.institutions[institutionName] ?: return@filter true
            if (institution.participantName != participant) {
                context.log(JobLog(context.jobId, doc.uuidOrNull(), null, JobLogContext.METADATA, JobLogLevel.VALIDATION, "Skipped document: institution '$institutionName' does not belong to participant '$participant'."))
                return@filter false
            }
            true
        }
    }
}
