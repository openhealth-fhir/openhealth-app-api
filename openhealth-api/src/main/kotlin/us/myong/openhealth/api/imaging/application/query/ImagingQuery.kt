package us.myong.openhealth.api.imaging.application.query

import us.myong.openhealth.api.imaging.application.ImagingProjection
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.Annotation
import us.myong.openhealth.core.kernel.domain.version
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class ImagingQuery(journal: Journal, user: Caller) : ImagingProjection(journal, user) {
    fun call(method: String, bytes: ByteArray): ByteArray = when (method) {
        "ListStudies", "ListWorklist" -> {
            val q = PatientQuery.parseFrom(bytes)
            user.patient(q.patientId)
            val filter = q.toBuilder().clearPage().build()
            require(q.deviceId.isEmpty())
            val from = q.fromTime.takeIf { it.isNotEmpty() }?.let { java.time.Instant.parse(it) }
            val to = q.toTime.takeIf { it.isNotEmpty() }?.let { java.time.Instant.parse(it) }
            val selected = studies(q.patientId).values.map { it.study }.filter {
                (q.studyUid.isEmpty() || it.studyUid == q.studyUid) &&
                    (q.visitId.isEmpty() || it.visitId == q.visitId) &&
                    (from == null || java.time.Instant.parse(it.performedAt) >= from) &&
                    (to == null || java.time.Instant.parse(it.performedAt) <= to)
            }.sortedWith(compareByDescending<Study> { java.time.Instant.parse(it.performedAt) }.thenBy { it.studyUid })
            if (method == "ListStudies") {
                val (rows, info) = user.page(q.page, filter, selected, method)
                StudyList.newBuilder().setPatientId(q.patientId).addAllStudies(rows).setPage(info).build().toByteArray()
            } else {
                val ids = selected.map { it.studyUid }.toSet()
                val rows = reports(q.patientId).asReversed().distinctBy { it.reportId }
                    .filter { it.input.studyUid in ids }.map(::permissions)
                val (items, info) = user.page(q.page, filter, rows, method)
                ReportList.newBuilder().setPatientId(q.patientId).setStudyUid(q.studyUid)
                    .addAllReports(items).setPage(info).build().toByteArray()
            }
        }
        "OpenStudy" -> {
            val q = StudyQuery.parseFrom(bytes)
            user.patient(q.patientId)
            val detail = studies(q.patientId)[q.studyUid].found()
            val saved = journal.load("annotations:${q.patientId}").map { Annotation.parseFrom(it.result) }
            detail.toBuilder().clearAnnotations().addAllAnnotations((detail.annotationsList + saved)
                .filter { it.input.studyUid == q.studyUid }.associateBy { it.annotationId }.values).build().toByteArray()
        }
        "ReadFramePreview" -> {
            val q = FramePreviewQuery.parseFrom(bytes)
            user.patient(q.patientId)
            user.scope("emr.pacs.read")
            require(q.frame.frameNumber > 0)
            journal.load("frames:${q.patientId}").asReversed().asSequence().map { FramePreview.parseFrom(it.result) }
                .firstOrNull { it.identity == q }.found().toByteArray()
        }
        "ReadHistory" -> {
            val q = ReportQuery.parseFrom(bytes)
            user.patient(q.patientId)
            val rows = reports(q.patientId).filter { it.reportId == q.reportId && it.input.studyUid == q.studyUid }
            version(rows.lastOrNull().found().version, q.expectedVersion)
            ReportList.newBuilder().setPatientId(q.patientId).setStudyUid(q.studyUid)
                .addAllReports(rows.reversed().map(::permissions)).build().toByteArray()
        }
        "ReadAttachment" -> {
            val q = AttachmentQuery.parseFrom(bytes)
            user.patient(q.patientId)
            val events = journal.load("reports:${q.patientId}").map { Report.parseFrom(it.result) to it }
            val matching = events.filter { it.first.reportId == q.reportId && it.first.input.studyUid == q.studyUid }
            matching.find { it.first.version == q.version && q.attachmentRef in it.first.input.attachmentRefsList }.found()
            val source = matching.find { it.first.pdfRequestId.isNotEmpty() &&
                it.first.input.attachmentRefsList.lastOrNull() == q.attachmentRef }.found()
            ReportAttachment.newBuilder().setIdentity(q).setPdf(ReportChange.parseFrom(source.second.command).newPdf)
                .build().toByteArray()
        }
        else -> error("Unknown imaging query")
    }
}
