package us.myong.openhealth.infrastructure.pgmq

import java.util.Base64
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.infrastructure.events.ReservationParticipant

@Component
@EnableScheduling
@ConditionalOnProperty(name = ["openhealth.saga.participant", "openhealth.saga.pgmq"], havingValue = "true")
class SagaQueue(private val jdbc: JdbcTemplate, private val participant: ReservationParticipant) {
    @Scheduled(fixedDelay = 200)
    @Transactional
    fun receive() {
        for (context in participant.owned) {
            val queue = "saga_$context"
            val row = jdbc.query("SELECT msg_id,message->>'proto' FROM pgmq.read(?::text,60,1)",
                { rs, _ -> rs.getLong(1) to rs.getString(2) }, queue).singleOrNull() ?: continue
            val reply = participant.handle(context, Base64.getDecoder().decode(row.second))
            jdbc.queryForObject("SELECT * FROM pgmq.send('saga_replies',jsonb_build_object('proto',?::text))",
                Long::class.java, Base64.getEncoder().encodeToString(reply))
            check(jdbc.queryForObject("SELECT pgmq.delete(?::text,?::bigint)", Boolean::class.java, queue, row.first) == true)
        }
    }
}
