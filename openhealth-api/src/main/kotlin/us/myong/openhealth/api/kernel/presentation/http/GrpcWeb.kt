package us.myong.openhealth.api.kernel.presentation.http

import com.google.protobuf.InvalidProtocolBufferException
import io.grpc.Status
import io.grpc.StatusRuntimeException
import jakarta.servlet.http.HttpServletRequest
import java.io.DataInputStream
import java.io.EOFException
import java.nio.ByteBuffer
import java.time.format.DateTimeParseException
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.dao.DuplicateKeyException
import org.springframework.http.HttpMethod
import org.springframework.http.ResponseEntity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import us.myong.openhealth.api.kernel.application.Clinic
import us.myong.openhealth.core.kernel.domain.*

private const val PATH = "/api/emr/v1/openhealth.clinic.v1.{service}/{method}"
private const val MIME = "application/grpc-web+proto"

@Configuration
class ClinicSecurity {
    @Bean
    @Order(1)
    fun clinicFilterChain(http: HttpSecurity) = http.securityMatcher(PATH)
        .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
        .csrf { it.ignoringRequestMatchers(PATH) }
        .authorizeHttpRequests { it.requestMatchers(HttpMethod.POST, PATH).authenticated().anyRequest().denyAll() }
        .oauth2ResourceServer { it.jwt {} }.build()
}

@RestController
class GrpcWeb(private val clinic: Clinic) {
    @PostMapping(PATH, consumes = [MIME, "application/grpc-web"])
    fun unary(@PathVariable service: String, @PathVariable method: String,
              @AuthenticationPrincipal jwt: Jwt, request: HttpServletRequest): ResponseEntity<ByteArray> {
        val response = try {
            val input = DataInputStream(request.inputStream)
            require(input.readUnsignedByte() == 0)
            val size = input.readInt()
            require(size >= 0)
            if (size > 4 * 1024 * 1024) throw Status.RESOURCE_EXHAUSTED.asRuntimeException()
            val bytes = ByteArray(size)
            input.readFully(bytes)
            require(input.read() == -1)
            val data = clinic.call(service, method, jwt, bytes)
            frame(0, data) + trailer(Status.OK)
        } catch (e: StatusRuntimeException) {
            trailer(e.status)
        } catch (e: Exception) {
            trailer(when (e) {
                is EOFException, is IllegalArgumentException, is DateTimeParseException,
                is InvalidProtocolBufferException -> Status.INVALID_ARGUMENT
                is InvalidTransition -> Status.FAILED_PRECONDITION
                is RevisionConflict, is DuplicateKeyException -> Status.ABORTED
                else -> Status.INTERNAL
            })
        }
        return ResponseEntity.ok().header("Content-Type", MIME).header("Cache-Control", "no-store").body(response)
    }

    private fun trailer(status: Status) = frame(128, "grpc-status: ${status.code.value()}\r\n".toByteArray())
    private fun frame(flag: Int, bytes: ByteArray) = ByteBuffer.allocate(5 + bytes.size)
        .put(flag.toByte()).putInt(bytes.size).put(bytes).array()
}
