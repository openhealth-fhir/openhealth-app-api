package us.myong.openhealth.api.measurements.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.UUID
import org.springframework.security.oauth2.jwt.Jwt
import us.myong.openhealth.core.kernel.infrastructure.repository.Entry
import us.myong.openhealth.core.measurements.domain.*

class Missing(val detail: String) : RuntimeException()

class Member(jwt: Jwt, key: String) {
    val actor = jwt.subject?.takeIf(String::isNotBlank) ?: throw Missing("Member not found")
    val patient = ((jwt.claims["measurement_members"] as? Map<*, *>)?.get(key) as? String)
        ?.takeIf { it.matches(Regex("[A-Za-z0-9.-]{1,64}")) } ?: throw Missing("Member not found")
    val stream = "measurements:$patient"
}

class MeasurementBook(events: List<Entry>, mapper: ObjectMapper) {
    val types = mutableMapOf<String, MeasurementType>()
    val values = mutableMapOf<String, MutableList<JsonNode>>()

    init {
        events.forEach { event ->
            val row = mapper.readTree(event.result)
            val id = row.path("id").asText()
            when (event.method) {
                "Defined", "Edited" -> types[id] = MeasurementType(MeasurementTypeId(UUID.fromString(id)),
                    row["name"].asText(), row["unit"].asText(), Instant.parse(row["created_at"].asText()))
                "Removed" -> {
                    types.remove(id)
                    values.remove(id)
                }
                "Measured" -> values.getOrPut(row["type_id"].asText()) { mutableListOf() }.add(row)
                else -> error("Unknown measurement event")
            }
        }
    }

    fun type(id: String) = types[id] ?: throw Missing("Type not found")
}

fun MeasurementType.row(patient: String) = mapOf("id" to id.value.toString(), "name" to name,
    "unit" to unit, "patient_fhir_id" to patient, "created_at" to created.toString())
