package us.myong.openhealth.infrastructure.mongodb

import com.mongodb.client.MongoClients
import de.bwaldvogel.mongo.MongoServer
import de.bwaldvogel.mongo.backend.memory.MemoryBackend
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.springframework.transaction.support.TransactionSynchronizationManager
import us.myong.openhealth.emr.infrastructure.EventProjection
import us.myong.openhealth.events.v1.StreamCommitted

class MongoProjectionTest {
    @Test fun unorderedChunksAndFallback() {
        val server = MongoServer(MemoryBackend())
        val address = server.bind()
        try {
            MongoClients.create("mongodb://127.0.0.1:${address.port}").use { client ->
                val jdbc = JdbcTemplate(DriverManagerDataSource("jdbc:h2:mem:m;DB_CLOSE_DELAY=-1;MODE=PostgreSQL"))
                jdbc.execute("CREATE TABLE emr_event(event_id varchar, patient_id varchar, revision int, payload bytea)")
                val big = ByteArray(4200000) { it.toByte() }
                jdbc.update("INSERT INTO emr_event values('one','p',1,?),('two','p',2,?)", big, byteArrayOf(7))
                val mongo = MongoProjection(client, "test", jdbc, object : EventProjection {
                    override fun rows(stream: String) = listOf(0 to byteArrayOf())
                })
                fun event(id: String, n: Long) = StreamCommitted.newBuilder().setStreamKey("one")
                    .setEventId(id).setRevision(n).build()
                TransactionSynchronizationManager.setCurrentTransactionReadOnly(true)
                mongo.apply(event("two", 2))
                assertEquals(0, mongo.rows("p").single().first)
                mongo.apply(event("one", 1))
                mongo.apply(event("two", 2))
                val result = mongo.rows("p")
                assertEquals(listOf(1, 2), result.map { it.first })
                assertArrayEquals(big, result.first().second)
                TransactionSynchronizationManager.setCurrentTransactionReadOnly(false)
                assertEquals(0, mongo.rows("p").single().first)
            }
        } finally {
            TransactionSynchronizationManager.clear()
            server.shutdownNow()
        }
    }
}
