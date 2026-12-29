package us.myong.openhealth.api.kernel.application

import io.grpc.Status
import us.myong.openhealth.api.personal.application.PersonalOperations
import us.myong.openhealth.api.care.application.CareOperations
import us.myong.openhealth.api.imaging.application.ImagingOperations
import us.myong.openhealth.api.records.application.RecordsOperations
import java.time.LocalDate
import java.time.ZoneId
import org.springframework.beans.factory.annotation.Value
import us.myong.openhealth.core.kernel.domain.ClinicalIdentity
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*
import us.myong.openhealth.domain.port.AggregateTransaction

@Service
class Clinic(private val journal: Journal, private val transaction: AggregateTransaction,
             manager: PlatformTransactionManager, private val cursors: CursorCache,
             @Value("\${clinic.zone:Asia/Seoul}") private val zone: ZoneId) {
    private val readOnly = TransactionTemplate(manager).apply { isReadOnly = true }

    fun call(service: String, method: String, identity: ClinicalIdentity, bytes: ByteArray): ByteArray {
        val user = Caller(identity, cursors)
        val key = "$service/$method"
        val today = LocalDate.now(zone).toString()
        fun read(operation: () -> ByteArray) = checkNotNull(readOnly.execute { operation() })
        val query = when (key) {
            "BodyCompositionService/List",
            "BodyCompositionService/ListRevisions" ->
                read { RecordsOperations.bodyQuery(journal, user, method, bytes) }
            "ImagingService/ListStudies",
            "ImagingService/OpenStudy",
            "ImagingService/ReadFramePreview" ->
                read { ImagingOperations.imagingQuery(journal, user, method, bytes) }
            "ImagingReportService/ListWorklist",
            "ImagingReportService/ReadHistory",
            "ImagingReportService/ReadAttachment" ->
                read { ImagingOperations.imagingQuery(journal, user, method, bytes) }
            "ReceptionService/ListQueue" ->
                read { CareOperations.receptionQuery(journal, user, method, bytes) }
            "FollowUpService/ReadScreeningResult",
            "FollowUpService/ListAssignedFollowUps",
            "FollowUpService/ListFollowUps" ->
                read { CareOperations.followUpQuery(journal, user, method, bytes, today) }
            "PatientRecordsService/ReadMyRecords",
            "PatientRecordsService/ListMyAppointments",
            "PatientRecordsService/ListMyMessages",
            "PatientRecordsService/ListMyReleases" ->
                read { PersonalOperations.personalQuery(journal, user, method, bytes) }
            else -> null
        }
        if (query != null) return query
        return transaction.execute {
            when (key) {
                "BodyCompositionService/Record",
                "BodyCompositionService/RecordOrMatch",
                "BodyCompositionService/Correct",
                "BodyCompositionService/Void" ->
                    RecordsOperations.bodyCommand(journal, user, method, bytes)
                "ImagingService/SaveAnnotationRevision" ->
                    ImagingOperations.imagingCommand(journal, user, method, bytes)
                "ImagingReportService/SaveDraft",
                "ImagingReportService/PublishPreliminary",
                "ImagingReportService/Issue",
                "ImagingReportService/Amend",
                "ImagingReportService/AppendAddendum",
                "ImagingReportService/Acknowledge",
                "ImagingReportService/RecordNotification" ->
                    ImagingOperations.imagingCommand(journal, user, method, bytes)
                "FollowUpService/ChangeFollowUp" ->
                    CareOperations.followUpCommand(journal, user, method, bytes)
                "PatientRecordsService/ChangeMyAppointment",
                "PatientRecordsService/RequestVisitConfirmation" ->
                    PersonalOperations.personalCommand(journal, user, method, bytes)
                else -> throw Status.UNIMPLEMENTED.asRuntimeException()
            }
        }
    }
}
