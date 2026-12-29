package us.myong.openhealth.api.fhir.application.command

import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.api.fhir.application.Records
import us.myong.openhealth.core.fhir.domain.ResourceRevision
import us.myong.openhealth.core.kernel.infrastructure.repository.Entry

/** Trusted imports only. No HTTP handler or automatic external lookup. */
@Service
@Transactional
class LegacyFeeds(private val records: Records) {
    fun collection(patient: String, source: String, started: Instant, completed: Instant?, status: String,
                   collected: Int, error: String?, metadata: Map<String,String>) {
        require(ResourceRevision.logicalId.matches(patient) && collected >= 0 && (completed == null || completed >= started))
        store("collection:$patient", started, mapOf("id" to UUID.randomUUID().toString(), "source" to source,
            "startedAt" to started.toString(), "completedAt" to completed?.toString(), "status" to status,
            "resourcesCollected" to collected, "errorMessage" to error, "metadata" to metadata))
    }

    fun terminology(kind: String, code: String, expires: Instant, values: Map<String,String>) {
        val fields = when (kind) {
            "diagnosis" -> setOf("nameKor", "nameEng", "category")
            "medication" -> setOf("name", "company", "ingredient", "effect", "usage")
            else -> throw IllegalArgumentException()
        }
        require(values.keys.all { it in fields } && code.isNotBlank())
        store("terminology:$kind:$code", Instant.now(), values + mapOf("code" to code, "cached" to true, "expiresAt" to expires.toString()))
    }

    private fun store(stream: String, at: Instant, data: Any) {
        records.journal.append(stream, records.journal.load(stream).size + 1, Entry("import", "Received",
            UUID.randomUUID().toString(), byteArrayOf(), records.mapper.writeValueAsBytes(data), at.toString()))
    }
}
