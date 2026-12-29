package us.myong.openhealth.api.fhir.application

import com.fasterxml.jackson.databind.JsonNode
import us.myong.openhealth.core.fhir.domain.ResourceRevision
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
