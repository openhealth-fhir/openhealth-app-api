package us.myong.openhealth.infrastructure.mongodb

import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import us.myong.openhealth.events.v1.StreamCommitted

/** Explicit bootstrap of pre-outbox history. Online events can safely race this replay. */
@Component
@ConditionalOnProperty(name = ["openhealth.mongo.backfill"], havingValue = "true")
class MongoBackfill(private val jdbc: JdbcTemplate, private val projection: MongoProjection) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        var cursor = ""
        while (true) {
            val page = jdbc.query("""SELECT e.event_id, e.revision, first_event.event_id FROM emr_event e
                JOIN emr_event first_event ON first_event.patient_id=e.patient_id AND first_event.revision=1
                WHERE e.event_id>? ORDER BY e.event_id LIMIT 100""", { row, _ ->
                StreamCommitted.newBuilder().setEventId(row.getString(1)).setRevision(row.getLong(2))
                    .setStreamKey(row.getString(3)).build()
            }, cursor)
            if (page.isEmpty()) return
            page.forEach(projection::apply)
            cursor = page.last().eventId
        }
    }
}
