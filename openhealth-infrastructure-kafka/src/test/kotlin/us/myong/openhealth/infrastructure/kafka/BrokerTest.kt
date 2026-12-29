package us.myong.openhealth.infrastructure.kafka

import java.time.Duration
import java.util.concurrent.TimeUnit
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.common.serialization.ByteArrayDeserializer
import org.apache.kafka.common.serialization.StringDeserializer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.kafka.KafkaProperties
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.test.EmbeddedKafkaKraftBroker
import us.myong.openhealth.events.v1.StreamCommitted

class BrokerTest {
    @Test fun protobufOrderAndCommittedVisibility() {
        val broker = EmbeddedKafkaKraftBroker(1, 3, "clinical")
        broker.afterPropertiesSet()
        val factory = KafkaConfiguration().clinicalProducer(KafkaProperties().apply {
            bootstrapServers = listOf(broker.brokersAsString)
        })
        try {
            val template = KafkaTemplate(factory)
            for (n in 1..3) template.send("clinical", "opaque", StreamCommitted.newBuilder()
                .setStreamKey("opaque").setRevision(n.toLong()).build().toByteArray()).get(15, TimeUnit.SECONDS)
            KafkaConsumer(mapOf("bootstrap.servers" to broker.brokersAsString, "group.id" to "test",
                "auto.offset.reset" to "earliest", "isolation.level" to "read_committed"),
                StringDeserializer(), ByteArrayDeserializer()).use { consumer ->
                consumer.subscribe(listOf("clinical"))
                val rows = mutableListOf<Long>()
                val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
                while (rows.size < 3 && System.nanoTime() < until) {
                    consumer.poll(Duration.ofMillis(500)).forEach {
                        assertEquals("opaque", it.key())
                        rows += StreamCommitted.parseFrom(it.value()).revision
                    }
                }
                assertEquals(listOf(1L, 2L, 3L), rows)
            }
        } finally { factory.reset(); broker.destroy() }
    }
}
