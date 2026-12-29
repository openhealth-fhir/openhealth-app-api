package us.myong.openhealth.infrastructure.mongodb

import com.mongodb.MongoException
import com.mongodb.client.MongoClient
import com.mongodb.client.model.Filters.*
import com.mongodb.client.model.ReplaceOptions
import com.mongodb.client.model.Sorts.ascending
import java.io.ByteArrayOutputStream
import org.bson.Document
import org.bson.types.Binary
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronizationManager
import us.myong.openhealth.emr.infrastructure.EventProjection
import us.myong.openhealth.events.v1.StreamCommitted
import us.myong.openhealth.infrastructure.events.ChangeHandler

@Component
@Primary
@ConditionalOnProperty(name = ["openhealth.mongo.enabled"], havingValue = "true")
class MongoProjection(client: MongoClient, @Value("\${openhealth.mongo.database:openhealth}") database: String,
                      private val jdbc: JdbcTemplate,
                      @Qualifier("jpaEventProjection") private val primary: EventProjection) : ChangeHandler, EventProjection {
    private val events = client.getDatabase(database).getCollection("clinical_events")
    private val chunkSize = 4 * 1024 * 1024

    override fun apply(change: StreamCommitted) {
        val payload = checkNotNull(jdbc.queryForObject("""
            SELECT e.payload FROM emr_event e JOIN emr_event first_event ON first_event.patient_id=e.patient_id
            WHERE e.event_id=? AND e.revision=? AND first_event.revision=1 AND first_event.event_id=?
        """.trimIndent(), ByteArray::class.java, change.eventId, change.revision, change.streamKey))
        val parts = (payload.size - 1) / chunkSize + 1
        for (part in 0 until parts) {
            val id = "${change.eventId}:$part"
            val start = part * chunkSize
            val doc = Document("_id", id).append("stream", change.streamKey).append("revision", change.revision.toInt())
                .append("part", part).append("parts", parts)
                .append("ciphertext", Binary(payload.copyOfRange(start, minOf(start + chunkSize, payload.size))))
            events.replaceOne(eq("_id", id), doc, ReplaceOptions().upsert(true))
        }
    }

    override fun rows(stream: String): List<Pair<Int, ByteArray>> {
        if (!TransactionSynchronizationManager.isCurrentTransactionReadOnly()) return primary.rows(stream)
        val head = jdbc.query("""SELECT first_event.event_id, max(e.revision) FROM emr_event first_event
            JOIN emr_event e ON e.patient_id=first_event.patient_id
            WHERE first_event.patient_id=? AND first_event.revision=1 GROUP BY first_event.event_id""",
            { row, _ -> row.getString(1) to row.getInt(2) }, stream).singleOrNull() ?: return emptyList()
        return try { materialize(head.first, head.second) } catch (_: MongoException) { null } ?: primary.rows(stream)
    }

    private fun materialize(key: String, head: Int): List<Pair<Int, ByteArray>>? {
        val rows = mutableListOf<Pair<Int, ByteArray>>()
        var part = 0
        val buffer = ByteArrayOutputStream()
        events.find(and(eq("stream", key), lte("revision", head))).sort(ascending("revision", "part")).iterator().use { cursor ->
            while (cursor.hasNext()) {
                val row = cursor.next()
                if (row.getInteger("revision") != rows.size + 1 || row.getInteger("part") != part) return null
                buffer.write(row.get("ciphertext", Binary::class.java).data)
                if (++part == row.getInteger("parts")) {
                    rows += rows.size + 1 to buffer.toByteArray()
                    buffer.reset()
                    part = 0
                }
            }
        }
        return rows.takeIf { it.size == head && part == 0 }
    }
}
