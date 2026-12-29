package us.myong.openhealth.infrastructure.cache

import com.github.benmanes.caffeine.cache.Caffeine
import java.net.URI
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import redis.clients.jedis.JedisPooled
import redis.clients.jedis.exceptions.JedisException
import us.myong.openhealth.core.kernel.infrastructure.repository.CursorCache
import us.myong.openhealth.core.kernel.infrastructure.repository.PageCursor

@Component
class PagingCache(@Value("\${openhealth.cache.redis-url:}") endpoint: String) : CursorCache, AutoCloseable {
    private val local = Caffeine.newBuilder().maximumSize(10000).expireAfterWrite(Duration.ofMinutes(5))
        .build<String, PageCursor>()
    private val redis = endpoint.takeIf(String::isNotBlank)?.let {
        val uri = URI(it)
        require(uri.host != null && (uri.scheme == "rediss" ||
            uri.scheme == "redis" && uri.host in setOf("localhost", "127.0.0.1", "[::1]")))
        JedisPooled(uri)
    }

    override fun put(token: String, cursor: PageCursor) {
        val ttl = cursor.expires - System.currentTimeMillis()
        if (ttl !in 1L..300000L) return
        local.put(token, cursor)
        if (redis != null) {
            val value = listOf(cursor.snapshot, cursor.digest, cursor.position, cursor.expires).joinToString(":")
            try {
                redis.psetex("openhealth:page:v1:$token", ttl, value)
            } catch (_: JedisException) { /* A local page remains usable during an L2 outage. */ }
        }
    }

    override fun get(token: String): PageCursor? {
        if (!token.matches(Regex("(clinic|fhir):[0-9a-f-]{36}"))) return null
        val now = System.currentTimeMillis()
        local.getIfPresent(token)?.let { return it.takeIf { entry -> entry.expires > now } }
        val value = try { redis?.get("openhealth:page:v1:$token") } catch (_: JedisException) { null } ?: return null
        val fields = value.split(':', limit = 5)
        if (fields.size != 4) return null
        val position = fields[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val expires = fields[3].toLongOrNull()?.takeIf { it > now && it <= now + 300000 } ?: return null
        return PageCursor(fields[0], fields[1], position, expires).also { local.put(token, it) }
    }

    override fun close() { redis?.close() }
}
