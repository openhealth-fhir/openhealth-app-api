package us.myong.openhealth.infrastructure.storage.s3

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.services.s3.model.S3Exception

class S3BlobsTest {
    @Test fun rejectUnsafeEndpoint() {
        assertThrows(IllegalArgumentException::class.java) {
            S3Configuration().clientBuilder("us-east-1", "http://archive.example.invalid", true)
        }
    }

    @Test fun putReadAndRollbackOverHttp() {
        val data = ConcurrentHashMap<String, ByteArray>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.use {
                val path = it.requestURI.path
                if (it.requestHeaders.getFirst("Authorization")?.startsWith("AWS4-HMAC-SHA256 ") != true) {
                    it.sendResponseHeaders(403, -1)
                    return@use
                }
                when (it.requestMethod) {
                    "PUT" -> {
                        val bytes = it.requestBody.readBytes()
                        val status = when {
                            it.requestHeaders.getFirst("If-None-Match") != "*" -> 400
                            data.putIfAbsent(path, bytes) != null -> 412
                            else -> 200
                        }
                        it.sendResponseHeaders(status, -1)
                    }
                    "GET" -> {
                        val bytes = data[path]
                        if (bytes == null) it.sendResponseHeaders(404, -1)
                        else {
                            it.sendResponseHeaders(200, bytes.size.toLong())
                            it.responseBody.write(bytes)
                        }
                    }
                    "DELETE" -> { data.remove(path); it.sendResponseHeaders(204, -1) }
                    else -> it.sendResponseHeaders(405, -1)
                }
            }
        }
        server.start()
        try {
            S3Configuration().clientBuilder("us-east-1", "http://127.0.0.1:${server.address.port}", true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "synthetic")))
                .build().use { client ->
                    val blobs = S3Blobs(client, "synthetic", "events/test")
                    val id = "01JCF000000000000000000000"
                    val value = byteArrayOf(1, 2, 3, 4)
                    blobs.create(id, value)
                    assertArrayEquals(value, data["/synthetic/events/test/$id.bin"])
                    assertArrayEquals(value, blobs.read(id, 4))
                    assertThrows(IllegalStateException::class.java) { blobs.read(id, 2) }
                    assertEquals(412, assertThrows(S3Exception::class.java) { blobs.create(id, value) }.statusCode())
                    assertThrows(IllegalArgumentException::class.java) { blobs.read("../outside", 4) }
                    blobs.remove(id)
                    assertTrue(data.isEmpty())
                    assertEquals(404, assertThrows(S3Exception::class.java) { blobs.read(id, 4) }.statusCode())
                }
        } finally { server.stop(0) }
    }
}
