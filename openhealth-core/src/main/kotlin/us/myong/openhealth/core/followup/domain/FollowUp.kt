package us.myong.openhealth.core.followup.domain

import us.myong.openhealth.core.kernel.domain.allowed

data class FollowUp(val patientId: String, val open: Boolean) {
    fun complete(visitId: String, eligible: Map<String, String>) {
        allowed(open && visitId.isNotBlank() && eligible[visitId] == patientId)
    }
}
