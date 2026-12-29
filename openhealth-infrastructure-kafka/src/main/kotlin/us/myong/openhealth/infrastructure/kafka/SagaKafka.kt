package us.myong.openhealth.infrastructure.kafka

import java.util.concurrent.TimeUnit
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.kafka.KafkaProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.core.*
import org.springframework.kafka.listener.DefaultAfterRollbackProcessor
import org.springframework.kafka.transaction.KafkaTransactionManager
import org.springframework.stereotype.Component
import org.springframework.util.backoff.FixedBackOff
import us.myong.openhealth.infrastructure.events.ReservationParticipant
import us.myong.openhealth.saga.v1.SagaCommand

@Configuration
@ConditionalOnProperty(name = ["openhealth.saga.participant"], havingValue = "true")
class SagaKafka {
    @Bean
    fun sagaFactory(properties: KafkaProperties, @Value("\${openhealth.saga.instance-id}") instance: String) =
        KafkaConfiguration().clinicalProducer(properties).apply {
            require(instance.matches(Regex("[A-Za-z0-9_-]{1,80}")))
            setTransactionIdPrefix("oh-saga-$instance-")
        }

    @Bean
    fun sagaTemplate(@Qualifier("sagaFactory") factory: ProducerFactory<String, ByteArray>) = KafkaTemplate(factory)

    @Bean
    fun sagaListeners(properties: KafkaProperties, @Qualifier("sagaFactory") factory: ProducerFactory<String, ByteArray>) =
        KafkaConfiguration().clinicalListeners(properties).apply {
            setCommonErrorHandler(null)
            containerProperties.kafkaAwareTransactionManager = KafkaTransactionManager(factory)
            setAfterRollbackProcessor(DefaultAfterRollbackProcessor<String, ByteArray>(
                { _, error -> throw error }, FixedBackOff(2000, FixedBackOff.UNLIMITED_ATTEMPTS)))
        }
}
