package us.myong.openhealth.infrastructure.events

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import us.myong.openhealth.saga.v1.SagaCommand
import us.myong.openhealth.saga.v1.SagaReply

@Service
@ConditionalOnProperty(name = ["openhealth.saga.participant"], havingValue = "true")
class ReservationParticipant(private val jdbc: JdbcTemplate, @Value("\${openhealth.service:all}") role: String) {
    private val contexts = listOf("records", "imaging", "care", "personal")
    val owned = contexts.filter { role == "all" || role == it }.also { require(it.isNotEmpty()) }
    fun topics() = owned.map { "openhealth.saga.$it.v1" }.toTypedArray()

    @Transactional
    fun handle(context: String, bytes: ByteArray): ByteArray {
        val cmd = SagaCommand.parseFrom(bytes)
        require(context in owned && cmd.participant == context && cmd.step in 0..127)
        require(cmd.sagaId.matches(Regex("[0-7][0-9A-HJKMNP-TV-Z]{25}")) && cmd.commandId.length in 1..64)
        require(cmd.resource.matches(Regex("[A-Za-z0-9_-]{1,64}")))
        val key = arrayOf(context, cmd.sagaId, cmd.step)
        jdbc.update("INSERT INTO oh_bc_step VALUES(?,?,?,?,'NEW') ON CONFLICT DO NOTHING", *key, cmd.resource)
        val state = jdbc.queryForMap("""SELECT resource_key,status FROM oh_bc_step
            WHERE participant=? AND saga_id=? AND step_no=? FOR UPDATE""", *key)
        check(state["resource_key"] == cmd.resource)
        val status = when {
            cmd.compensate -> {
                jdbc.update("""DELETE FROM oh_bc_claim WHERE participant=? AND saga_id=? AND step_no=?
                    AND resource_key=?""", *key, cmd.resource)
                "RELEASED"
            }
            state["status"] != "NEW" -> state["status"] as String
            jdbc.update("INSERT INTO oh_bc_claim VALUES(?,?,?,?) ON CONFLICT DO NOTHING",
                context, cmd.resource, cmd.sagaId, cmd.step) == 1 -> "ACQUIRED"
            else -> "REJECTED"
        }
        jdbc.update("UPDATE oh_bc_step SET status=? WHERE participant=? AND saga_id=? AND step_no=?", status, *key)
        return SagaReply.newBuilder().setCommandId(cmd.commandId).setSagaId(cmd.sagaId).setParticipant(context)
            .setStep(cmd.step).setCompensate(cmd.compensate)
            .setSuccess(if (cmd.compensate) status == "RELEASED" else status == "ACQUIRED").build().toByteArray()
    }
}
