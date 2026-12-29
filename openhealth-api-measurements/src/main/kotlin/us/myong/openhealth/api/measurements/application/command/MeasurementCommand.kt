package us.myong.openhealth.api.measurements.application.command

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.api.measurements.application.*
import us.myong.openhealth.core.kernel.infrastructure.repository.Entry
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal
import us.myong.openhealth.core.measurements.domain.*

@Service
@Transactional
class MeasurementCommand(private val journal: Journal, private val mapper: ObjectMapper) {
    fun execute(member: Member, method: String, id: String, body: JsonNode): Map<String, String> {
        val events = journal.load(member.stream)
        val book = MeasurementBook(events, mapper)
        val now = Instant.now()
        fun text(key: String) = body.get(key)?.takeUnless { it.isNull }?.also { require(it.isTextual) }?.asText()
        val result = when (method) {
            "Defined" -> MeasurementType(MeasurementTypeId(UUID.randomUUID()), text("name").orEmpty(),
                text("unit").orEmpty(), now).row(member.patient)
            "Edited" -> book.type(id).edit(text("name"), text("unit")).row(member.patient)
            "Removed" -> (book.types[id] ?: throw Missing("Measurement type not found")).row(member.patient)
            "Measured" -> {
                val value = body.path("value").asText().takeIf { it.length <= 64 }?.toBigDecimalOrNull()
                    ?: throw IllegalArgumentException("value required")
                val item = book.type(id).measure(value, text("measuredAt")?.let(Instant::parse) ?: now, now)
                mapOf("id" to item.id.toString(), "patient_fhir_id" to member.patient, "type_id" to id,
                    "value" to item.value.toPlainString(), "measured_at" to item.measured.toString(), "created_at" to now.toString())
            }
            else -> error("Unknown command")
        }
        journal.append(member.stream, events.size + 1, Entry(member.actor, method, UUID.randomUUID().toString(),
            byteArrayOf(), mapper.writeValueAsBytes(result), now.toString()))
        return result
    }
}
