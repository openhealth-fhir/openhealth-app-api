package us.myong.openhealth.api.kernel.presentation.http

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

@Component
@Order(-90)
class ServiceBoundary(@Value("\${openhealth.service:all}") private val role: String) : OncePerRequestFilter() {
    init { require(role in setOf("all", "records", "imaging", "care", "personal", "worker")) }

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        if (role == "all" || accepts(request.servletPath)) chain.doFilter(request, response)
        else response.status = 404
    }

    fun accepts(path: String): Boolean {
        val rpc = "/api/emr/v1/openhealth.clinic.v1."
        val owner = when {
            path.startsWith(rpc) -> when (path.removePrefix(rpc).substringBefore('/')) {
                "ImagingService", "ImagingReportService" -> "imaging"
                "ReceptionService", "FollowUpService" -> "care"
                "PatientRecordsService" -> "personal"
                "BodyCompositionService" -> "records"
                else -> return false
            }
            path.startsWith("/dicom-web/") -> "imaging"
            path.startsWith("/api/") -> "records"
            else -> return false
        }
        return role == "all" || owner == role
    }
}
