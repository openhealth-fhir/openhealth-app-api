package us.myong.openhealth.infrastructure.events

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import us.myong.openhealth.saga.v1.SagaCommand
import us.myong.openhealth.saga.v1.SagaReply

class ReservationParticipantTest {
    @Test fun compensationFencesLateForward() {
        val jdbc = JdbcTemplate(DriverManagerDataSource("jdbc:h2:mem:step;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"))
        jdbc.execute(javaClass.getResource("/db/saga-participant.sql")!!.readText())
        val participant = ReservationParticipant(jdbc, "imaging")
        val cmd = SagaCommand.newBuilder().setSagaId("01JCF000000000000000000000")
            .setCommandId("late").setParticipant("imaging").setResource("one")
        fun run(undo: Boolean) = SagaReply.parseFrom(participant.handle("imaging",
            cmd.setCompensate(undo).build().toByteArray())).success
        assertTrue(run(true))
        assertFalse(run(false))
        assertTrue(run(true))
        assertThrows(IllegalArgumentException::class.java) { participant.handle("care", cmd.build().toByteArray()) }
        assertEquals(0, jdbc.queryForObject("SELECT count(*) from oh_bc_claim", Int::class.java))
    }
}
