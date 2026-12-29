package us.myong.openhealth.api.fhir.application.command

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.api.fhir.application.*
import us.myong.openhealth.core.fhir.domain.ResourceRevision
import us.myong.openhealth.core.kernel.domain.RevisionConflict
import us.myong.openhealth.core.kernel.infrastructure.repository.Entry
import us.myong.openhealth.infrastructure.fhir.api.port.*

@Service
@Transactional
class ResourceCommand(private val records: Records) {
    fun save(access: Access, type: String, id: String?, input: ObjectNode?, match: String? = null): ObjectNode {
        val history = records.history(type)
        val delete = input == null
        val key = id ?: UUID.randomUUID().toString()
        require(ResourceRevision.logicalId.matches(key))
        val old = history.lastOrNull { it.state.id == key }
        if (id == null && old != null) throw RevisionConflict()
        if (old != null) access.authorize(old.state.owner, true)
        if (delete && old == null) throw FhirRequestException(FhirProblem.MISSING)
        val row = (input ?: old!!.json).deepCopy()
        require(!row.has("resourceType") || row.path("resourceType").asText() == type)
        require(id == null || !row.has("id") || row.path("id").asText() == id)
        row.put("resourceType", type).put("id", key)
        val owner = Types.owner(type, row)
        if (id == null && type == "Patient") access.register() else access.authorize(owner, true)
        require(!row.has("meta") || row["meta"].isObject)
        val meta = row.withObject("/meta")
        val bodyVersion = if (id != null && !delete && meta.has("versionId")) meta["versionId"].asText().toInt() else null
        val expected = match?.removePrefix("W/")?.removeSurrounding("\"")?.toInt() ?: bodyVersion
        if (bodyVersion != null && expected != bodyVersion) throw RevisionConflict()
        if (old == null && expected != null) throw RevisionConflict()
        val next = old?.state?.next(owner, expected, delete) ?: ResourceRevision(key, owner, 1, false)
        val now = Instant.now().toString()
        meta.put("versionId", next.revision.toString()).put("lastUpdated", now)
        if (type == "DocumentReference" && old == null) meta.putArray("profile")
            .add("http://www.hl7korea.or.kr/fhir/krcore/StructureDefinition/krcore-documentreference")
        records.parse(row)
        val method = if (delete) "Delete" else if (old != null) "Update" else "Create"
        records.journal.append("r4:$type", history.size + 1, Entry(access.actor, method, UUID.randomUUID().toString(),
            byteArrayOf(), records.mapper.writeValueAsBytes(row), now))
        return row
    }

    fun bundle(access: Access, body: ObjectNode): ObjectNode {
        require(body.path("resourceType").asText() == "Bundle" && body.path("entry").isArray && body["entry"].size() <= 200)
        val result = records.mapper.createObjectNode().put("resourceType", "Bundle").put("type", "transaction-response")
        val entries = result.putArray("entry")
        val refs = mutableMapOf<String, String>()
        val plans = body["entry"].map { entry ->
            val request = entry.path("request")
            val op = request.path("method").asText("POST")
            val row = entry.get("resource") as? ObjectNode
            val url = request.path("url").asText(row?.path("resourceType")?.asText() ?: "").trimStart('/').split('/')
            val type = Types.resolve(url.first())
            require(op in setOf("POST","PUT","DELETE") && url.size == if (op == "POST") 1 else 2)
            require((op == "DELETE") == (row == null))
            // A transaction POST always gets a fresh server ID, even when the client supplied one.
            val id = url.getOrNull(1) ?: UUID.randomUUID().toString().also { row?.remove("id") }
            require(ResourceRevision.logicalId.matches(id))
            if (entry.has("fullUrl")) require(refs.put(entry["fullUrl"].asText(), "$type/$id") == null)
            Plan(op, type, id, row, request.get("ifMatch")?.asText())
        }
        fun resolve(node: JsonNode) {
            if (node is ObjectNode && node.has("reference")) {
                val ref = node["reference"].asText()
                refs[ref]?.let { node.put("reference", it) }
                require(!node["reference"].asText().startsWith("urn:uuid:"))
            }
            if (node.isContainerNode) node.forEach { resolve(it) }
        }
        val scoped = access.forRegistration(plans.filter { it.op == "POST" && it.type == "Patient" }
            .map { it.id }.toSet())
        plans.forEach { plan ->
            plan.row?.let(::resolve)
            if (plan.op == "POST" && records.history(plan.type).any { it.state.id == plan.id }) throw RevisionConflict()
            save(scoped, plan.type, plan.id, plan.row, plan.match)
            entries.addObject().putObject("response").put("status", when (plan.op) {
                "POST" -> "201"
                "DELETE" -> "204"
                else -> "200"
            }).put("location", "${plan.type}/${plan.id}")
        }
        return result
    }

    private data class Plan(val op: String, val type: String, val id: String, val row: ObjectNode?, val match: String?)
}
