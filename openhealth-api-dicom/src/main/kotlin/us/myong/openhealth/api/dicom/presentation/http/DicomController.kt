package us.myong.openhealth.api.dicom.presentation.http

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import java.time.Duration
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DataBufferUtils
import org.springframework.core.io.buffer.DefaultDataBufferFactory
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import org.springframework.web.reactive.function.client.WebClientResponseException
import reactor.core.publisher.Flux
import reactor.core.scheduler.Schedulers
import us.myong.openhealth.api.dicom.application.Pacs

@RestController
@RequestMapping("/dicom-web/studies")
class DicomController(private val pacs: Pacs) {
    @GetMapping("", "/{study}/series", "/{study}/series/{series}/instances",
        "/{study}/series/{series}/instances/{instance}")
    fun read(@AuthenticationPrincipal jwt: Jwt, response: HttpServletResponse,
             @PathVariable(required = false) study: String?, @PathVariable(required = false) series: String?,
             @PathVariable(required = false) instance: String?, @RequestParam("StudyInstanceUID", required = false) filter: String?,
             @RequestParam(required = false) limit: Int?) {
        val ids = listOfNotNull(study, series, instance)
        relay(response, if (instance == null) 8 else 129) { pacs.request(jwt.tokenValue, ids, filter, limit, null, null) }
    }

    @PostMapping(consumes = ["multipart/related"])
    fun store(@AuthenticationPrincipal jwt: Jwt, request: HttpServletRequest, response: HttpServletResponse) {
        val mime = MediaType.parseMediaType(request.contentType)
        if (mime.parameters["boundary"].isNullOrBlank() || mime.parameters["type"]?.trim('"') != "application/dicom") {
            response.status = 400
            return
        }
        if (request.contentLengthLong !in 1..(514L * 1024 * 1024)) {
            response.status = 413
            return
        }
        val data = DataBufferUtils.readInputStream({ request.inputStream }, DefaultDataBufferFactory.sharedInstance, 65536)
            .subscribeOn(Schedulers.boundedElastic())
        relay(response, 8) { pacs.request(jwt.tokenValue, emptyList(), null, null, mime, data) }
    }

    private fun relay(response: HttpServletResponse, maxMiB: Int,
                      fetch: () -> org.springframework.http.ResponseEntity<Flux<DataBuffer>>?) {
        response.setHeader("Cache-Control", "no-store")
        try {
            val upstream = fetch()
            if (upstream == null) { response.status = 503; return }
            val ok = upstream.statusCode.is2xxSuccessful
            response.status = if (ok) upstream.statusCode.value() else 502
            val mime = upstream.headers.contentType
            if (ok && mime != null) response.contentType = mime.toString()
            if (upstream.headers.containsKey("Warning")) response.setHeader("Warning", "Incomplete result")
            var size = 0L
            upstream.body?.timeout(Duration.ofSeconds(60))?.toStream(1)?.use { stream ->
                stream.forEach { buffer ->
                    try {
                        size += buffer.readableByteCount()
                        check(size <= maxMiB * 1024L * 1024)
                        if (ok) buffer.asInputStream().copyTo(response.outputStream)
                    } finally { DataBufferUtils.release(buffer) }
                }
            }
        } catch (ex: Exception) {
            if (response.isCommitted) throw java.io.IOException("Incomplete PACS response")
            response.resetBuffer()
            response.status = when (ex) {
                is IllegalArgumentException -> 400
                is WebClientResponseException -> ex.statusCode.value()
                else -> 502
            }
        }
    }
}
