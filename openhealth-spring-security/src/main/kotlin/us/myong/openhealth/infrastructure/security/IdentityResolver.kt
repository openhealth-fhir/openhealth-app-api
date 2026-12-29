package us.myong.openhealth.infrastructure.security

import java.time.Instant
import org.springframework.context.annotation.Configuration
import org.springframework.core.MethodParameter
import org.springframework.http.HttpStatus
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.web.bind.support.WebDataBinderFactory
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.method.support.ModelAndViewContainer
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import us.myong.openhealth.core.kernel.domain.ClinicalIdentity

@Configuration
class IdentityResolver : WebMvcConfigurer, HandlerMethodArgumentResolver {
    override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
        resolvers.add(this)
    }

    override fun supportsParameter(parameter: MethodParameter) = parameter.parameterType == ClinicalIdentity::class.java

    override fun resolveArgument(parameter: MethodParameter, container: ModelAndViewContainer?,
                                 request: NativeWebRequest, factory: WebDataBinderFactory?): ClinicalIdentity {
        val auth = request.userPrincipal as? JwtAuthenticationToken
        if (auth == null || !auth.isAuthenticated || auth.token.subject.isNullOrBlank() ||
            auth.token.expiresAt?.isAfter(Instant.now()) != true) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED)
        }
        val scopes = auth.authorities.mapNotNull { it.authority?.takeIf { name -> name.startsWith("SCOPE_") }
            ?.removePrefix("SCOPE_") }.toSet()
        val grants = auth.token.claims.filterKeys {
            it in setOf("emr_patients", "emr_self_patient", "emr_facilities", "emr_assignees", "emr_departments",
                "fhir_patients", "measurement_members", "ai_patients")
        }
        return ClinicalIdentity(auth.token.subject, scopes, grants)
    }
}
