package us.myong.openhealth.infrastructure.redis

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import us.myong.openhealth.events.v1.StreamCommitted
import us.myong.openhealth.infrastructure.events.*

class RedisRelayTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "REDIS_TEST_SERVER", matches = ".+")
    fun rollbackFailoverReplay() {
        TestRedis.run { url ->
            EmbeddedPostgres.start().use { pg ->
                val source = pg.postgresDatabase
                val jdbc = JdbcTemplate(source)
                jdbc.execute("CREATE TABLE emr_event(event_id CHAR(26) PRIMARY KEY,patient_id text,revision int)")
                jdbc.execute(javaClass.getResource("/db/clinical-events.sql")!!.readText())
                val manager = DataSourceTransactionManager(source)
                val tx = TransactionTemplate(manager)
                val outbox = ClinicalOutbox(jdbc)
                RedisQueue(url, "test", "test", null).use { queue ->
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
                    val relay = OutboxRelay(jdbc, manager, {
                        assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
                        check(!offline)
                        kafka += it
                    }, queue)
                    val now = System.currentTimeMillis() + 1000
                    assertTrue(relay.dispatch(now))
                    assertTrue(relay.dispatch(now))
                    assertFalse(relay.dispatch(now))
                    assertTrue(queue.drain { bytes -> tx.executeWithoutResult { inbox.accept(bytes) } })
                    assertTrue(queue.drain { bytes -> tx.executeWithoutResult { inbox.accept(bytes) } })
                    assertEquals(listOf(1L, 2L), history)
                    offline = false
                    assertTrue(relay.dispatch(now + 2000))
                    assertTrue(relay.dispatch(now + 2000))
                    assertFalse(relay.dispatch(now + 2000))
                    assertEquals(listOf(1L, 2L), kafka.map { it.revision })
                    for (event in kafka) tx.executeWithoutResult { inbox.accept(event.toByteArray()) }
                    assertEquals(listOf(1L, 2L), history)
                    tx.executeWithoutResult { insert(3) }
                    val newer = OutboxRelay(jdbc, manager, { error("broker down") }, queue)
                    val stale = OutboxRelay(jdbc, manager, {
                        assertFalse(newer.dispatch(now + 3000))
                        assertTrue(newer.dispatch(now + 34000))
                    }, queue)
                    assertTrue(stale.dispatch(now + 3000))
                    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM oh_clinical_outbox WHERE NOT delivered AND attempts=2 AND queued", Int::class.java))
                    assertTrue(relay.dispatch(now + 38000))
                }
            }
        }
    }
}
