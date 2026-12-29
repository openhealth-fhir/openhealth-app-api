package us.myong.openhealth.infrastructure.events

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.emr.infrastructure.EventSink
import us.myong.openhealth.events.v1.StreamCommitted

@Repository
@ConditionalOnProperty(name = ["openhealth.events.enabled"], havingValue = "true")
class ClinicalOutbox(private val jdbc: JdbcTemplate) : EventSink {
    @Transactional(propagation = Propagation.MANDATORY)
    override fun record(eventId: String, stream: String, revision: Int, context: String) {
        // The first event ULID is an opaque, stable partition key, even for legacy patient streams.
        val key = if (revision == 1) eventId else checkNotNull(jdbc.queryForObject(
            "SELECT event_id FROM emr_event WHERE patient_id=? AND revision=1", String::class.java, stream))
        val now = System.currentTimeMillis()
        val notice = StreamCommitted.newBuilder().setEventId(eventId).setStreamKey(key)
            .setBoundedContext(context).setRevision(revision.toLong()).setRecordedAtMs(now).build()
        jdbc.update("INSERT INTO oh_clinical_outbox(event_id,stream_key,revision,envelope,available_at) VALUES(?,?,?,?,?)",
            eventId, key, revision, notice.toByteArray(), now)
    }
}
