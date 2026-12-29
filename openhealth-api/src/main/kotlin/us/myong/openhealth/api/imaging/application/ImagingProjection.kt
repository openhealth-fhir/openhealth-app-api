package us.myong.openhealth.api.imaging.application

import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal abstract class ImagingProjection(protected val journal: Journal, protected val user: Caller) {
    protected fun studies(id: String) = journal.load("studies:$id").map { StudyDetail.parseFrom(it.result) }
        .associateBy { it.study.studyUid }.also { all -> check(all.values.all { it.study.patientId == id }) }

    protected fun reports(id: String) = journal.load("reports:$id").map { Report.parseFrom(it.result) }
    protected fun permissions(r: Report): Report {
        val sign = user.has("emr.write") && user.has("emr.report.sign")
        return r.toBuilder().setCanIssue(sign && r.status in listOf(Report.Status.DRAFT, Report.Status.PRELIMINARY))
            .setCanPublishPreliminary(sign && r.status == Report.Status.DRAFT)
            .setCanAppendAddendum(sign && r.status in listOf(Report.Status.FINAL, Report.Status.AMENDED)).build()
    }

}
