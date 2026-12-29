package us.myong.openhealth.api.fhir.application

import ca.uhn.fhir.context.FhirContext
import ca.uhn.fhir.parser.StrictErrorHandler
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import org.hl7.fhir.r4.model.Resource
import org.springframework.stereotype.Component
import us.myong.openhealth.core.fhir.domain.ResourceRevision
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal

@Component
class Records(val journal: Journal, val mapper: ObjectMapper) {
    private val context = FhirContext.forR4Cached()
    fun parse(row: JsonNode): Resource =
        context.newJsonParser().setParserErrorHandler(StrictErrorHandler()).parseResource(row.toString()) as Resource

    fun history(type: String): List<Record> = journal.load("r4:$type").map {
        val row = mapper.readTree(it.result) as ObjectNode
        val state = ResourceRevision(row.path("id").asText(), Types.owner(type, row),
            row.at("/meta/versionId").asInt(), it.method == "Delete")
        Record(state, row)
    }

    fun current(type: String, access: Access) = history(type).associateBy { it.state.id }.values
        .filter { !it.state.removed && access.visible(it.state.owner) }.map { it.json }
}
