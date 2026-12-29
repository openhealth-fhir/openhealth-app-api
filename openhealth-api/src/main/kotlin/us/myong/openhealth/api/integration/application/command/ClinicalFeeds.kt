package us.myong.openhealth.api.integration.application.command

import com.google.protobuf.Message
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Service
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*
import us.myong.openhealth.domain.port.AggregateTransaction
import us.myong.openhealth.emr.domain.ClinicalRules

/** In-process entry point for trusted source adapters. Never exposed by HTTP. */
@Service
class ClinicalFeeds(private val journal: Journal, private val transaction: AggregateTransaction) {
    private fun publish(stream: String, row: Message, method: String = row.descriptorForType.name,
                        actor: String = "clinical-feed", metadata: ByteArray = byteArrayOf()) {
        transaction.execute {
            journal.append(stream, journal.load(stream).size + 1, Entry(actor, method, UUID.randomUUID().toString(),
                metadata, row.toByteArray(), Instant.now().toString()))
        }
    }

    fun study(row: StudyDetail) {
        val study = row.study
        ClinicalRules.patient(study.patientId)
        require(study.studyUid.isNotBlank() && row.annotationsList.all {
            it.patientId == study.patientId && it.input.studyUid == study.studyUid
        })
        Instant.parse(study.performedAt)
        publish("studies:${study.patientId}", row)
    }

    fun frame(row: FramePreview) {
        val q = row.identity
        ClinicalRules.patient(q.patientId)
        require(q.frame.frameNumber in 1..row.frameCount && row.gridFingerprint.isNotBlank())
        require(row.width in 1..1024 && row.height in 1..1024 && row.gray8.size() == row.width * row.height)
        require(row.pointsCount <= 256 && row.pointsList.all {
            it.annotation.patientId == q.patientId && it.annotation.input.studyUid == q.studyUid &&
                it.annotation.input.frame == q.frame && it.annotation.input.gridFingerprint == row.gridFingerprint &&
                it.hasX() && it.hasY() && it.x in 0 until row.width && it.y in 0 until row.height
        })
        publish("frames:${q.patientId}", row)
    }

    fun screening(row: ScreeningResult) {
        val id = row.identity.patientId
        ClinicalRules.patient(id)
        require(row.identity.version > 0 && row.identity.screeningId.isNotBlank())
        require(row.bodyCitationsList.all { it.cited.patientId == id && it.latest.patientId == id &&
            it.cited.panelId == it.latest.panelId && it.cited.version in 1..it.latest.version })
        require(row.reportsList.all { it.study.patientId == id && it.report.patientId == id &&
            it.study.studyUid == it.report.input.studyUid && it.report.signedBy.isNotBlank() &&
            it.report.status in listOf(Report.Status.FINAL, Report.Status.AMENDED) })
        publish("screenings:$id", row)
    }

    fun eligibility(row: FollowUpTask) {
        require(row.taskId.isNotBlank() && row.eligibleVisitsList.all { it.patientId == row.patientId })
        publish("eligible:${row.taskId}", row)
    }

    fun queue(row: ReceptionPage) {
        require(row.ticketsList.all { it.facilityId == row.facilityId && it.serviceDate == row.serviceDate &&
            it.ticketNumber > 0 } && row.ticketsList.distinctBy { it.ticketNumber }.size == row.ticketsCount)
        publish("queue:${row.facilityId}:${row.serviceDate}", row)
    }

    fun appointment(row: MyAppointment) {
        ClinicalRules.patient(row.patientId)
        require(row.appointmentId.isNotBlank() && row.version > 0)
        publish("appointments:${row.patientId}", row, "Appointment")
    }

    fun offers(subject: String, expires: Instant, row: MyAppointments) {
        ClinicalRules.patient(row.patientId)
        require(subject.isNotBlank() && row.offersList.all { it.patientId == row.patientId })
        publish("appointments:${row.patientId}", row, "Offers", subject, expires.toString().toByteArray())
    }

    fun releasedMessages(row: MyMessages) {
        ClinicalRules.patient(row.patientId)
        require(row.messagesList.all { it.patientId == row.patientId })
        publish("messages:${row.patientId}", row)
    }

    /** Visibility event and complete, explicitly released projection are committed together. */
    fun release(event: MyRelease, visible: MyRecords) {
        val id = event.patientId
        ClinicalRules.patient(id)
        require(visible.patientId == id && visible.measurementsList.all { it.patientId == id } &&
            visible.reportsList.all { it.patientId == id })
        publish("release:$id", visible, metadata = event.toByteArray())
    }
}
