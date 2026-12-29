package us.myong.openhealth.infrastructure.pgmq

import java.util.Base64
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.infrastructure.events.FallbackQueue

@Repository
@ConditionalOnProperty(name = ["openhealth.events.pgmq"], havingValue = "true")
class PgmqQueue(private val jdbc: JdbcTemplate,
                @Value("\${openhealth.events.queue:clinical_events}") private val name: String) : FallbackQueue {
    init { require(name.matches(Regex("[a-z][a-z0-9_]{0,46}"))) }

    @Transactional(propagation = Propagation.MANDATORY)
    override fun send(bytes: ByteArray) {
        jdbc.queryForObject("SELECT * FROM pgmq.send(?::text, jsonb_build_object('proto', ?::text))",
            Long::class.java, name, Base64.getEncoder().encodeToString(bytes))
    }

    @Transactional
    override fun drain(accept: (ByteArray) -> Unit): Boolean {
        val item = jdbc.query("SELECT msg_id,message->>'proto' FROM pgmq.read(?::text, 60, 1)",
            { row, _ -> row.getLong(1) to row.getString(2) }, name).singleOrNull() ?: return false
        accept(Base64.getDecoder().decode(item.second))
        check(jdbc.queryForObject("SELECT pgmq.delete(?::text, ?::bigint)", Boolean::class.java, name, item.first) == true)
        return true
    }
}
