package us.myong.openhealth.infrastructure.redis

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import us.myong.openhealth.infrastructure.events.FallbackQueue

@EnabledIfEnvironmentVariable(named = "REDIS_TEST_SERVER", matches = ".+")
class RedisStreamsTest {
    @Test
    fun reclaimAfterConsumerFailure() = TestRedis.run { url ->
        val payload = ByteArray(256) { it.toByte() }
        RedisStreams(url, "test", 20).use { first ->
            first.send("events", payload)
            assertThrows(IllegalStateException::class.java) {
                first.drain("events") { error("handler did not commit") }
            }
        }
        Thread.sleep(60)
        RedisStreams(url, "test", 20).use { second ->
            assertTrue(second.drain("events") { assertArrayEquals(payload, it) })
            assertFalse(second.drain("events") { fail<Unit>() })
            assertFalse(second.drain("other") { fail<Unit>() })
        }
    }

    @Test
    fun unavailableRedisUsesSecondary() {
        var stopped = ""
        TestRedis.run { stopped = it }
        val queued = mutableListOf<ByteArray>()
        val secondary = object : FallbackQueue {
            override fun send(bytes: ByteArray) { queued.add(bytes) }
            override fun drain(accept: (ByteArray) -> Unit) = false
        }
        RedisQueue(stopped, "test", "group", secondary).use { it.send(byteArrayOf(1)) }
        assertArrayEquals(byteArrayOf(1), queued.single())
    }
}
