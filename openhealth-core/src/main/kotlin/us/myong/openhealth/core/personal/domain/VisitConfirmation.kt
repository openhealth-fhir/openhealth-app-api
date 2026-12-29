package us.myong.openhealth.core.personal.domain

import us.myong.openhealth.core.kernel.domain.allowed
import us.myong.openhealth.core.kernel.domain.version

data class VisitConfirmation(val revision: Int, val completed: Boolean, val eligible: Boolean, val pending: Boolean) {
    fun request(expected: Int) {
        version(revision, expected)
        allowed(completed && eligible && !pending)
    }
}
