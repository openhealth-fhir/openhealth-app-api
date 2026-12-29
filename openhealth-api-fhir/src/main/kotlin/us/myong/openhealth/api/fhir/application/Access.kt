package us.myong.openhealth.api.fhir.application

import us.myong.openhealth.core.kernel.domain.ClinicalIdentity
import us.myong.openhealth.infrastructure.fhir.api.port.FhirProblem
import us.myong.openhealth.infrastructure.fhir.api.port.FhirRequestException

class Access private constructor(private val identity: ClinicalIdentity, registered: Set<String>) {
    constructor(identity: ClinicalIdentity) : this(identity, emptySet())

    fun forRegistration(generated: Set<String>): Access {
        if (generated.isEmpty()) return this
        register()
        return Access(identity, generated)
    }
    val actor = identity.subject
    val patients = (identity.claims["fhir_patients"] as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty() + registered
    private val scopes = identity.scopes
    fun visible(owner: String?) = owner == null || owner in patients
    fun authorize(owner: String?, writing: Boolean = false) {
        if (!visible(owner) || writing && owner == null && "fhir.directory.write" !in scopes)
            throw FhirRequestException(FhirProblem.FORBIDDEN)
    }
    fun register() {
        if ("fhir.register" !in scopes) throw FhirRequestException(FhirProblem.FORBIDDEN)
    }
}
