package us.myong.openhealth.api.kernel.application

import io.grpc.Status
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.emr.domain.ClinicalRules

fun permit(condition: Boolean) {
    if (!condition) throw Status.PERMISSION_DENIED.asRuntimeException()
}
fun <T: Any> T?.found(): T = this ?: throw Status.NOT_FOUND.asRuntimeException()
class Caller(private val jwt: Jwt) {
    val actor = jwt.subject
    private val authorities = JwtGrantedAuthoritiesConverter().convert(jwt).orEmpty().map { it.authority }
    fun has(scope: String) = "SCOPE_$scope" in authorities
    fun scope(scope: String) = permit(has(scope))
    fun grants(name: String) = (jwt.claims[name] as? List<*>)?.filterIsInstance<String>().orEmpty()
    fun patient(id: String, write: Boolean = false) {
        scope("emr.read")
        if (write) scope("emr.write")
        ClinicalRules.patient(id)
        permit(id in grants("emr_patients"))
    }
    fun self(): String {
        scope("emr.self.read")
        return (jwt.claims["emr_self_patient"] as? String)?.also(ClinicalRules::patient)
            ?: throw Status.PERMISSION_DENIED.asRuntimeException()
    }
}
