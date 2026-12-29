package us.myong.openhealth.infrastructure.redis

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Component
import redis.clients.jedis.exceptions.JedisException
import us.myong.openhealth.infrastructure.events.FallbackQueue

@Component
@Primary
@ConditionalOnProperty(name = ["openhealth.events.worker", "openhealth.events.redis"], havingValue = "true")
class RedisQueue(
    @Value("\${openhealth.streams.url}") url: String,
    @Value("\${openhealth.streams.prefix:openhealth}") prefix: String,
    @Value("\${openhealth.events.group:clinical-projection-v1}") group: String,
    @Qualifier("pgmqQueue") private val secondary: FallbackQueue?
) : FallbackQueue, AutoCloseable {
    private val streams = RedisStreams(url, prefix)
    private val channel = "clinical:$group"
    override fun send(bytes: ByteArray) {
        try {
            streams.send(channel, bytes)
        } catch (e: JedisException) {
            (secondary ?: throw e).send(bytes)
        }
    }

    override fun drain(accept: (ByteArray) -> Unit) = streams.drain(channel, accept)
    override fun close() = streams.close()
}
