package us.myong.openhealth.api.kernel.application

import io.grpc.Status
import us.myong.openhealth.core.kernel.infrastructure.repository.CursorCache
import us.myong.openhealth.core.kernel.domain.ClinicalIdentity
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.emr.domain.ClinicalRules

fun permit(condition: Boolean) {
    if (!condition) throw Status.PERMISSION_DENIED.asRuntimeException()
}
fun <T: Any> T?.found(): T = this ?: throw Status.NOT_FOUND.asRuntimeException()
class Caller(private val identity: ClinicalIdentity, val cursors: CursorCache) {
    val actor = identity.subject
    fun has(scope: String) = scope in identity.scopes
    fun scope(scope: String) = permit(has(scope))
    fun grants(name: String) = (identity.claims[name] as? List<*>)?.filterIsInstance<String>().orEmpty()
    fun patient(id: String, write: Boolean = false) {
        scope("emr.read")
        if (write) scope("emr.write")
        ClinicalRules.patient(id)
        permit(id in grants("emr_patients"))
    }
    fun self(): String {
        scope("emr.self.read")
        return (identity.claims["emr_self_patient"] as? String)?.also(ClinicalRules::patient)
            ?: throw Status.PERMISSION_DENIED.asRuntimeException()
    }
}
