package us.myong.openhealth.api.fhir.presentation.http

import ca.uhn.fhir.parser.DataFormatException
import com.fasterxml.jackson.databind.node.ObjectNode
import jakarta.servlet.http.HttpServletRequest
import java.util.Date
import org.hl7.fhir.r4.model.CapabilityStatement
import org.hl7.fhir.r4.model.Enumerations
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.*
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import us.myong.openhealth.api.fhir.application.*
import us.myong.openhealth.api.fhir.application.command.ResourceCommand
import us.myong.openhealth.api.fhir.application.query.ResourceQuery
import us.myong.openhealth.core.kernel.domain.RevisionConflict
import us.myong.openhealth.infrastructure.fhir.api.port.*
import us.myong.openhealth.infrastructure.fhir.api.spring.FhirNegotiation
import us.myong.openhealth.infrastructure.fhir.api.spring.HapiFhirResponseAdapter

@RestController
@RequestMapping("/api/fhir")
class ResourceController(private val query: ResourceQuery, private val command: ResourceCommand, private val records: Records) {
    private val responses = HapiFhirResponseAdapter()
    private val published = Date()
    private fun format(request: HttpServletRequest) = FhirRepresentation(
        FhirNegotiation.select(request.getParameter("_format"), request.getHeader("Accept").orEmpty()),
        request.getParameter("_pretty")?.toBooleanStrict() ?: false)

    @GetMapping("/metadata")
    fun metadata(request: HttpServletRequest): ResponseEntity<ByteArray> {
        val statement = CapabilityStatement().apply {
            status = Enumerations.PublicationStatus.ACTIVE
            kind = CapabilityStatement.CapabilityStatementKind.INSTANCE
            date = published
            fhirVersion = Enumerations.FHIRVersion._4_0_1
            addFormat("application/fhir+json")
            addFormat("application/fhir+xml")
            software.name = "OpenHealth"
            implementation.description = "OpenHealth R4"
            val rest = addRest().setMode(CapabilityStatement.RestfulCapabilityMode.SERVER)
            rest.addInteraction().code = CapabilityStatement.SystemRestfulInteraction.TRANSACTION
            for (type in Types.names.sorted()) {
                val entry = rest.addResource().setType(type)
                with(CapabilityStatement.TypeRestfulInteraction::class.java) {
                    enumConstants.filter { it.name in setOf("READ","VREAD","SEARCHTYPE","CREATE","UPDATE","DELETE") }
                        .forEach { entry.addInteraction().code = it }
                }
                fun parameter(name: String, kind: Enumerations.SearchParamType) {
                    entry.addSearchParam().setName(name).type = kind
                }
                parameter("_id", Enumerations.SearchParamType.TOKEN)
                if (type !in Types.directory && type != "Patient") parameter("patient", Enumerations.SearchParamType.REFERENCE)
                if (type == "Patient" || type in Types.directory) {
                    parameter("name", Enumerations.SearchParamType.STRING)
                    parameter("identifier", Enumerations.SearchParamType.TOKEN)
                }
            }
        }
        return responses.respond(statement, format(request))
    }

    @GetMapping("/{type}")
    fun search(@AuthenticationPrincipal jwt: Jwt, @PathVariable type: String, request: HttpServletRequest): ResponseEntity<ByteArray> {
        val params = request.parameterMap.mapValues { require(it.value.size == 1); it.value.single() }
        return responses.respond(query.search(Access(jwt), Types.resolve(type), params), format(request))
    }

    @GetMapping("/{type}/{id}", "/{type}/{id}/_history/{version}")
    fun read(@AuthenticationPrincipal jwt: Jwt, @PathVariable type: String, @PathVariable id: String,
             @PathVariable(required = false) version: String?, request: HttpServletRequest): ResponseEntity<ByteArray> =
        responses.respond(query.read(Access(jwt), Types.resolve(type), id, version), format(request))

    @PostMapping("/{type}")
    fun create(@AuthenticationPrincipal jwt: Jwt, @PathVariable type: String, @RequestBody body: ObjectNode,
               request: HttpServletRequest): ResponseEntity<ByteArray> {
        val representation = format(request)
        val data = command.save(Access(jwt), Types.resolve(type), null, body)
        return responses.respond(records.parse(data), representation, HttpStatus.CREATED)
    }

    @PutMapping("/{type}/{id}")
    fun update(@AuthenticationPrincipal jwt: Jwt, @PathVariable type: String, @PathVariable id: String,
               @RequestBody body: ObjectNode, request: HttpServletRequest): ResponseEntity<ByteArray> {
        val representation = format(request)
        val data = command.save(Access(jwt), Types.resolve(type), id, body, request.getHeader("If-Match"))
        return responses.respond(records.parse(data), representation)
    }

    @DeleteMapping("/{type}/{id}")
    fun delete(@AuthenticationPrincipal jwt: Jwt, @PathVariable type: String, @PathVariable id: String,
               request: HttpServletRequest): ResponseEntity<Void> {
        command.save(Access(jwt), Types.resolve(type), id, null, request.getHeader("If-Match"))
        return ResponseEntity.noContent().build()
    }

    @PostMapping("", "/")
    fun transaction(@AuthenticationPrincipal jwt: Jwt, @RequestBody body: ObjectNode) =
        ResponseEntity.ok().header("Content-Type", "application/fhir+json").body(command.bundle(Access(jwt), body))

    @ExceptionHandler(Exception::class)
    fun outcome(error: Exception): ResponseEntity<ByteArray> = when (error) {
        is FhirRequestException -> responses.error(error.problem)
        is RevisionConflict, is DuplicateKeyException -> ResponseEntity.status(409).header("Content-Type", "application/fhir+json")
            .body("""{"resourceType":"OperationOutcome","issue":[{"severity":"error","code":"conflict"}]}""".toByteArray())
        is IllegalArgumentException, is DataFormatException, is ArithmeticException,
        is org.springframework.http.converter.HttpMessageNotReadableException -> responses.error(FhirProblem.INVALID)
        else -> responses.error(FhirProblem.FAILURE)
    }
}
