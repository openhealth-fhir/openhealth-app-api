package us.myong.openhealth.api.measurements.presentation.http

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.NullNode
import java.time.format.DateTimeParseException
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.ResponseEntity
import us.myong.openhealth.core.kernel.domain.ClinicalIdentity
import org.springframework.web.bind.annotation.*
import us.myong.openhealth.api.measurements.application.*
import us.myong.openhealth.api.measurements.application.command.MeasurementCommand
import us.myong.openhealth.api.measurements.application.query.MeasurementQuery

@RestController
@RequestMapping("/api/measurements")
class MeasurementsController(private val query: MeasurementQuery, private val command: MeasurementCommand) {
    private fun ok(data: Any) = mapOf("success" to true, "data" to data)

    @GetMapping("/types/{memberId}")
    fun types(identity: ClinicalIdentity, @PathVariable memberId: String) = ok(query.types(Member(identity, memberId)))

    @PostMapping("/types/{memberId}")
    fun create(identity: ClinicalIdentity, @PathVariable memberId: String, @RequestBody body: JsonNode) =
        ok(command.execute(Member(identity, memberId), "Defined", "", body))

    @PutMapping("/types/{memberId}/{typeId}")
    fun edit(identity: ClinicalIdentity, @PathVariable memberId: String, @PathVariable typeId: String,
             @RequestBody body: JsonNode) = ok(command.execute(Member(identity, memberId), "Edited", typeId, body))

    @DeleteMapping("/types/{memberId}/{typeId}")
    fun remove(identity: ClinicalIdentity, @PathVariable memberId: String, @PathVariable typeId: String): Map<String, Any> {
        command.execute(Member(identity, memberId), "Removed", typeId, NullNode.instance)
        return mapOf("success" to true, "message" to "Deleted")
    }

    @PostMapping("/{memberId}/{typeId}")
    fun record(identity: ClinicalIdentity, @PathVariable memberId: String, @PathVariable typeId: String,
               @RequestBody body: JsonNode) = ok(command.execute(Member(identity, memberId), "Measured", typeId, body))

    @GetMapping("/{memberId}/{typeId}")
    fun list(identity: ClinicalIdentity, @PathVariable memberId: String, @PathVariable typeId: String,
             @RequestParam(defaultValue = "100") limit: Int) = ok(query.measurements(Member(identity, memberId), typeId, limit))

    @ExceptionHandler(Missing::class, IllegalArgumentException::class, DateTimeParseException::class, DuplicateKeyException::class)
    fun failure(e: Exception): ResponseEntity<Map<String, Any>> {
        val (status, message) = when (e) {
            is Missing -> 404 to e.detail
            is DuplicateKeyException -> 409 to "Concurrent update"
            is DateTimeParseException -> 400 to "Invalid measuredAt"
            else -> 400 to when (e.message) {
                "value required" -> "value required"
                "name and unit required" -> "name and unit required"
                else -> "Invalid measurement or query"
            }
        }
        return ResponseEntity.status(status).body(mapOf("success" to false, "message" to message))
    }
}
