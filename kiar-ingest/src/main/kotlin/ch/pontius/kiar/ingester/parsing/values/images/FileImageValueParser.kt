package ch.pontius.kiar.ingester.parsing.values.images

import ch.pontius.kiar.api.model.config.mappings.AttributeMapping
import ch.pontius.kiar.api.model.config.mappings.EntityMapping
import ch.pontius.kiar.api.model.config.mappings.ValueParser as ParserType
import ch.pontius.kiar.api.model.job.JobLog
import ch.pontius.kiar.api.model.job.JobLogContext
import ch.pontius.kiar.api.model.job.JobLogLevel
import ch.pontius.kiar.ingester.parsing.values.ValueParser
import ch.pontius.kiar.ingester.parsing.values.images.providers.FileImageProvider
import ch.pontius.kiar.ingester.processors.ProcessingContext
import ch.pontius.kiar.ingester.solrj.uuidOrNull
import com.sksamuel.scrimage.ImmutableImage
import org.apache.solr.common.SolrInputDocument
import java.nio.file.Paths

/**
 * Checks that every [ParserType.IMAGE_FILE] attribute of [mapping] has a
 * `source` parameter. Without it, [FileImageValueParser] loads no image at all, so a job would end green with empty
 * image deployments. Called when a job starts, so that such a job fails before its first document.
 *
 * @param mapping The [EntityMapping] of the job.
 * @throws IllegalArgumentException If an image file attribute has no or a blank `source` parameter.
 */
internal fun checkImageSources(mapping: EntityMapping) {
    val missing = mapping.attributes.filter {
        it.parser == ParserType.IMAGE_FILE && it.parameters["source"].isNullOrBlank()
    }
    require(missing.isEmpty()) {
        "Mapping '${mapping.name}' loads images for ${missing.joinToString { "'${it.destination}'" }} without a 'source' parameter. " +
        "Set 'source' to the directory the image paths are inside of"
    }
}

/**
 * A [ValueParser] that converts a [String] (path) to a [ImmutableImage]. Involves reading the image from the file system.
 *
 * @author Ralph Gasser
 * @version 3.1.0
 */
class FileImageValueParser(override val mapping: AttributeMapping): ValueParser<List<ImmutableImage>> {

    /** Reads the search pattern from the parameters map.*/
    private val search: Regex? = this.mapping.parameters["search"]?.let { Regex(it) }

    /** Reads the replacement pattern from the parameters map.*/
    private val replace: String? = this.mapping.parameters["replace"]

    /** The source directory that image paths are resolved against and must stay inside of. Required; without it no image is loaded. */
    private val source: String? = this.mapping.parameters["source"]

    /** Set once the missing [source] has been reported, so that the job log gets one entry and not one per document. */
    private var missingSourceReported = false

    /**
     * Parses the given [String] and resolves it into a [FileImageProvider] the provided [SolrInputDocument].
     *
     * @param value The [String] value to parse or null.
     * @param into The [SolrInputDocument] to append the value to.
     * @param context The [ProcessingContext]
     */
    override fun parse(value: String?, into: SolrInputDocument, context: ProcessingContext) {
        if (value.isNullOrEmpty()) return

        /* Read path - apply Regex search/replace if needed. */
        val actualPath = if (this.search != null && this.replace != null) {
            value.trim().replace(this.search, this.replace)
        } else {
            value.trim()
        }

        /* Without a source directory nothing confines the path, which comes from the delivered data; such a mapping loads no images. */
        if (this.source.isNullOrBlank()) {
            if (!this.missingSourceReported) {
                this.missingSourceReported = true
                context.log(JobLog(context.jobId, into.uuidOrNull(), null, JobLogContext.RESOURCE, JobLogLevel.WARNING, "Images for field '${this.mapping.destination}' are not loaded: the mapping has no 'source' parameter (the directory that image paths must be inside of)."))
            }
            return
        }

        /* Parse path. The record's path must stay inside the source directory (an absolute or '..' path would otherwise escape). */
        val base = Paths.get(this.source).toAbsolutePath().normalize()
        val path = base.resolve(actualPath).toAbsolutePath().normalize()
        if (!path.startsWith(base)) {
            context.log(JobLog(context.jobId, into.uuidOrNull(), null, JobLogContext.RESOURCE, JobLogLevel.WARNING, "Refused image path '$actualPath': it points outside the configured source directory."))
            return
        }

        /* Read file. */
        if (this.mapping.multiValued) {
            into.addField(this.mapping.destination, FileImageProvider(into.uuidOrNull(), path, context))
        } else {
            into.setField(this.mapping.destination, FileImageProvider(into.uuidOrNull(), path, context))
        }
    }
}