package us.myong.openhealth.api.dicom.application

import java.net.URI
import java.net.http.HttpClient
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.client.reactive.JdkClientHttpConnector
import org.springframework.stereotype.Service
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Flux
import us.myong.openhealth.domain.model.DicomUid

@Service
class Pacs(@Value("\${openhealth.pacs.url:}") target: String) {
    private val base = target.trimEnd('/').takeIf { it.isNotBlank() }?.also {
        val uri = URI(it)
        require(uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null)
        require(uri.scheme == "https" || uri.scheme == "http" && uri.host in setOf("localhost","127.0.0.1","[::1]"))
    }
    private val client = WebClient.builder().clientConnector(JdkClientHttpConnector(
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build()
    )).build()

    fun request(token: String, ids: List<String>, studyFilter: String?, limit: Int?, mime: MediaType?,
                body: Flux<DataBuffer>?) : org.springframework.http.ResponseEntity<Flux<DataBuffer>>? {
        val root = base ?: return null
        val path = StringBuilder("$root/studies")
        ids.forEachIndexed { i, id ->
            require('.' in id)
            path.append('/').append(DicomUid(id).value)
            if (i < 2) path.append(if (i == 0) "/series" else "/instances")
        }
        if (ids.isEmpty() && body == null) {
            require((limit ?: 50) in 1..4096)
            path.append("?limit=").append(limit ?: 50)
            if (studyFilter != null) path.append("&StudyInstanceUID=").append(DicomUid(studyFilter).value)
        }
        val request = client.method(if (body == null) HttpMethod.GET else HttpMethod.POST)
            .uri(URI(path.toString())).headers { headers ->
                headers.setBearerAuth(token)
                headers.set("Accept", if (ids.size == 3)
                    "multipart/related; type=\"application/dicom\"; transfer-syntax=*, application/dicom"
                    else "application/dicom+json")
            }
        if (body != null) request.contentType(requireNotNull(mime)).body(body, DataBuffer::class.java)
        return request.retrieve().toEntityFlux(DataBuffer::class.java).block(Duration.ofSeconds(70))
    }
}
