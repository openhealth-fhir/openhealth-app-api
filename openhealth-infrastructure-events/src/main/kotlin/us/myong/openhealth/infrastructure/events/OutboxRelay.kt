package us.myong.openhealth.infrastructure.events

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.transaction.PlatformTransactionManager
import us.myong.openhealth.events.v1.StreamCommitted

@Service
@ConditionalOnProperty(name = ["openhealth.events.worker"], havingValue = "true")
class OutboxRelay(private val jdbc: JdbcTemplate, manager: PlatformTransactionManager,
                  private val kafka: ChangePublisher, private val fallback: FallbackQueue?) {
    private val tx = TransactionTemplate(manager)
    private val log = LoggerFactory.getLogger(javaClass)

    // Lock a single stream head. Other replicas can concurrently deliver unrelated streams.
    fun dispatch(now: Long = System.currentTimeMillis()): Boolean = tx.execute {
        // While Kafka is down, stage later revisions once their predecessors are safely in pgmq.
        if (fallback != null) {
            val next = jdbc.queryForList("""
                SELECT o.event_id,o.envelope FROM oh_clinical_outbox o
                JOIN oh_clinical_outbox prev ON prev.stream_key=o.stream_key AND prev.revision=o.revision-1
                WHERE NOT o.delivered AND NOT o.queued AND NOT prev.delivered AND prev.queued
                ORDER BY o.available_at LIMIT 1 FOR UPDATE OF o SKIP LOCKED
            """.trimIndent()).singleOrNull()
            if (next != null) {
                fallback.send(next["envelope"] as ByteArray)
                jdbc.update("UPDATE oh_clinical_outbox SET queued=true WHERE event_id=?", next["event_id"])
                return@execute true
            }
        }
        val pending = jdbc.queryForList("""
            SELECT o.event_id,o.envelope,o.attempts,o.queued FROM oh_clinical_outbox o
            WHERE o.delivered=false AND o.available_at<=? AND NOT EXISTS (
              SELECT 1 FROM oh_clinical_outbox older WHERE older.stream_key=o.stream_key
                AND older.revision<o.revision AND older.delivered=false)
            ORDER BY o.available_at,o.event_id LIMIT 1 FOR UPDATE SKIP LOCKED
        """.trimIndent(), now).singleOrNull() ?: return@execute false
        val id = pending["event_id"] as String
        val bytes = pending["envelope"] as ByteArray
        val notice = StreamCommitted.parseFrom(bytes)
        try {
            kafka.publish(notice)
        } catch (failure: Exception) {
            if (failure is InterruptedException) {
                Thread.currentThread().interrupt()
                throw failure
            }
            val alreadyQueued = pending["queued"] as Boolean
            if (!alreadyQueued) fallback?.send(bytes)
            val delay = 1000L shl (pending["attempts"] as Int).coerceIn(0, 6)
            jdbc.update("UPDATE oh_clinical_outbox SET attempts=attempts+1,available_at=?,queued=? WHERE event_id=?",
                now + delay, alreadyQueued || fallback != null, id)
            log.warn("Kafka delivery deferred, cause={}", failure.javaClass.simpleName)
            return@execute true
        }
        jdbc.update("UPDATE oh_clinical_outbox SET delivered=true WHERE event_id=?", id)
        true
    } == true
}
