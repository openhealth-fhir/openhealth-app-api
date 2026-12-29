package us.myong.openhealth.api.fhir.application.query

import com.fasterxml.jackson.databind.JsonNode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.api.fhir.application.*
import us.myong.openhealth.infrastructure.fhir.api.port.*

private fun JsonNode.instant() = runCatching { Instant.parse(date()) }.getOrNull()
    ?: runCatching { LocalDate.parse(date()).atStartOfDay().toInstant(ZoneOffset.UTC) }.getOrNull()
private fun JsonNode.amount() = path("total").firstOrNull()?.at("/amount/value")?.decimalValue() ?: java.math.BigDecimal.ZERO
private fun JsonNode.concept(key: String) = path(key).coding().let { it.path("display").asText(it.path("code").asText()) }
private fun JsonNode.metric() = concept("code").ifEmpty { "unknown" }
private fun JsonNode.unit() = at("/valueQuantity/unit").asText()
private fun JsonNode.category(code: String) = path("category").any { c -> c.path("coding").any { it.path("code").asText() == code } }

@Service
@Transactional(readOnly = true)
class HealthQuery(private val records: Records) {
    fun patient(access: Access, requested: String?): String {
        if (requested != null) access.authorize(requested)
        return records.current("Patient", access).map { it["id"].asText() }.firstOrNull { requested == null || it == requested }
            ?: throw FhirRequestException(FhirProblem.MISSING)
    }

    private fun rows(access: Access, id: String, type: String) =
        records.current(type, access).filter { Types.owner(type, it) == id }.sortedByDescending { it.instant() }

    private fun observations(access: Access, id: String, from: Instant) = rows(access, id, "Observation")
        .filter { it.at("/valueQuantity/value").isNumber && it.has("effectiveDateTime") && it.instant()?.let { t -> t >= from } == true }

    private fun metrics(rows: List<JsonNode>, summary: Boolean): Map<String, Map<String, Any>> {
        // Values expressed in different units must not be combined under one display label.
        val units = rows.groupBy { it.metric() }.mapValues { (_, items) -> items.map { it.unit() }.distinct() }
        return rows.groupBy { if (units.getValue(it.metric()).size == 1) it.metric() else "${it.metric()} [${it.unit()}]" }
            .mapValues { (_, items) ->
                val numbers = items.map { it.at("/valueQuantity/value").decimalValue() }
                val sum = numbers.fold(java.math.BigDecimal.ZERO, java.math.BigDecimal::add)
                val average = sum.divide(numbers.size.toBigDecimal(), java.math.MathContext.DECIMAL128)
                val common = mapOf("count" to numbers.size, "unit" to items.first().unit(),
                    "min" to numbers.min(), "max" to numbers.max())
                if (summary) common + mapOf("latest" to numbers.first(), "average" to average)
                else common + mapOf("avg" to average, "sum" to sum)
            }
    }

    fun stats(access: Access, id: String, period: String): List<Map<String, Any>> {
        require(period in setOf("day","week","month"))
        return observations(access, id, LocalDate.now(ZoneOffset.UTC).minusYears(1).atStartOfDay().toInstant(ZoneOffset.UTC))
            .groupBy { row ->
                val day = row.instant()!!.atZone(ZoneOffset.UTC).toLocalDate()
                when (period) {
                    "month" -> day.toString().take(7)
                    "week" -> day.get(IsoFields.WEEK_BASED_YEAR).toString() + "-W" +
                        day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toString().padStart(2, '0')
                    else -> day.toString()
                }
            }.map { (key, rows) -> mapOf("period" to key, "metrics" to metrics(rows, false)) }
    }

    fun summary(access: Access, patient: String?): Map<String, Any> {
        val id = patient(access, patient)
        val now = Instant.now()
        val observations = observations(access, id, now.minus(180, ChronoUnit.DAYS))
        val vitals = observations.filter { it.category("vital-signs") && it.instant()!! >= now.minus(90, ChronoUnit.DAYS) }
        val labs = observations.filter { it.category("laboratory") }.take(50)
        val visits = rows(access, id, "ExplanationOfBenefit")
        val dates = (vitals + visits.take(10) + labs).mapNotNull { it.instant() }
        return mapOf(
            "patientId" to id,
            "period" to mapOf("start" to (dates.minOrNull() ?: now).toString(), "end" to (dates.maxOrNull() ?: now).toString()),
            "vitalSigns" to metrics(vitals, true),
            "medications" to rows(access, id, "MedicationStatement").take(20).map {
                mapOf("code" to it.path("medicationCodeableConcept").coding()["code"], "name" to it.concept("medicationCodeableConcept"),
                    "status" to it["status"], "startDate" to it.at("/effectivePeriod/start").textValue(),
                    "endDate" to it.at("/effectivePeriod/end").textValue(), "dosage" to it.at("/dosage/0/text").textValue())
            },
            "conditions" to rows(access, id, "Condition").take(20).map {
                mapOf("code" to it.path("code").coding()["code"], "name" to it.concept("code"),
                    "status" to it.path("clinicalStatus").coding()["code"], "onsetDate" to it["onsetDateTime"],
                    "abatementDate" to it["abatementDateTime"])
            },
            "recentVisits" to visits.take(10).map {
                mapOf("date" to it["created"], "provider" to it.at("/provider/display").asText("Unknown"),
                    "type" to it.path("type").coding().path("code").asText("visit"), "cost" to it.amount())
            },
            "labResults" to labs.map {
                mapOf("code" to it.path("code").coding()["code"], "name" to it.concept("code"), "unit" to it.unit(),
                    "value" to it.at("/valueQuantity/value"), "date" to it.date(),
                    "interpretation" to it.at("/interpretation/0/coding/0/code").textValue())
            },
            "totalCost" to visits.sumOf { it.amount() }
        )
    }

    fun history(access: Access, limit: Int): List<JsonNode> {
        require(limit in 0..1000)
        return access.patients.flatMap { records.journal.load("collection:$it") }
            .sortedByDescending { Instant.parse(it.timestamp) }.take(limit).map { records.mapper.readTree(it.result) }
    }

    fun code(kind: String, code: String): Any {
        val latest = records.journal.load("terminology:$kind:$code").lastOrNull()?.let { records.mapper.readTree(it.result) }
        if (latest != null && Instant.parse(latest["expiresAt"].asText()).isAfter(Instant.now())) return latest
        return if (kind == "diagnosis") mapOf("code" to code, "nameKor" to code, "cached" to false, "message" to "Code not in cache.")
        else mapOf("code" to code, "name" to code, "cached" to false,
            "message" to "Code not in cache. Use /api/collect with enrichment to populate.")
    }
}
