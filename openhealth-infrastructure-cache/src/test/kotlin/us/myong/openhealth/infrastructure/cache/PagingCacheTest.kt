package us.myong.openhealth.infrastructure.cache

import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import us.myong.openhealth.core.kernel.infrastructure.repository.PageCursor

class PagingCacheTest {
    @Test fun localExpiryAndProtocolIsolation() {
        PagingCache("").use { cache ->
            val id = UUID.randomUUID().toString()
            val cursor = PageCursor("s", "digest", 2, System.currentTimeMillis() + 30000)
            cache.put("clinic:$id", cursor)
            assertEquals(cursor, cache.get("clinic:$id"))
            assertNull(cache.get("fhir:$id"))
            cache.put("fhir:$id", cursor.copy(expires = 0))
            assertNull(cache.get("fhir:$id"))
        }
    }

    @Test fun secondInstanceUsesRedisProtocol() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 10000
                val endpoint = "redis://127.0.0.1:${server.localPort}"
                val key = "fhir:" + UUID.randomUUID()
                val cursor = PageCursor("", "digest", 23, System.currentTimeMillis() + 60000)
                val exchange = executor.submit {
                    var stored = ""
                    repeat(2) {
                        server.accept().use { socket ->
                            socket.soTimeout = 5000
                            val input = socket.getInputStream().bufferedReader()
                            val output = socket.getOutputStream()
                            while (true) {
                                val header = input.readLine() ?: break
                                val parts = List(header.removePrefix("*").toInt()) {
                                    val length = input.readLine().drop(1).toInt()
                                    input.readLine().also { check(it.length == length) }
                                }
                                val response = when (parts.first().uppercase()) {
                                    "CLIENT" -> "+OK"
                                    "PING" -> "+PONG"
                                    "PSETEX" -> {
                                        check(parts[1] == "openhealth:page:v1:$key" && parts[2].toLong() in 1..60000)
                                        stored = parts[3]
                                        "+OK"
                                    }
                                    "GET" -> {
                                        check(parts[1] == "openhealth:page:v1:$key")
                                        "$" + stored.length + "\r\n" + stored
                                    }
                                    else -> error("Unexpected Redis command")
                                }
                                output.write((response + "\r\n").toByteArray())
                                output.flush()
                                if (parts.first().uppercase() in setOf("PSETEX", "GET")) break
                            }
                        }
                    }
                }
                PagingCache(endpoint).use { it.put(key, cursor) }
                val actual = PagingCache(endpoint).use { it.get(key) }
                exchange.get(12, TimeUnit.SECONDS)
                assertEquals(cursor, actual)
            }
        } finally { executor.shutdownNow() }
    }
}
