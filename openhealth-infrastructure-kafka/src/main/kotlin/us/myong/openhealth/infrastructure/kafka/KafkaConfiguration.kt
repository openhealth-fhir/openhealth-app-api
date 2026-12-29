package us.myong.openhealth.infrastructure.kafka

import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.serialization.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.autoconfigure.kafka.KafkaProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory
import org.springframework.kafka.core.*
import org.springframework.kafka.listener.ContainerProperties
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.util.backoff.FixedBackOff

@Configuration
@ConditionalOnProperty(name = ["openhealth.events.worker"], havingValue = "true")
class KafkaConfiguration {
    @Bean
    fun clinicalProducer(properties: KafkaProperties): DefaultKafkaProducerFactory<String, ByteArray> {
        val config = properties.buildProducerProperties(null)
        config[ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG] = true
        config[ProducerConfig.ACKS_CONFIG] = "all"
        config[ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION] = 5
        config[ProducerConfig.MAX_BLOCK_MS_CONFIG] = 3000
        config[ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG] = 10000
        config[ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG] = 5000
        return DefaultKafkaProducerFactory(config, StringSerializer(), ByteArraySerializer())
    }

    @Bean
    fun clinicalTemplate(@org.springframework.beans.factory.annotation.Qualifier("clinicalProducer") factory: ProducerFactory<String, ByteArray>) = KafkaTemplate(factory)

    @Bean
    fun clinicalListeners(properties: KafkaProperties): ConcurrentKafkaListenerContainerFactory<String, ByteArray> {
        val config = properties.buildConsumerProperties(null)
        config[ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG] = false
        config[ConsumerConfig.AUTO_OFFSET_RESET_CONFIG] = "earliest"
        config[ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG] = false
        return ConcurrentKafkaListenerContainerFactory<String, ByteArray>().apply {
            consumerFactory = DefaultKafkaConsumerFactory(config, StringDeserializer(), ByteArrayDeserializer())
            containerProperties.ackMode = ContainerProperties.AckMode.RECORD
            setCommonErrorHandler(DefaultErrorHandler(FixedBackOff(2000, FixedBackOff.UNLIMITED_ATTEMPTS)).apply {
                setClassifications(emptyMap(), true)
            })
        }
    }
}
