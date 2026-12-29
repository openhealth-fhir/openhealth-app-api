package us.myong.openhealth.infrastructure.redis

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import us.myong.openhealth.infrastructure.events.ReservationParticipant

@Component
@EnableScheduling
@ConditionalOnProperty(name = ["openhealth.saga.participant", "openhealth.saga.redis"], havingValue = "true")
class RedisParticipant(
    @Value("\${openhealth.streams.url}") url: String,
    @Value("\${openhealth.streams.prefix:openhealth}") prefix: String,
    private val participant: ReservationParticipant
) : AutoCloseable {
    private val streams = RedisStreams(url, prefix)

    @Scheduled(fixedDelay = 100)
    fun receive() {
        for (context in participant.owned) {
            streams.drain("saga:$context") { command ->
                val reply = participant.handle(context, command)
                streams.send("saga:replies", reply)
            }
        }
    }

    override fun close() = streams.close()
}
