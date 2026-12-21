package ch.pontius.kiar.servers.oai

import ch.pontius.kiar.api.model.config.solr.ApacheSolrConfig
import ch.pontius.kiar.api.model.config.solr.CollectionType
import ch.pontius.kiar.database.config.SolrCollections
import ch.pontius.kiar.database.config.SolrConfigs
import ch.pontius.kiar.database.config.SolrConfigs.toSolrWithCredentials
import ch.pontius.kiar.ingester.parsing.xml.XmlDocumentParser
import ch.pontius.kiar.ingester.solrj.Field
import ch.pontius.kiar.ingester.solrj.uuid
import ch.pontius.kiar.servers.mapper.Formats
import ch.pontius.kiar.servers.oai.Verbs.*
import ch.pontius.kiar.solr.SolrClientProvider
import com.github.benmanes.caffeine.cache.Caffeine
import org.apache.solr.client.solrj.request.SolrQuery
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.time.Duration
import java.util.*
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory


/**
 * A simple OAI-PMH server implementation for harvesting data contained in collections.
 *
 * See [OAI-PMH Protocol](https://www.openarchives.org/OAI/openarchivesprotocol.html) for more information.
 *
 * @author Ralph Gasser
 * @version 1.2.0
 */
class OaiServer {
    companion object {
        /** The page size for the OAI endpoint. */
        const val PAGE_SIZE = 100

        /** The Solr fields that are exposed as OAI-PMH sets (see ListSets). Only these may appear in a setSpec. */
        private val SET_FIELDS = setOf(Field.INSTITUTION.solr, Field.COLLECTION.solr, Field.PARTIAL_COLLECTION.solr)

        /** Matches a setSpec of the form `field:("value")` (group 2) or `field:value` (group 3). */
        private val SET_REGEX = Regex("^([A-Za-z0-9_]+):(?:\\(\"(.*)\"\\)|([^()\"]+))$")

        /** The simple date format used for queries. */
        private val GRANULARITY_FORMAT = SimpleDateFormat("yyyy-MM-dd")

        /**
         * The datestamp of every record, and the repository's earliest datestamp (ADR-0011). Records are replaced in full
         * by every ingest (ADR-0009), so there is no meaningful change date per record.
         */
        internal const val DATESTAMP = "2024-01-01"

        /**
         * Whether the constant [DATESTAMP] lies within a harvester's `from` and `until` (inclusive, either may be
         * absent). Selective harvesting is evaluated against the datestamp the repository reports, not against any
         * content date (ADR-0011): either every record matches, or none does.
         *
         * @param from The normalised `from` date (`yyyy-MM-dd`), or null.
         * @param until The normalised `until` date (`yyyy-MM-dd`), or null.
         */
        internal fun datestampWithin(from: String?, until: String?): Boolean =
            (from == null || from <= DATESTAMP) && (until == null || DATESTAMP <= until)
    }

    /** The [DocumentBuilder] instance used by this [XmlDocumentParser]. */
    private val documentBuilder: DocumentBuilder = DocumentBuilderFactory.newInstance().newDocumentBuilder()

    /** Outstanding resumption tokens. Bounded, since clients can mint them freely. */
    private val tokens = Caffeine.newBuilder().expireAfterAccess(Duration.ofMinutes(60)).maximumSize(5000).build<String, ResumptionState>().asMap()

    /** A cache of [ApacheSolrConfig]s by collection name. Short-lived, so configuration changes take effect promptly. */
    private val collections = Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(5)).maximumSize(100).build<String, ApacheSolrConfig?> { collection ->
        transaction {
            (SolrCollections innerJoin SolrConfigs).select(SolrConfigs.columns)
                .where { (SolrCollections.name eq collection) and (SolrCollections.type eq CollectionType.OBJECT) and (SolrCollections.oai eq true)}
                .map { it.toSolrWithCredentials() }
                .firstOrNull()
        }
    }

    /** The [DateFormat] used by this [OaiServer]. */
    private val responseDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'")

    init {
        this.responseDateFormat.timeZone = TimeZone.getTimeZone("UTC")
    }

    /**
     * Handles an OAI-PMH request.
     *
     * @param collection The name of the collection to harvest.
     * @param parameters The request parameters (query parameters for GET, form parameters for POST).
     * @return [Document] representing the OAI-PMH response.
     */
    fun handle(collection: String, parameters: Map<String, String>): Document {
        /* Extract OAI verb from query parameters. */
        val verb = parameters["verb"] ?: return handleError("badVerb", "Missing verb.")
        val verbParsed = try {
            valueOf(verb.uppercase())
        } catch (_: IllegalArgumentException) {
            return handleError("badVerb", "Illegal OAI verb '${verb}'.")
        }

        /* Generate response document using OAI server. */
        return when (verbParsed) {
            IDENTIFY -> this.handleIdentify(collection)
            LISTSETS -> this.handleListSets(collection)
            LISTMETADATAFORMATS -> this.handleListMetadataFormats()
            LISTIDENTIFIERS -> this.handleListIdentifiers(collection, parameters)
            LISTRECORDS -> this.handleListRecords(collection, parameters)
            GETRECORD -> this.handleGetRecord(collection, parameters)
        }
    }

    /**
     * Handles a error during OAI-PMH processing.
     *
     * @param code The error code.
     * @param message The error message.
     * @return [Document] representing the OAI-PMH response.
     */
    /**
     * Converts a client-supplied OAI-PMH setSpec into a safe Apache Solr filter query.
     *
     * Accepted forms are `field:("value")` (as advertised by ListSets) and `field:value`, where `field` must be one of the
     * facet fields exposed as sets. The value is embedded as an escaped phrase, so no Solr query syntax can be injected.
     *
     * @param set The raw setSpec.
     * @return The filter query, or null if the setSpec is malformed or refers to an unknown field.
     */
    internal fun setToFilterQuery(set: String): String? {
        val match = SET_REGEX.matchEntire(set.trim()) ?: return null
        val field = match.groupValues[1]
        if (field !in SET_FIELDS) return null
        val value = match.groupValues[2].ifEmpty { match.groupValues[3] }.trim()
        if (value.isEmpty()) return null
        return "$field:\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
    }

    private fun handleError(code: String, message: String): Document  {
        /* Construct response document. */
        val doc = this.documentBuilder.newDocument()

        /* Root element. */
        val root = doc.createElement("OAI-PMH")
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns", "http://www.openarchives.org/OAI/2.0/")
        root.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:xsi", "http://www.w3.org/2001/XMLSchema-instance")
        root.setAttributeNS("http://www.w3.org/2001/XMLSchema-instance", "xsi:schemaLocation", "http://www.openarchives.org/OAI/2.0/ http://www.openarchives.org/OAI/2.0/OAI-PMH.xsd")
        doc.appendChild(root)

        /* Append response date. */
        root.appendChild(doc.createElement("responseDate").apply { this.textContent = this@OaiServer.responseDateFormat.format(Date()) })

        /* Append error element date. */
        root.appendChild(doc.createElement("error").apply {
            this.setAttribute("code", code)
            this.textContent = message
        })
        return doc
    }

    /**
     * Handles the OAI-PMH verb "Identify".
     *
     * @param collection Name of the collection to harvest.
     * @return [Document] representing the OAI-PMH response.
     */
    private fun handleIdentify(collection: String): Document {
        val root = this.documentBuilder.generateResponse("Identify")
        root.appendChild(root.ownerDocument.createElement("repositoryName").apply { textContent = "Kiar" })
        root.appendChild(root.ownerDocument.createElement("baseURL").apply { textContent = "https://ingest.kimnet.ch/api/$collection/oai-pmh" })
        root.appendChild(root.ownerDocument.createElement("protocolVersion").apply { textContent = "2.0" })
        root.appendChild(root.ownerDocument.createElement("adminEmail").apply { textContent = "info@kimnet.ch" })
        root.appendChild(root.ownerDocument.createElement("earliestDatestamp").apply { textContent = DATESTAMP })
        root.appendChild(root.ownerDocument.createElement("deletedRecord").apply { textContent = "no" })
        root.appendChild(root.ownerDocument.createElement("granularity").apply { textContent = "YYYY-MM-DD" })
        return root.ownerDocument
    }

    /**
     * Handles the OAI-PMH verb "ListSets".
     *
     * @return [Document] representing the OAI-PMH response.
     */
    private fun handleListSets(collection: String): Document {
        val verb = "ListSets"

        /* Prepare facet query. */
        val query = SolrQuery("*:*")
        query.addFacetField(Field.INSTITUTION.solr)
        query.addFacetField(Field.COLLECTION.solr)
        query.addFacetField(Field.PARTIAL_COLLECTION.solr)
        query.rows = 0
        query.start = 0

        /* Execute query. */
        val config = this.collections[collection] ?: throw IllegalArgumentException("Collection '$collection' not found or not configured for OAI-PMH.")
        val client = SolrClientProvider.clientForConfig(config)
        val response = client.query(collection, query)

        /* Construct response document. */
        val root = this.documentBuilder.generateResponse(verb)
        for (facet in response.facetFields) {
            for (value in facet.values) {
                if (value.count > 0) {
                    val setElement = root.ownerDocument.createElement("set")
                    setElement.appendChild(root.ownerDocument.createElement("spec").apply { textContent = "${facet.name}:(\"${value.name}\")" })
                    setElement.appendChild(root.ownerDocument.createElement("setName").apply {
                        when (facet.name) {
                            Field.INSTITUTION.solr -> textContent = "Institution: ${value.name}"
                            Field.COLLECTION.solr -> textContent = "Sammlung: ${value.name}"
                            Field.PARTIAL_COLLECTION.solr -> textContent = "Teilsammlung: ${value.name}"
                        }
                    })
                    root.appendChild(setElement)
                }
            }
        }

        return root.ownerDocument
    }

    /**
     * Handles the OAI-PMH verb "ListSets".
     *
     * @return [Document] representing the OAI-PMH response.
     */
    private fun handleListMetadataFormats(): Document {
        val verb = "ListMetadataFormats"

        /* Construct response document. */
        val root = this.documentBuilder.generateResponse(verb)
        Formats.entries.forEach { format ->
            val formatElement = root.ownerDocument.createElement("metadataFormat")
            formatElement.appendChild(root.ownerDocument.createElement("metadataPrefix").apply { textContent = format.prefix })
            formatElement.appendChild(root.ownerDocument.createElement("schema").apply { textContent = format.schema })
            formatElement.appendChild(root.ownerDocument.createElement("metadataNamespace").apply { textContent = format.namespace })
            root.appendChild(formatElement)
        }

        return root.ownerDocument
    }

    /**
     * Handles the OAI-PMH verb "ListIdentifiers".
     *
     * @param collection Name of the collection to harvest.
     * @param parameters The request parameters.
     * @return [Document] representing the OAI-PMH response.
     */
    private fun handleGetRecord(collection: String, parameters: Map<String,String>): Document {
        val identifier = parameters["identifier"] ?: return handleError("badArgument", "Missing identifier.")
        val prefix = parameters["metadataPrefix"] ?: return handleError("badArgument", "Missing metadata prefix.")
        val mapper = Formats.entries.find { it.prefix == prefix }?.toMapper() ?: return handleError("cannotDisseminateFormat", "Unsupported metadata prefix '$prefix'.")

        /* Obtain client and query for entry. */
        val config = this.collections[collection] ?: throw IllegalArgumentException("Collection '$collection' not found or not configured for OAI-PMH.")
        val client = SolrClientProvider.clientForConfig(config)
        val response = try {
            client.getById(collection, identifier) ?: return handleError("idDoesNotExist", "The provided identifier '${identifier}' does not exist.")
        } catch (_: Throwable) {
            return handleError("idDoesNotExist", "The provided identifier '${identifier}' does not exist.")
        }

        /* Generate response document. */
        val root = this.documentBuilder.generateResponse("GetRecord", prefix = mapper.format.prefix)
        val doc = root.ownerDocument

        val recordElement = doc.createElement("record")
        root.appendChild(recordElement)

        /* Create header element. */
        val headerElement = doc.createElement("header")
        headerElement.appendChild(doc.createElement("identifier").apply { textContent = response.uuid() })
        headerElement.appendChild(doc.createElement("datestamp").apply { textContent = DATESTAMP })
        recordElement.appendChild(headerElement)

        /* Map and append metadata. */
        val metadataElement = doc.createElement("metadata")
        mapper.map(metadataElement, response)
        recordElement.appendChild(metadataElement)

        return doc
    }

    /**
     * Handles the OAI-PMH verb "ListRecords".
     *
     * @param collection Name of the collection to harvest.
     * @param parameters The request parameters.
     * @return [Document] representing the OAI-PMH response.
     */
    private fun handleListRecords(collection: String, parameters: Map<String,String>): Document {
        /* Parse request. */
        val token = parameters["resumptionToken"]

        /* Determine start, set and mapper to use; a resumption token carries the complete context of the original request. */
        val state = if (token != null) {
            val resumed = this.tokens[token] ?: return handleError("badResumptionToken", "Invalid resumption token.")
            if (resumed.collection != collection) return handleError("badResumptionToken", "Resumption token does not belong to this collection.")
            resumed
        } else {
            val prefix = parameters["metadataPrefix"] ?: return handleError("badArgument", "Missing metadata prefix.")
            val mapper = Formats.entries.find { it.prefix == prefix }?.toMapper() ?: return handleError("cannotDisseminateFormat", "Unsupported metadata prefix '$prefix'.")
            ResumptionState(0, parameters["set"], mapper, collection, parameters["from"], parameters["until"])
        }
        val (start, set, mapper) = state

        /* Parse dates. */
        val from = state.from?.let {
            try {
                GRANULARITY_FORMAT.parse(it)
            } catch (_: ParseException) {
                return handleError("badArgument", "Malformed 'from'.")
            }
        }
        val until = state.until?.let {
            try {
                GRANULARITY_FORMAT.parse(it)
            } catch (_: ParseException) {
                return handleError("badArgument", "Malformed 'until'.")
            }
        }

        /* Every record has the same datestamp, so from and until select all records or none (ADR-0011). */
        if (!datestampWithin(from?.let { GRANULARITY_FORMAT.format(it) }, until?.let { GRANULARITY_FORMAT.format(it) })) {
            return handleError("noRecordsMatch", "No records match the query.")
        }

        /* Prepare Apache Solr query. */
        val query = SolrQuery("*:*")
        if (set != null) {
            query.addFilterQuery(setToFilterQuery(set) ?: return handleError("badArgument", "Unknown or malformed set '$set'."))
        }

        query.start = start
        query.rows = PAGE_SIZE

        /* Execute query. */
        val config = this.collections[collection] ?: throw IllegalArgumentException("Collection '$collection' not found or not configured for OAI-PMH.")
        val client = SolrClientProvider.clientForConfig(config)
        val response = client.query(collection, query)

        /* Construct response document. */
        val root = this.documentBuilder.generateResponse("ListRecords", prefix = mapper.format.prefix, from = from, until = until, set = set)
        val doc = root.ownerDocument

        /* Process results. */
        for (document in response.results) {
            val recordElement = doc.createElement("record")
            root.appendChild(recordElement)

            val headerElement = doc.createElement("header")
            recordElement.appendChild(headerElement)

            /* Create header element. */
            headerElement.appendChild(doc.createElement("identifier").apply { textContent = document.uuid() })
            headerElement.appendChild(doc.createElement("datestamp").apply { textContent = DATESTAMP })
            recordElement.appendChild(headerElement)

            /* Map and append metadata. */
            val metadataElement = doc.createElement("metadata")
            mapper.map(metadataElement, document)
            recordElement.appendChild(metadataElement)
        }

        /* If there are more documents to return, include a resumptionToken. */
        val lastElement = start + PAGE_SIZE
        if (response.results.numFound > lastElement) {
            /* Update resumption token. */
            val newToken = UUID.randomUUID().toString()
            this.tokens[newToken] = state.copy(start = lastElement)

            /* Include new token in response. */
            val resumptionTokenElement = doc.createElement("resumptionToken")
            resumptionTokenElement.setAttribute("completeListSize", "${response.results.numFound}")
            resumptionTokenElement.setAttribute("cursor", "$start")
            resumptionTokenElement.appendChild(doc.createTextNode(newToken))
            root.appendChild(resumptionTokenElement)
        }

        /* Store resumption token. */
        return doc
    }

    /**
     * Handles the OAI-PMH verb "ListIdentifiers".
     *
     * @param collection Name of the collection to harvest.
     * @param parameters The request parameters.
     * @return [Document] representing the OAI-PMH response.
     */
    private fun handleListIdentifiers(collection: String, parameters: Map<String,String>): Document {
        /* Parse request. */
        val token = parameters["resumptionToken"]

        /* Determine start, set and mapper to use; a resumption token carries the complete context of the original request. */
        val state = if (token != null) {
            val resumed = this.tokens[token] ?: return handleError("badResumptionToken", "Invalid resumption token.")
            if (resumed.collection != collection) return handleError("badResumptionToken", "Resumption token does not belong to this collection.")
            resumed
        } else {
            val prefix = parameters["metadataPrefix"] ?: return handleError("badArgument", "Missing metadata prefix.")
            val mapper = Formats.entries.find { it.prefix == prefix }?.toMapper() ?: return handleError("cannotDisseminateFormat", "Unsupported metadata prefix '$prefix'.")
            ResumptionState(0, parameters["set"], mapper, collection, parameters["from"], parameters["until"])
        }
        val (start, set, mapper) = state

        /* Parse optional start and end date. */
        val from = state.from?.let {
            try {
                GRANULARITY_FORMAT.parse(it)
            } catch (_: ParseException) {
                return handleError("badArgument", "Malformed 'from'.")
            }
        }
        val until = state.until?.let {
            try {
                GRANULARITY_FORMAT.parse(it)
            } catch (_: ParseException) {
                return handleError("badArgument", "Malformed 'until'.")
            }
        }

        /* Every record has the same datestamp, so from and until select all records or none (ADR-0011). */
        if (!datestampWithin(from?.let { GRANULARITY_FORMAT.format(it) }, until?.let { GRANULARITY_FORMAT.format(it) })) {
            return handleError("noRecordsMatch", "No records match the query.")
        }

        /* Prepare Apache Solr query. */
        val query = SolrQuery("*:*")
        if (set != null) {
            query.addFilterQuery(setToFilterQuery(set) ?: return handleError("badArgument", "Unknown or malformed set '$set'."))
        }
        query.addField("uuid")
        query.start = start
        query.rows = PAGE_SIZE

        /* Execute query. */
        val config = this.collections[collection] ?: throw IllegalArgumentException("Collection '$collection' not found or not configured for OAI-PMH.")
        val client = SolrClientProvider.clientForConfig(config)
        val response = client.query(collection, query)
        if (response.results.numFound == 0L) {
            return handleError("noRecordsMatch", "No records match the query.")
        }

        /* Construct response document. */
        val root = this.documentBuilder.generateResponse("ListIdentifiers", prefix = mapper.format.prefix, from = from, until = until, set = set)
        val doc = root.ownerDocument

        /* Process results. */
        for (document in response.results) {
            val recordElement = doc.createElement("record")
            root.appendChild(recordElement)

            val headerElement = doc.createElement("header")
            recordElement.appendChild(headerElement)

            val identifierElement = doc.createElement("identifier")
            headerElement.appendChild(identifierElement)
            identifierElement.appendChild(doc.createTextNode(document.uuid()))
        }

        /* If there are more documents to return, include a resumptionToken. */
        val lastElement = start + PAGE_SIZE
        if (response.results.numFound > lastElement) {
            /* Update resumption token. */
            val newToken = UUID.randomUUID().toString()
            this.tokens[newToken] = state.copy(start = lastElement)

            /* Include new token in response. */
            val resumptionTokenElement = doc.createElement("resumptionToken")
            resumptionTokenElement.setAttribute("completeListSize", "${response.results.numFound}")
            resumptionTokenElement.setAttribute("cursor", "$start")
            resumptionTokenElement.appendChild(doc.createTextNode(newToken))
            root.appendChild(resumptionTokenElement)
        }

        /* Store resumption token. */
        return doc
    }

    /**
     * Generates an empty OAI-PMH response document.
     *
     * @param verb The OAI-PMH verb.
     * @return [Pair] of [Document] and root [Element]
     */
    private fun DocumentBuilder.generateResponse(verb: String, prefix: String? = null, set: String? = null, from: Date? = null, until: Date? = null):Element {
        /* Construct response document. */
        val doc = this.newDocument()

        /* Root element. */
        val rootElement = doc.createElement("OAI-PMH")
        rootElement.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns", "http://www.openarchives.org/OAI/2.0/")
        rootElement.setAttributeNS("http://www.w3.org/2000/xmlns/", "xmlns:xsi", "http://www.w3.org/2001/XMLSchema-instance")
        rootElement.setAttributeNS("http://www.w3.org/2001/XMLSchema-instance", "xsi:schemaLocation", "http://www.openarchives.org/OAI/2.0/ http://www.openarchives.org/OAI/2.0/OAI-PMH.xsd")
        doc.appendChild(rootElement)

        /* Append response date. */
        val responseDate = doc.createElement("responseDate")
        responseDate.textContent = this@OaiServer.responseDateFormat.format(Date())
        rootElement.appendChild(responseDate)

        /* Append response date. */
        val request = doc.createElement("request")
        request.setAttribute("verb", verb)
        if (prefix != null) {
            request.setAttribute("metadataPrefix", prefix)
        }
        if (set != null) {
            request.setAttribute("set", set)
        }
        if (from != null) {
            request.setAttribute("from", GRANULARITY_FORMAT.format(from))
        }
        if (until != null) {
            request.setAttribute("until", GRANULARITY_FORMAT.format(until))
        }
        rootElement.appendChild(request)

        /* Verb element. */
        val verbElement = doc.createElement(verb)
        rootElement.appendChild(verbElement)

        return verbElement
    }
}