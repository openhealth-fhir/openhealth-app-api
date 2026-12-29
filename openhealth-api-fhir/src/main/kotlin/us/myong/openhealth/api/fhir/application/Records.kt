package us.myong.openhealth.api.fhir.application

import ca.uhn.fhir.context.FhirContext
import ca.uhn.fhir.parser.StrictErrorHandler
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import org.hl7.fhir.r4.model.Resource
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component
import us.myong.openhealth.core.fhir.domain.ResourceRevision
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal
import us.myong.openhealth.infrastructure.fhir.api.port.FhirProblem
import us.myong.openhealth.infrastructure.fhir.api.port.FhirRequestException

object Types {
    val directory = setOf("Organization", "Practitioner", "Location")
    val patientField = setOf("Immunization", "RelatedPerson", "FamilyMemberHistory", "ExplanationOfBenefit", "AllergyIntolerance")
    val names = directory + patientField + setOf("Patient", "Observation", "Condition", "DiagnosticReport",
        "MedicationStatement", "MedicationRequest", "ImagingStudy", "Encounter", "CarePlan", "DocumentReference",
        "Procedure", "ServiceRequest", "CareTeam", "Goal")
    private val aliases = names.associateBy { it.lowercase() } + mapOf(
        "observations" to "Observation", "medication" to "MedicationStatement", "medications" to "MedicationStatement",
        "conditions" to "Condition", "reports" to "DiagnosticReport", "eob" to "ExplanationOfBenefit",
        "claims" to "ExplanationOfBenefit", "imaging" to "ImagingStudy", "locations" to "Location",
        "immunizations" to "Immunization", "document" to "DocumentReference", "documents" to "DocumentReference",
        "familyhistory" to "FamilyMemberHistory", "related" to "RelatedPerson", "careplans" to "CarePlan",
        "goals" to "Goal", "procedures" to "Procedure", "visit" to "Encounter", "encounters" to "Encounter",
        "org" to "Organization", "organizations" to "Organization", "doctor" to "Practitioner",
        "practitioners" to "Practitioner", "prescription" to "MedicationRequest", "prescriptions" to "MedicationRequest",
        "allergy" to "AllergyIntolerance", "allergies" to "AllergyIntolerance", "careteams" to "CareTeam")
    fun resolve(name: String) = aliases[name.lowercase()] ?: throw FhirRequestException(FhirProblem.UNSUPPORTED)

    fun owner(type: String, row: JsonNode): String? {
        if (type in directory) return null
        if (type == "Patient") return row.path("id").asText()
        val field = if (type in patientField) "patient" else "subject"
        val ref = row.path(field).path("reference").asText()
        require(ref.startsWith("Patient/"))
        return ref.removePrefix("Patient/").also { require(ResourceRevision.logicalId.matches(it)) }
    }
}

class Access private constructor(private val jwt: Jwt, registered: Set<String>) {
    constructor(jwt: Jwt) : this(jwt, emptySet())

    fun forRegistration(generated: Set<String>): Access {
        if (generated.isEmpty()) return this
        register()
        return Access(jwt, generated)
    }
    val actor = jwt.subject?.takeIf { it.isNotBlank() && jwt.expiresAt != null }
        ?: throw FhirRequestException(FhirProblem.FORBIDDEN)
    val patients = (jwt.claims["fhir_patients"] as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty() + registered
    private val scopes = when (val raw = jwt.claims["scope"] ?: jwt.claims["scp"]) {
        is String -> raw.split(' ')
        is List<*> -> raw.filterIsInstance<String>()
        else -> emptyList()
    }
    fun visible(owner: String?) = owner == null || owner in patients
    fun authorize(owner: String?, writing: Boolean = false) {
        if (!visible(owner) || writing && owner == null && "fhir.directory.write" !in scopes)
            throw FhirRequestException(FhirProblem.FORBIDDEN)
    }
    fun register() {
        if ("fhir.register" !in scopes) throw FhirRequestException(FhirProblem.FORBIDDEN)
    }
}

data class Record(val state: ResourceRevision, val json: ObjectNode)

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
