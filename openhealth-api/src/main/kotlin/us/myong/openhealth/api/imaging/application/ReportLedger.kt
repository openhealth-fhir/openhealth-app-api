package us.myong.openhealth.api.imaging.application

import com.github.f4b6a3.ulid.UlidCreator
import us.myong.openhealth.core.imaging.domain.Publication
import java.time.OffsetDateTime
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.Report.Status.*
import us.myong.openhealth.core.kernel.domain.*

@JvmInline value class ReportId(val value: String = UlidCreator.getUlid().toString())

class ReportLedger(private val old: Report?) {
    fun decide(method: String, c: ReportChange, actor: String, now: String): Report {
        version(old?.version ?: 0, c.revision.expectedVersion)
        val number = c.revision.expectedVersion + 1
        val r = (old?.toBuilder() ?: Report.newBuilder().setPatientId(c.revision.patientId)
            .setReportId(ReportId().value)).setVersion(number).setReason(c.revision.reason)
            .clearPdfRequestId().clearCanIssue().clearCanPublishPreliminary().clearCanAppendAddendum()
        val edit = method == "SaveDraft" || method == "Amend"
        require(c.hasInput() == edit && (edit || c.newPdf.isEmpty))
        require(c.hasNotification() == (method == "RecordNotification"))
        require(if (method == "AppendAddendum") c.addendumText.isNotBlank() else c.addendumText.isEmpty())
        require((method == "Acknowledge") == (c.acknowledgeVersion != 0))
        if (edit) {
            val refs = c.input.attachmentRefsList
            require(refs.distinct().size == refs.size && refs.all { old?.input?.attachmentRefsList?.contains(it) == true })
            require(c.input.studyUid.isNotBlank() && (old == null || old.input.studyUid == c.input.studyUid))
            r.input = c.input
            if (!c.newPdf.isEmpty) {
                require(c.newPdf.size() in 5..3145728 && c.newPdf.substring(0, 5).toStringUtf8() == "%PDF-")
                r.inputBuilder.addAttachmentRefs(UlidCreator.getUlid().toString())
                r.pdfRequestId = c.revision.requestId
            }
        }
        val state = old?.let { Publication.valueOf(it.status.name) } ?: Publication.NEW
        r.status = Report.Status.valueOf(state.advance(method).name)
        when (method) {
            "SaveDraft" -> return r.build()
            "PublishPreliminary", "Issue" -> Unit
            "Amend" -> require(c.revision.reason.isNotBlank())
            "AppendAddendum" -> {
                r.addAddenda(ReportAddendum.newBuilder().setVersion(number).setText(c.addendumText.trim())
                    .setSignedBy(actor).setSignedAt(now))
            }
            "Acknowledge" -> {
                allowed(r.acknowledgedVersion != r.contentVersion)
                version(r.contentVersion, c.acknowledgeVersion)
                return r.setAcknowledgedVersion(r.contentVersion).setAcknowledgedBy(actor).setAcknowledgedAt(now).build()
            }
            "RecordNotification" -> {
                val n = c.notification
                version(r.contentVersion, n.contentVersion)
                require(n.recipient.isNotBlank() && n.channel.isNotBlank() && n.requestId == c.revision.requestId)
                OffsetDateTime.parse(n.sentAt)
                return r.addNotifications(n).build()
            }
            else -> error("Unsupported transition")
        }
        require(r.input.impression.isNotBlank() && r.input.findingsCount > 0)
        require(r.input.findingsList.all { f ->
            f.text.isNotBlank() && ((f.size.isEmpty() && f.unit.isEmpty()) ||
                (f.unit in setOf("mm","cm","mm2","cm2","mm3","cm3","mL") &&
                    f.size.matches(Regex("[0-9]+(\\.[0-9]+)?")) && f.size.toBigDecimal().signum() > 0))
        })
        return r.setSignedBy(actor).setSignedAt(now).setContentVersion(number)
            .clearAcknowledgedVersion().clearAcknowledgedAt().clearAcknowledgedBy().build()
    }
}
