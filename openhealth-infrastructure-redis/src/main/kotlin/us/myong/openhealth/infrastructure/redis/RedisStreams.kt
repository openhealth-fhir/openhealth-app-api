package us.myong.openhealth.infrastructure.redis

import java.net.URI
import java.util.Base64
import java.util.UUID
import redis.clients.jedis.JedisPooled
import redis.clients.jedis.StreamEntryID
import redis.clients.jedis.exceptions.JedisDataException
import redis.clients.jedis.params.XAutoClaimParams
import redis.clients.jedis.params.XReadGroupParams

// A stream belongs to exactly one logical consumer group. Consumers may run on separate hosts.
class RedisStreams(url: String, private val prefix: String, private val idleMs: Long = 60000) : AutoCloseable {
    init {
        require(prefix.matches(Regex("[a-zA-Z0-9:_-]{1,80}")) && idleMs > 0)
        require(URI(url).scheme in setOf("redis", "rediss"))
    }
    private val client = JedisPooled(URI(url), 1500)
    private val consumer = UUID.randomUUID().toString()
    private val group = "delivery-v1"
    private val start = StreamEntryID("0-0")
    private val cursors = java.util.concurrent.ConcurrentHashMap<String, StreamEntryID>()

    fun send(channel: String, bytes: ByteArray) {
        client.xadd("$prefix:$channel", StreamEntryID.NEW_ENTRY,
            mapOf("proto" to Base64.getEncoder().encodeToString(bytes)))
    }

    fun drain(channel: String, accept: (ByteArray) -> Unit): Boolean {
        val key = "$prefix:$channel"
        if (key !in cursors.keys) {
            try {
                client.xgroupCreate(key, group, start, true)
            } catch (e: JedisDataException) {
                if (e.message?.startsWith("BUSYGROUP") != true) throw e
            }
            cursors[key] = start
        }
        val item = try {
            val claimed = client.xautoclaim(key, group, consumer, idleMs, cursors.getValue(key),
                XAutoClaimParams.xAutoClaimParams().count(1))
            cursors[key] = claimed.key
            claimed.value.firstOrNull() ?: client.xreadGroup(group, consumer, XReadGroupParams.xReadGroupParams().count(1),
                mapOf(key to StreamEntryID.UNRECEIVED_ENTRY)).orEmpty().firstOrNull()?.value?.firstOrNull()
        } catch (e: JedisDataException) {
            if (e.message?.startsWith("NOGROUP") == true) cursors.remove(key)
            throw e
        } ?: return false
        // The caller must commit the handler and publish any reply before returning.
        accept(Base64.getDecoder().decode(item.fields.getValue("proto")))
        client.eval("if redis.call('XACK',KEYS[1],ARGV[1],ARGV[2])==1 then return redis.call('XDEL',KEYS[1],ARGV[2]) end return 0",
            listOf(key), listOf(group, item.id.toString()))
        return true
    }

    override fun close() = client.close()
}
