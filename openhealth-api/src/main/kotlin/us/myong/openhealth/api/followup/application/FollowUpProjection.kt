package us.myong.openhealth.api.followup.application

import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.FollowUpChange.Action.*
import us.myong.openhealth.clinic.v1.FollowUpTask.State.*
import us.myong.openhealth.core.kernel.domain.version
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal abstract class FollowUpProjection(protected val journal: Journal, protected val user: Caller) {
    protected fun tasks(facility: String) = journal.load("tasks:$facility").map { FollowUpTask.parseFrom(it.result) }
        .associateBy { it.taskId }.values

    protected fun visits(t: FollowUpTask): FollowUpTask {
        val builder = t.toBuilder().clearEligibleVisits()
        if (t.state == OPEN) {
            val visits = journal.load("eligible:${t.taskId}").lastOrNull()?.let { FollowUpTask.parseFrom(it.result) }
            if (visits != null && visits.patientId == t.patientId && visits.version == t.version)
                builder.addAllEligibleVisits(visits.eligibleVisitsList.filter { it.patientId == t.patientId })
        }
        return builder.build()
    }

    protected fun sources(id: String): List<FollowUpSource> {
        val screens = journal.load("screenings:$id").map { ScreeningResult.parseFrom(it.result) }
            .filter { it.identity.patientId == id }.associateBy { it.identity.screeningId }.values.map {
                FollowUpSource.newBuilder().setKind(FollowUpSource.Kind.SCREENING).setPatientId(id)
                    .setRecordId(it.identity.screeningId).setVersion(it.identity.version).setTitle(it.summary).build()
            }
        val reports = journal.load("reports:$id").map { Report.parseFrom(it.result) }
            .associateBy { it.reportId }.values.filter { it.status in listOf(Report.Status.FINAL, Report.Status.AMENDED) }
            .map { r -> FollowUpSource.newBuilder().setKind(FollowUpSource.Kind.IMAGING_REPORT)
                .setPatientId(id).setRecordId(r.reportId).setVersion(r.contentVersion).setTitle(r.input.impression)
                .setAcknowledged(r.acknowledgedVersion == r.contentVersion)
                .setNotified(r.notificationsList.any { it.contentVersion == r.contentVersion }).build() }
        return screens + reports
    }

}
