package us.myong.openhealth.api.followup.application.command

import us.myong.openhealth.core.followup.domain.FollowUp
import com.github.f4b6a3.ulid.UlidCreator
import java.time.LocalDate
import us.myong.openhealth.api.followup.application.FollowUpProjection
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.FollowUpChange.Action.*
import us.myong.openhealth.clinic.v1.FollowUpTask.State.*
import us.myong.openhealth.core.kernel.domain.allowed
import us.myong.openhealth.core.kernel.domain.version
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class FollowUpCommand(journal: Journal, user: Caller) : FollowUpProjection(journal, user) {
    fun call(method: String, bytes: ByteArray): ByteArray {
        val facility = user.grants("emr_facilities").singleOrNull() ?: throw io.grpc.Status.PERMISSION_DENIED.asRuntimeException()
        val c = FollowUpChange.parseFrom(bytes)
        val id = c.revision.patientId
        user.patient(id, true)
        require(c.source.patientId == id)
        val h = journal.history("tasks:$facility")
        return h.change(user.actor, method, c.revision.requestId, c) {
            val t = if (c.action == SCHEDULE) {
                require(c.taskId.isEmpty() && c.source in sources(id))
                FollowUpTask.newBuilder().setPatientId(id).setTaskId(UlidCreator.getUlid().toString())
                    .setSource(c.source).setState(OPEN)
            } else {
                val old = h.events.asReversed().asSequence().map { FollowUpTask.parseFrom(it.result) }
                    .find { it.patientId == id && it.taskId == c.taskId }.found()
                allowed(old.state == OPEN && old.source == c.source)
                visits(old).toBuilder()
            }
            version(t.version, c.revision.expectedVersion)
            if (c.action == RESCHEDULE || c.action == CANCEL) require(c.revision.reason.isNotBlank())
            when (c.action) {
                SCHEDULE, RESCHEDULE -> {
                    require(c.assignee.isNotBlank())
                    LocalDate.parse(c.dueDate)
                    t.setAssignee(c.assignee).setDueDate(c.dueDate)
                }
                COMPLETE -> {
                    FollowUp(id, t.state == OPEN).complete(c.visitId, t.eligibleVisitsList.associate { it.visitId to it.patientId })
                    t.setVisitId(c.visitId).setState(COMPLETED)
                }
                CANCEL -> t.state = CANCELLED
                else -> throw IllegalArgumentException()
            }
            t.clearEligibleVisits().setVersion(t.version + 1).setReason(c.revision.reason).build()
        }
    }
}
