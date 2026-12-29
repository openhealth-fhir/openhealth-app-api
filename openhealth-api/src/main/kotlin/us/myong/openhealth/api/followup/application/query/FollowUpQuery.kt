package us.myong.openhealth.api.followup.application.query

import us.myong.openhealth.api.followup.application.FollowUpProjection
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.FollowUpChange.Action.*
import us.myong.openhealth.clinic.v1.FollowUpTask.State.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class FollowUpQuery(journal: Journal, user: Caller, private val today: String) : FollowUpProjection(journal, user) {
    fun call(method: String, bytes: ByteArray): ByteArray {
        if (method == "ListAssignedFollowUps") {
            user.scope("emr.followups.read")
            val q = AssignedFollowUpQuery.parseFrom(bytes)
            val assignees = user.grants("emr_assignees")
            permit(q.facilityId in user.grants("emr_facilities") && assignees.isNotEmpty() &&
                (q.assignee.isEmpty() || q.assignee in assignees))
            val rows = tasks(q.facilityId).filter { it.state == OPEN && it.assignee in assignees &&
                (q.assignee.isEmpty() || it.assignee == q.assignee) && it.patientId in user.grants("emr_patients") }
                .sortedWith(compareBy<FollowUpTask> { it.dueDate }.thenBy { it.taskId })
            val (items, info) = user.page(q.page, q.toBuilder().clearPage().build(), rows, today)
            return AssignedFollowUpPage.newBuilder().setFacilityId(q.facilityId).setClinicDate(today)
                .setAssignee(q.assignee).setPage(info).setOpenCount(rows.size)
                .setOverdueCount(rows.count { it.dueDate < today }).setTodayCount(rows.count { it.dueDate == today })
                .addAllRows(items.map { AssignedFollowUp.newBuilder().setFacilityId(q.facilityId)
                    .setTask(it.toBuilder().clearReason().clearEligibleVisits()).build() }).build().toByteArray()
        }
        if (method == "ReadScreeningResult") {
            val q = ScreeningQuery.parseFrom(bytes)
            user.patient(q.patientId)
            val result = journal.load("screenings:${q.patientId}").map { ScreeningResult.parseFrom(it.result) }
                .find { it.identity == q }.found()
            val latest = journal.load("body:${q.patientId}").map { BodyRecordResult.parseFrom(it.result) }
                .filter { it.outcome == BodyRecordResult.Outcome.CREATED }.associateBy { it.panel.panelId }
            return result.toBuilder().clearBodyCitations().addAllBodyCitations(result.bodyCitationsList.map {
                it.toBuilder().setLatest(latest[it.cited.panelId]?.panel ?: it.latest).build()
            }).build().toByteArray()
        }
        val facility = user.grants("emr_facilities").singleOrNull() ?: throw io.grpc.Status.PERMISSION_DENIED.asRuntimeException()
        if (method == "ListFollowUps") {
            val q = PatientQuery.parseFrom(bytes)
            user.patient(q.patientId)
            return FollowUpList.newBuilder().setPatientId(q.patientId).setClinicDate(today)
                .addAllSources(sources(q.patientId)).addAllTasks(tasks(facility).filter { it.patientId == q.patientId }
                    .map(::visits)).build().toByteArray()
        }
        error("Unknown follow-up query")
    }
}
