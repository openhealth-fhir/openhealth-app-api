package us.myong.openhealth.api.imaging.application.command

import com.github.f4b6a3.ulid.UlidCreator
import us.myong.openhealth.api.imaging.application.ImagingProjection
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.Annotation
import us.myong.openhealth.api.imaging.application.ReportLedger
import us.myong.openhealth.core.kernel.domain.version
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class ImagingCommand(journal: Journal, user: Caller) : ImagingProjection(journal, user) {
    fun call(method: String, bytes: ByteArray): ByteArray = when (method) {
        "SaveAnnotationRevision" -> {
            val c = AnnotationChange.parseFrom(bytes)
            val id = c.revision.patientId
            user.patient(id, true)
            val h = journal.history("annotations:$id")
            h.change(user.actor, method, c.revision.requestId, c) { now ->
                val study = studies(id)[c.input.studyUid].found()
                require(c.input.frame in study.keyImagesList && c.input.frame.frameNumber > 0 && c.input.label.isNotBlank())
                val old = if (c.annotationId.isEmpty()) null else (study.annotationsList +
                    h.events.map { Annotation.parseFrom(it.result) }).lastOrNull { it.annotationId == c.annotationId }.found()
                require(old == null || old.input.studyUid == c.input.studyUid)
                version(old?.version ?: 0, c.revision.expectedVersion)
                Annotation.newBuilder().setPatientId(id).setInput(c.input).setAuthor(user.actor).setRecordedAt(now)
                    .setAnnotationId(old?.annotationId ?: UlidCreator.getUlid().toString())
                    .setVersion(c.revision.expectedVersion + 1).build()
            }
        }
        else -> {
            val c = ReportChange.parseFrom(bytes)
            val id = c.revision.patientId
            user.patient(id, true)
            if (method in setOf("Issue","Amend","PublishPreliminary","AppendAddendum")) user.scope("emr.report.sign")
            val h = journal.history("reports:$id")
            val result = h.change(user.actor, method, c.revision.requestId, c) { now ->
                val old = if (c.reportId.isEmpty()) null else h.events.asReversed().asSequence()
                    .map { Report.parseFrom(it.result) }.firstOrNull { it.reportId == c.reportId }.found()
                if (c.hasInput()) {
                    val study = studies(id)[c.input.studyUid].found()
                    require(c.input.visitId == study.study.visitId && c.input.orderId == study.study.orderId)
                    require(c.input.findingsList.all { f -> study.keyImagesList.containsAll(f.framesList) })
                }
                ReportLedger(old).decide(method, c, user.actor, now)
            }
            permissions(Report.parseFrom(result)).toByteArray()
        }
    }
}
