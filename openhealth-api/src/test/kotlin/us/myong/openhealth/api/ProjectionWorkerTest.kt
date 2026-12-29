package us.myong.openhealth.api

import com.mongodb.client.MongoClient
import de.bwaldvogel.mongo.MongoServer
import de.bwaldvogel.mongo.backend.memory.MemoryBackend
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.kafka.test.EmbeddedKafkaKraftBroker
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import us.myong.openhealth.api.kernel.presentation.http.ServiceBoundary
import us.myong.openhealth.emr.infrastructure.EventStore
import us.myong.openhealth.emr.v1.RecordEvent

class ProjectionWorkerTest {
    @Test fun serviceRoutes() {
        val prefix = "/api/emr/v1/openhealth.clinic.v1."
        val routes = mapOf("records" to "/api/fhir/Patient", "imaging" to "/dicom-web/studies",
            "personal" to prefix + "PatientRecordsService/ReadMyRecords", "care" to prefix + "ReceptionService/ListQueue")
        for ((owner, path) in routes) {
            for (role in routes.keys + "worker") assertEquals(role == owner, ServiceBoundary(role).accepts(path))
        }
    }

    @Test fun committedOnly() {
        val kafka = EmbeddedKafkaKraftBroker(1, 3, "openhealth.clinical.v1")
        val mongo = MongoServer(MemoryBackend())
        val address = mongo.bind()
        kafka.afterPropertiesSet()
        try {
            EmbeddedPostgres.start().use { pg ->
                val db = JdbcTemplate(pg.postgresDatabase)
                for (script in listOf("/schema.sql", "/desk.sql", "/db/clinical-events.sql"))
                    db.execute(javaClass.getResource(script)!!.readText())
                SpringApplicationBuilder(OpenHealthApplication::class.java).profiles("worker").run(
                    "--server.port=0", "--logging.level.root=WARN",
                    "--emr.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                    "--spring.datasource.url=${pg.getJdbcUrl("postgres", "postgres")}",
                    "--spring.datasource.username=postgres", "--spring.datasource.password=",
                    "--spring.kafka.bootstrap-servers=${kafka.brokersAsString}",
                    "--spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.invalid",
                    "--spring.security.oauth2.resourceserver.jwt.audiences=fixture",
                    "--openhealth.events.pgmq=false", "--openhealth.mongo.uri=mongodb://127.0.0.1:${address.port}"
                ).use { app ->
                    val tx = TransactionTemplate(app.getBean(PlatformTransactionManager::class.java))
                    val store = app.getBean(EventStore::class.java)
                    val events = app.getBean(MongoClient::class.java).getDatabase("openhealth").getCollection("clinical_events")
                    fun append(n: Int) = store.append("synthetic", RecordEvent.newBuilder().setVersion(n)
                        .setRequestId("request-$n").setRecordId("sample").build())
                    tx.executeWithoutResult { append(1); it.setRollbackOnly() }
                    assertEquals(0, db.queryForObject("select count(*) from oh_clinical_outbox", Int::class.java))
                    tx.executeWithoutResult { append(1); append(2) }
                    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
                    while (System.nanoTime() < until &&
                        db.queryForObject("select count(*) from oh_clinical_inbox", Int::class.java) != 2) Thread.sleep(100)
                    assertEquals(2L, events.countDocuments())
                    assertEquals(2, db.queryForObject("select revision from oh_clinical_head", Int::class.java))
                    tx.isReadOnly = true
                    assertEquals(listOf(1, 2), tx.execute { store.load("synthetic").map { it.version } })
                }
            }
        } finally { kafka.destroy(); mongo.shutdownNow() }
    }
}
