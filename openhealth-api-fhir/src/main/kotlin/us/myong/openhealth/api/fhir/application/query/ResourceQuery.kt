package us.myong.openhealth.api.fhir.application.query

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import org.hl7.fhir.r4.model.Bundle
import org.hl7.fhir.r4.model.Resource
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.util.UriUtils
import us.myong.openhealth.api.fhir.application.*
import us.myong.openhealth.core.fhir.domain.ResourceRevision
import us.myong.openhealth.infrastructure.fhir.api.port.*

internal fun JsonNode.coding() = path("coding").firstOrNull() ?: path("coding")
internal fun JsonNode.date(): String = listOf("/effectiveDateTime","/effectivePeriod/start","/onsetDateTime",
    "/period/start","/recordedDate","/authoredOn","/date","/started","/created","/issued","/meta/lastUpdated")
    .firstNotNullOfOrNull { at(it).textValue() }.orEmpty()

private fun matchesCode(node: JsonNode, term: String): Boolean = when {
    node.isArray -> node.any { matchesCode(it, term) }
    node.has("coding") -> matchesCode(node["coding"], term)
    node.isObject -> {
        val code = node.path("code").asText(node.path("value").asText())
        code == term.substringAfter('|') && ('|' !in term || node.path("system").asText() == term.substringBefore('|'))
    }
    else -> node.asText() == term
}

private fun name(row: JsonNode): String {
    val value = row.path("name")
    if (value.isTextual) return value.asText()
    return value.joinToString(" ") { n -> listOf(n.path("text").asText(), n.path("family").asText(),
        n.path("given").joinToString(" ") { it.asText() }).joinToString(" ") }
}

private data class Cursor(val fingerprint: String, val offset: Int, val expiry: Instant)

@Service
@Transactional(readOnly = true)
class ResourceQuery(private val records: Records) {
    private val pages = object : LinkedHashMap<String, Cursor>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cursor>) = size > 10000
    }

    fun read(access: Access, type: String, id: String, revision: String?): Resource {
        require(ResourceRevision.logicalId.matches(id))
        val record = records.history(type).lastOrNull { it.state.id == id &&
            (revision == null || revision == it.state.revision.toString()) && access.visible(it.state.owner) }
            ?: throw FhirRequestException(FhirProblem.MISSING)
        if (record.state.removed) throw FhirRequestException(FhirProblem.DELETED)
        return records.parse(record.json)
    }

    fun search(access: Access, type: String, params: Map<String,String>): Bundle {
        val p = params.filterKeys { it !in setOf("_pretty", "_format") }
        require(p.keys.all { it in setOf("patient", "patientId", "subject", "name", "identifier", "_id", "_count",
            "page", "pageSize", "limit", "offset", "_cursor", "start", "startDate", "end", "endDate", "date",
            "code", "category", "status", "source", "type", "relationship", "sortBy", "sort", "order", "sortOrder",
            "perCodeLimit", "_sort") })
        val owner = listOfNotNull(p["patient"], p["patientId"], p["subject"]).map { it.removePrefix("Patient/") }.distinct()
        require(owner.size <= 1)
        val patient = owner.firstOrNull()
        if (patient != null) access.authorize(patient)
        val from = p["start"] ?: p["startDate"]
        val until = p["end"] ?: p["endDate"]
        val limit = (p["_count"] ?: p["pageSize"] ?: p["limit"] ?: "50").toInt()
        require(limit in 0..1000)
        val filtered = records.current(type, access).filter { row ->
            val date = row.date()
            (patient == null || Types.owner(type, row) == patient) &&
                (p["_id"] == null || row["id"].asText() == p["_id"]) &&
                (p["name"]?.let { name(row).contains(it, true) } ?: true) &&
                (p["identifier"]?.let { matchesCode(row.path("identifier"), it) } ?: true) &&
                (p["date"]?.let { date.startsWith(it) } ?: true) &&
                (from == null || date >= from) && (until == null || date.take(until.length) <= until) &&
                (p["source"]?.let { it == row.at("/meta/source").asText() || it == row.path("source").asText() } ?: true) &&
                listOf("category","code","status","relationship","type").all { key ->
                    val param = p[key]
                    param == null || matchesCode(when {
                        key == "status" && row.has("clinicalStatus") -> row["clinicalStatus"]
                        key == "code" && row.has("medicationCodeableConcept") -> row["medicationCodeableConcept"]
                        else -> row.path(key)
                    }, param)
                }
        }
        val sort = p["_sort"] ?: p["sortBy"] ?: p["sort"] ?: "created_at"
        val ascending = if ("_sort" in p) !sort.startsWith('-') else (p["order"] ?: p["sortOrder"]).equals("asc", true)
        val comparator = compareBy<ObjectNode> { row -> when (sort.removePrefix("-")) {
            "id", "_id" -> row["id"].asText()
            "name" -> name(row)
            "code" -> row.path("code").coding().path("code").asText()
            "date", "effective_date", "recorded_at" -> row.date()
            else -> row.at("/meta/lastUpdated").asText()
        } }.thenBy { it["id"].asText() }
        val perCode = p["perCodeLimit"]?.toInt()?.also { require(it > 0) }
        val counts = mutableMapOf<String,Int>()
        val rows = filtered.sortedWith(if (ascending) comparator else comparator.reversed()).filter {
            perCode == null || counts.merge(it.path("code").coding().path("code").asText(), 1, Int::plus)!! <= perCode
        }
        val stable = p - "_cursor"
        val binding = records.mapper.writeValueAsBytes(listOf(access.actor, type, stable.toSortedMap(),
            rows.map { listOf(it["id"].asText(), it.at("/meta/versionId").asText()) }))
        val fingerprint = java.util.Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(binding))
        val offset = p["_cursor"]?.let { token ->
            synchronized(pages) { pages[token] }?.takeIf { it.fingerprint == fingerprint && it.expiry.isAfter(Instant.now()) }
                ?.offset ?: throw FhirRequestException(FhirProblem.INVALID)
        } ?: p["offset"]?.toInt() ?: Math.multiplyExact(((p["page"] ?: "1").toInt() - 1), limit)
        require(offset >= 0)
        fun link(q: Map<String,String>) = "/api/fhir/$type" + if (q.isEmpty()) "" else
            q.entries.joinToString("&", prefix = "?") { (key, value) -> key + "=" + UriUtils.encode(value, Charsets.UTF_8) }
        val result = Bundle().setType(Bundle.BundleType.SEARCHSET).setTotal(rows.size)
        result.addLink().setRelation("self").url = link(p)
        val selected = rows.drop(offset).take(limit)
        if (limit > 0 && offset + selected.size < rows.size) {
            val token = UUID.randomUUID().toString()
            synchronized(pages) { pages[token] = Cursor(fingerprint, offset + selected.size, Instant.now().plusSeconds(300)) }
            result.addLink().setRelation("next").url = link(stable + ("_cursor" to token))
        }
        selected.forEach {
            val entry = result.addEntry().setFullUrl("/api/fhir/$type/" + it["id"].asText()).setResource(records.parse(it))
            entry.search.mode = Bundle.SearchEntryMode.MATCH
        }
        return result
    }
}
