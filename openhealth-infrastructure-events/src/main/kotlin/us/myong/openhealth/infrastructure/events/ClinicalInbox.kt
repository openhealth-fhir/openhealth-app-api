package us.myong.openhealth.infrastructure.events

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.events.v1.StreamCommitted

@Service
@ConditionalOnProperty(name = ["openhealth.events.worker"], havingValue = "true")
class ClinicalInbox(private val jdbc: JdbcTemplate, private val handlers: List<ChangeHandler>,
                    @Value("\${openhealth.events.group:clinical-projection-v1}") private val group: String) {
    init {
        require(group.matches(Regex("[A-Za-z0-9._-]{1,128}")))
    }

    @Transactional
    fun accept(bytes: ByteArray) {
        val event = StreamCommitted.parseFrom(bytes)
        val original = jdbc.queryForObject("SELECT envelope FROM oh_clinical_outbox WHERE event_id=?",
            ByteArray::class.java, event.eventId)
        check(bytes.contentEquals(original)) { "Unknown event envelope" }
        if (jdbc.update("INSERT INTO oh_clinical_inbox(subscriber,event_id) VALUES(?,?) ON CONFLICT DO NOTHING",
                group, event.eventId) == 1) {
            handlers.forEach { it.apply(event) }
            jdbc.update("""INSERT INTO oh_clinical_head(subscriber,stream_key,revision,context_name)
                VALUES(?,?,?,?) ON CONFLICT (subscriber,stream_key) DO UPDATE
                SET revision=excluded.revision,context_name=excluded.context_name
                WHERE oh_clinical_head.revision<excluded.revision""",
                group, event.streamKey, event.revision, event.boundedContext)
        }
    }
}
