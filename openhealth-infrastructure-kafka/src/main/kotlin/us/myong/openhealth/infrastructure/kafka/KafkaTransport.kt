package us.myong.openhealth.infrastructure.kafka

import java.util.concurrent.TimeUnit
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component
import us.myong.openhealth.events.v1.StreamCommitted
import us.myong.openhealth.infrastructure.events.ChangePublisher
import us.myong.openhealth.infrastructure.events.ClinicalInbox

@Component
@ConditionalOnProperty(name = ["openhealth.events.worker"], havingValue = "true")
class KafkaTransport(@org.springframework.beans.factory.annotation.Qualifier("clinicalTemplate") private val producer: KafkaTemplate<String, ByteArray>, private val inbox: ClinicalInbox,
                     @Value("\${openhealth.events.topic:openhealth.clinical.v1}") private val topic: String) : ChangePublisher {
    override fun publish(change: StreamCommitted) {
        producer.send(topic, change.streamKey, change.toByteArray()).get(12, TimeUnit.SECONDS)
    }

    @KafkaListener(topics = ["\${openhealth.events.topic:openhealth.clinical.v1}"],
        groupId = "\${openhealth.events.group:clinical-projection-v1}",
        concurrency = "\${openhealth.events.concurrency:3}", containerFactory = "clinicalListeners")
    fun receive(value: ByteArray) = inbox.accept(value)
}
