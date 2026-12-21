package ch.pontius.kiar.ingester.processors.transformers

import ch.pontius.kiar.api.model.config.image.ImageDeployment
import ch.pontius.kiar.api.model.config.image.ImageFormat
import ch.pontius.kiar.api.model.config.image.ImageFormat.JPEG
import ch.pontius.kiar.api.model.config.image.ImageFormat.PNG
import ch.pontius.kiar.api.model.job.JobLog
import ch.pontius.kiar.api.model.job.JobLogContext
import ch.pontius.kiar.api.model.job.JobLogLevel
import ch.pontius.kiar.ingester.media.MediaProvider
import ch.pontius.kiar.ingester.parsing.values.images.checkImageSources
import ch.pontius.kiar.ingester.processors.ProcessingContext
import ch.pontius.kiar.ingester.processors.sources.Source
import ch.pontius.kiar.ingester.solrj.*
import ch.pontius.kiar.utilities.ImageHandler
import com.sksamuel.scrimage.nio.ImageWriter
import com.sksamuel.scrimage.nio.JpegWriter
import com.sksamuel.scrimage.nio.PngWriter
import io.github.oshai.kotlinlogging.KLogger
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import org.apache.solr.common.SolrInputDocument
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.*

/** The [KLogger] instance for [ImageDeployment]. */
private val logger: KLogger = KotlinLogging.logger {}

/**
 * The file name of the [counter]-th image (from 1) of the object [uuid], with the extension of the [format] it is
 * written in: `<uuid>_NNN.jpg` or `<uuid>_NNN.png`.
 */
internal fun deployedImageName(uuid: String, counter: Int, format: ImageFormat): String = when (format) {
    JPEG -> "${uuid}_%03d.jpg".format(counter)
    PNG -> "${uuid}_%03d.png".format(counter)
}

/**
 * Checks that the target folder of an image deployment exists and that this process can write to it.
 *
 * Called when a job starts, so that a missing, read-only or foreign-owned target fails the job before its first
 * document instead of image by image during the job (doc/specs/62-published-docker-image.md, R6).
 *
 * @param deployment The image deployment configuration to check.
 * @return The deployment's target folder.
 * @throws IllegalArgumentException If the folder does not exist or is not writable.
 */
internal fun checkDeploymentTarget(deployment: ImageDeployment): Path {
    val deployTo = Paths.get(deployment.path)
    require(Files.isDirectory(deployTo)) { "Directory $deployTo of image deployment '${deployment.name}' does not exist" }
    require(Files.isWritable(deployTo)) { "Directory $deployTo of image deployment '${deployment.name}' is not writable" }
    return deployTo
}

/**
 * A [Transformer] to operates on [SolrInputDocument]s, extracts raw image files, obtains a smaller preview and stores it.
 *
 * The [SolrInputDocument] is updated to contain the path to the new file.
 *
 * @author Ralph Gasser
 * @version 1.7.0
 */
class ImageDeployment(override val input: Source<SolrInputDocument>): Transformer<SolrInputDocument, SolrInputDocument> {
    /**
     * Returns a [Flow] of this [ImageDeployment].
     */
    override fun toFlow(context: ProcessingContext): Flow<SolrInputDocument> {
        /* Obtain deployment configurations; Skip everything, if configuration is missing. */
        val deployments = context.jobTemplate.config?.deployments ?: emptyList()
        if (deployments.isEmpty()) {
            logger.warn { "No image deployment configurations were found." }
            return this.input.toFlow(context)
        }

        /* An image file mapping without a source directory loads no images; fail now rather than deploy nothing. */
        context.jobTemplate.mapping?.let { checkImageSources(it) }

        /* The temporary directory to deploy images to. */
        val writers = mutableMapOf<ImageDeployment, ImageWriter>()
        for (deployment in deployments) {
            val deployTo = checkDeploymentTarget(deployment)

            /* Create the necessary directories (a test run writes nothing, so it must not touch the deployment folders). */
            if (!context.test) {
                Files.createDirectories(deployTo.resolve(context.jobTemplate.participantName).resolve(deployment.name))
                Files.createDirectories(deployTo.resolve(context.jobTemplate.participantName).resolve("${deployment.name}~tmp"))
            }

            /* Prepare writers. */
            writers[deployment] = when (deployment.format) {
                JPEG -> JpegWriter.Default
                PNG -> PngWriter.MaxCompression
            }
        }

        /* Return flow for image deployment. */
        return this.input.toFlow(context).onEach {
            if (it.has(Field.RAW)) {
                /* The UUID becomes part of the image file name; a string mapping can supply arbitrary text, so insist on an actual UUID. */
                val uuid = it.uuid()
                if (runCatching { UUID.fromString(uuid) }.isFailure) {
                    context.log(JobLog(context.jobId, null, null, JobLogContext.RESOURCE, JobLogLevel.WARNING, "Skipping image deployment for document '$uuid': not a valid UUID."))
                    it.setField(Field.IMAGECOUNT, 0)
                    return@onEach
                }

                val providers = LinkedList(it.getAll<MediaProvider.Image>(Field.RAW))
                var counter = 1
                for (provider in providers) {
                    val original = provider.open() ?: continue
                    for (deployment in deployments) {
                        val imageName = deployedImageName(it.uuid(), counter, deployment.format)
                        val deployTo = Paths.get(deployment.path)
                        val actual = deployTo.resolve(context.jobTemplate.participantName).resolve(deployment.name).resolve(imageName)
                        val tmp = deployTo.resolve(context.jobTemplate.participantName).resolve("${deployment.name}~tmp").resolve(imageName)
                        logger.info {"Deploying image '$imageName' (jobId = ${context.jobId}, docId = ${it.uuid()})." }

                        /* Check size of image. If it's too small, issue a warning; otherwise, resize it. */
                        val resized = when {
                            original.width < deployment.maxSize && original.height < deployment.maxSize -> {
                                context.log(JobLog(null, it.uuid(), null, JobLogContext.RESOURCE, JobLogLevel.WARNING, "Image is smaller than specified maximum size (max = ${deployment.maxSize}, w = ${original.width}, h = ${original.height})."))
                                original
                            }
                            original.width > deployment.maxSize -> original.scaleToWidth(deployment.maxSize)
                            else ->  original.scaleToHeight(deployment.maxSize)
                        }

                        /* Perform conversion. */
                        if (context.test || ImageHandler.store(resized, original.metadata, writers[deployment]!!, tmp)) {
                            if (deployment.server == null) {
                                it.addField(deployment.name, deployTo.relativize(actual).toString())
                            } else {
                                it.addField(deployment.name, "${deployment.server}${deployTo.relativize(actual)}")
                            }
                            it.addField("${deployment.name}height_", resized.height)
                            it.addField("${deployment.name}width_", resized.width)
                        } else {
                            context.log(JobLog(context.jobId, it.uuid(), null, JobLogContext.RESOURCE, JobLogLevel.WARNING, "Failed to create preview image for document."))
                        }
                    }

                    /* Increment counter. */
                    counter += 1
                }
                it.setField(Field.IMAGECOUNT, counter - 1)
            } else {
                it.setField(Field.IMAGECOUNT, 0)
            }
        }.onCompletion { e ->
            /* A test run never writes images, so there is nothing to finalise; swapping in the (empty) staging folder would delete the live images. */
            if (context.test) {
                return@onCompletion
            }
            for (deployment in deployments) {
                try {
                    val dst = Paths.get(deployment.path).resolve(context.jobTemplate.participantName).resolve(deployment.name)
                    val tmp = Paths.get(deployment.path).resolve(context.jobTemplate.participantName).resolve("${deployment.name}~tmp")
                    val bak = Paths.get(deployment.path).resolve(context.jobTemplate.participantName).resolve("${deployment.name}~bak")
                    if (e != null || context.aborted) {
                        /* Case 1: Cleanup after error or abort; the live images stay untouched. */
                        Files.walk(tmp).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                    } else {
                        /* Case 2: Finalisation */
                        if (Files.exists(dst)) {
                            if (Files.exists(bak)) Files.walk(bak).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                            Files.move(dst, bak, StandardCopyOption.ATOMIC_MOVE)
                            Files.move(tmp, dst, StandardCopyOption.ATOMIC_MOVE)
                            Files.walk(bak).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
                        } else {
                            Files.move(tmp, dst, StandardCopyOption.ATOMIC_MOVE)
                        }
                    }
                } catch (e: Throwable) {
                    context.log(JobLog(context.jobId, null, null, JobLogContext.RESOURCE, JobLogLevel.ERROR, "Failed to finalize image deployment due to error. Please contact the administrator."))
                    logger.error(e) { "Failed to finalize image deployment '${deployment.name}' due to exception." }
                }
            }
        }.flowOn(Dispatchers.IO)
    }
}