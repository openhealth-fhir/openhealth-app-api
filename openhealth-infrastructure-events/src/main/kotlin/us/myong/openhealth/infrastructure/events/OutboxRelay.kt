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

    @Volatile private var resumeKafkaAt = 0L

    // A crashed publisher loses its claim after 30 seconds. An old completion cannot overwrite a newer attempt.
    private fun claim(now: Long): Map<String, Any>? = tx.execute {
        val pending = jdbc.queryForList("""
            SELECT o.event_id,o.envelope,o.attempts,o.queued FROM oh_clinical_outbox o
            WHERE o.delivered=false AND o.available_at<=? AND NOT EXISTS (
              SELECT 1 FROM oh_clinical_outbox older WHERE older.stream_key=o.stream_key
                AND older.revision<o.revision AND older.delivered=false)
            ORDER BY o.available_at,o.event_id LIMIT 1 FOR UPDATE SKIP LOCKED
        """.trimIndent(), now).singleOrNull() ?: return@execute null
        jdbc.update("UPDATE oh_clinical_outbox SET attempts=attempts+1,available_at=? WHERE event_id=?",
            now + 30000, pending["event_id"])
        pending
    }

    private fun stage(fallback: FallbackQueue): Boolean = tx.execute {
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
        false
    } == true

    fun dispatch(now: Long = System.currentTimeMillis()): Boolean {
        val pending = claim(now) ?: return fallback?.let { stage(it) } ?: false
        val id = pending["event_id"] as String
        val attempt = (pending["attempts"] as Int) + 1
        val bytes = pending["envelope"] as ByteArray
        if (now >= resumeKafkaAt) {
            try {
                kafka.publish(StreamCommitted.parseFrom(bytes))
            } catch (failure: Exception) {
                if (failure is InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw failure
                }
                if (fallback != null) resumeKafkaAt = maxOf(now, System.currentTimeMillis()) + 1000
                log.warn("Kafka delivery deferred, cause={}", failure.javaClass.simpleName)
                return defer(pending, now)
            }
            jdbc.update("UPDATE oh_clinical_outbox SET delivered=true WHERE event_id=? AND attempts=?", id, attempt)
            return true
        }
        return defer(pending, now)
    }

    private fun defer(pending: Map<String, Any>, now: Long): Boolean = tx.execute {
        val attempt = pending["attempts"] as Int
        val queued = pending["queued"] as Boolean
        val delay = 1000L shl attempt.coerceIn(0, 6)
        val updated = jdbc.update("""UPDATE oh_clinical_outbox SET available_at=?,queued=?
            WHERE event_id=? AND attempts=? AND NOT delivered""",
            maxOf(now, System.currentTimeMillis()) + delay, queued || fallback != null, pending["event_id"], attempt + 1)
        if (updated == 1 && !queued) fallback?.send(pending["envelope"] as ByteArray)
        true
    } == true
}
