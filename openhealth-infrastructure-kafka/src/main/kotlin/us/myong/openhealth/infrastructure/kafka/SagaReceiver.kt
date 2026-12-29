package us.myong.openhealth.infrastructure.kafka

import java.util.concurrent.TimeUnit
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component
import us.myong.openhealth.infrastructure.events.ReservationParticipant
import us.myong.openhealth.saga.v1.SagaCommand

@Component
@ConditionalOnProperty(name = ["openhealth.saga.participant"], havingValue = "true")
class SagaReceiver(private val participant: ReservationParticipant,
                   @Qualifier("sagaTemplate") private val template: KafkaTemplate<String, ByteArray>) {
    fun topics() = participant.topics()

    @KafkaListener(topics = ["#{__listener.topics()}"], groupId = "openhealth-participants-v1",
        containerFactory = "sagaListeners", concurrency = "\${openhealth.saga.concurrency:3}")
    fun receive(record: ConsumerRecord<String, ByteArray>) {
        val context = record.topic().removePrefix("openhealth.saga.").removeSuffix(".v1")
        require(record.key() == SagaCommand.parseFrom(record.value()).sagaId)
        val reply = participant.handle(context, record.value())
        template.send("openhealth.saga.replies.v1", record.key(), reply).get(12, TimeUnit.SECONDS)
    }
}
