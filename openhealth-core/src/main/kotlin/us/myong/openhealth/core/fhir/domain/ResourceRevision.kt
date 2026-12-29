package us.myong.openhealth.core.fhir.domain

import us.myong.openhealth.core.kernel.domain.RevisionConflict

data class ResourceRevision(val id: String, val owner: String?, val revision: Int, val removed: Boolean) {
    init {
        require(id.matches(logicalId) && revision > 0)
        require(owner == null || owner.matches(logicalId))
    }

    fun next(patient: String?, expected: Int?, delete: Boolean): ResourceRevision {
        require(owner == patient)
        if (removed || expected != null && revision != expected) throw RevisionConflict()
        return copy(revision = revision + 1, removed = delete)
    }

    companion object {
        val logicalId = Regex("""(?![.]{1,2}$)[A-Za-z0-9.-]{1,64}""")
    }
}
