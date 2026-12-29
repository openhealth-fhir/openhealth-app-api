package us.myong.openhealth.api.measurements.application

import us.myong.openhealth.core.kernel.domain.ClinicalIdentity

class Member(identity: ClinicalIdentity, key: String) {
    val actor = identity.subject
    val patient = ((identity.claims["measurement_members"] as? Map<*, *>)?.get(key) as? String)
        ?.takeIf { it.matches(Regex("[A-Za-z0-9.-]{1,64}")) } ?: throw Missing("Member not found")
    val stream = "measurements:$patient"
}
