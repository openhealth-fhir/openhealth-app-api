package us.myong.openhealth.infrastructure.pgmq

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import java.io.File
import java.security.MessageDigest
import java.util.HexFormat
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import us.myong.openhealth.events.v1.StreamCommitted
import us.myong.openhealth.infrastructure.events.*

class QueueIntegrationTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "PGMQ_TEST_SQL", matches = ".+")
    fun rollbackFailoverReplay() {
        val script = File(System.getenv("PGMQ_TEST_SQL")).readBytes()
        assertEquals("65b9302faa660539584769a572b57f2df76ccf1b3a2153c37cefc57b8db633e9",
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(script)))
        EmbeddedPostgres.start().use { pg ->
            val source = pg.postgresDatabase
            val jdbc = JdbcTemplate(source)
            jdbc.execute(script.decodeToString())
            jdbc.execute("select pgmq.create('clinical_test')")
            jdbc.execute("CREATE TABLE emr_event(event_id CHAR(26) PRIMARY KEY,patient_id text,revision int)")
            jdbc.execute(javaClass.getResource("/db/clinical-events.sql")!!.readText())
            val manager = DataSourceTransactionManager(source)
            val tx = TransactionTemplate(manager)
            val outbox = ClinicalOutbox(jdbc)
            val queue = PgmqQueue(jdbc, "clinical_test")
            val history = mutableListOf<Long>()
            val inbox = ClinicalInbox(jdbc, listOf(ChangeHandler { history += it.revision }), "test")
            fun insert(n: Int) {
                val id = n.toString().padStart(26, '0')
                jdbc.update("insert into emr_event values(?, 'synthetic', ?)", id, n)
                outbox.record(id, "synthetic", n, "records")
            }
            tx.executeWithoutResult { insert(1); it.setRollbackOnly() }
            assertEquals(0, jdbc.queryForObject("select count(*) from oh_clinical_outbox", Int::class.java))
            tx.executeWithoutResult { insert(1); insert(2) }
            val kafka = mutableListOf<StreamCommitted>()
            var offline = true
            val relay = OutboxRelay(jdbc, manager, { check(!offline); kafka += it }, queue)
            val now = System.currentTimeMillis() + 1000
            assertTrue(relay.dispatch(now))
            assertTrue(relay.dispatch(now))
            assertFalse(relay.dispatch(now))
            tx.executeWithoutResult { assertTrue(queue.drain(inbox::accept)) }
            tx.executeWithoutResult { assertTrue(queue.drain(inbox::accept)) }
            assertEquals(listOf(1L, 2L), history)
            offline = false
            assertTrue(relay.dispatch(now + 2000))
            assertTrue(relay.dispatch(now + 2000))
            assertFalse(relay.dispatch(now + 2000))
            assertEquals(listOf(1L, 2L), kafka.map { it.revision })
            for (event in kafka) tx.executeWithoutResult { inbox.accept(event.toByteArray()) }
            assertEquals(listOf(1L, 2L), history)
            assertFalse(queue.drain(inbox::accept))
        }
    }
}
