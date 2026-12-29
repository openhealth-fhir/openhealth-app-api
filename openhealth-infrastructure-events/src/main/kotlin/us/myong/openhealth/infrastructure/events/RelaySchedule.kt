package us.myong.openhealth.infrastructure.events

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = ["openhealth.events.worker"], havingValue = "true")
class RelaySchedule(private val relay: OutboxRelay, private val inbox: ClinicalInbox,
                    private val fallbacks: List<FallbackQueue>) {
    @Scheduled(fixedDelayString = "\${openhealth.events.poll-ms:250}")
    fun publish() {
        repeat(32) { if (!relay.dispatch()) return }
    }

    @Scheduled(fixedDelayString = "\${openhealth.events.poll-ms:250}")
    fun project() {
        for (fallback in fallbacks) {
            try {
                for (i in 1..32) if (!fallback.drain(inbox::accept)) break
            } catch (e: RuntimeException) {
                org.slf4j.LoggerFactory.getLogger(javaClass).warn("Queue poll failed, queue={}, cause={}",
                    fallback.javaClass.simpleName, e.javaClass.simpleName)
            }
        }
    }
}
