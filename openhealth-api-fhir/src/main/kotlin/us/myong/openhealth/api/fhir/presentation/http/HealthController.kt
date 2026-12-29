package us.myong.openhealth.api.fhir.presentation.http

import java.time.Instant
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import us.myong.openhealth.api.fhir.application.Access
import us.myong.openhealth.api.fhir.application.query.HealthQuery
import us.myong.openhealth.infrastructure.fhir.api.port.FhirRequestException

@RestController
@RequestMapping("/api")
class HealthController(private val query: HealthQuery) {
    private fun ok(data: Any) = mapOf("success" to true, "data" to data, "timestamp" to Instant.now().toString())

    @GetMapping("/summary", "/summary/{patient}")
    fun summary(@AuthenticationPrincipal jwt: Jwt, @PathVariable(required = false) patient: String?) =
        ok(query.summary(Access(jwt), patient))

    @GetMapping("/stats")
    fun stats(@AuthenticationPrincipal jwt: Jwt, @RequestParam(required = false) patientId: String?,
              @RequestParam(defaultValue = "day") period: String): Map<String, Any> {
        val access = Access(jwt)
        val id = query.patient(access, patientId)
        return mapOf("success" to true, "patientId" to id, "periodType" to period,
            "periods" to query.stats(access, id, period), "timestamp" to Instant.now().toString())
    }

    @GetMapping("/history")
    fun history(@AuthenticationPrincipal jwt: Jwt, @RequestParam(defaultValue = "20") limit: Int) =
        ok(query.history(Access(jwt), limit))

    @GetMapping("/codes/{kind:medication|diagnosis}/{code}")
    fun code(@PathVariable kind: String, @PathVariable code: String) = ok(query.code(kind, code))

    @ExceptionHandler(FhirRequestException::class, IllegalArgumentException::class)
    fun failure(error: Exception): ResponseEntity<Map<String, Any>> {
        val status = (error as? FhirRequestException)?.problem?.status?.value() ?: 400
        val message = when (status) { 404 -> "Patient not found"; 403 -> "Access denied"; else -> "Invalid request" }
        return ResponseEntity.status(status).body(mapOf("success" to false, "message" to message,
            "error" to message, "timestamp" to Instant.now().toString()))
    }
}
