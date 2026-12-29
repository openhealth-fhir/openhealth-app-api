package us.myong.openhealth.infrastructure.events

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = ["openhealth.events.worker"], havingValue = "true")
class RelaySchedule(private val relay: OutboxRelay, private val inbox: ClinicalInbox,
                    private val fallback: FallbackQueue?) {
    @Scheduled(fixedDelayString = "\${openhealth.events.poll-ms:250}")
    fun publish() {
        repeat(32) { if (!relay.dispatch()) return }
    }

    @Scheduled(fixedDelayString = "\${openhealth.events.poll-ms:250}")
    fun project() {
        repeat(32) { if (fallback?.drain(inbox::accept) != true) return }
    }
}
