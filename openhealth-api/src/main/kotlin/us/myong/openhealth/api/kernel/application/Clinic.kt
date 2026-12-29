package us.myong.openhealth.api.kernel.application

import io.grpc.Status
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import us.myong.openhealth.api.body.application.command.BodyCommand
import us.myong.openhealth.api.body.application.query.BodyQuery
import us.myong.openhealth.api.followup.application.command.FollowUpCommand
import us.myong.openhealth.api.followup.application.query.FollowUpQuery
import us.myong.openhealth.api.imaging.application.command.ImagingCommand
import us.myong.openhealth.api.imaging.application.query.ImagingQuery
import us.myong.openhealth.api.personal.application.command.PersonalCommand
import us.myong.openhealth.api.personal.application.query.PersonalQuery
import us.myong.openhealth.api.reception.application.query.ReceptionQuery
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*
import us.myong.openhealth.domain.port.AggregateTransaction

@Service
class Clinic(private val journal: Journal, private val transaction: AggregateTransaction,
             manager: PlatformTransactionManager,
             @Value("\${clinic.zone:Asia/Seoul}") private val zone: ZoneId) {
    private val readOnly = TransactionTemplate(manager).apply { isReadOnly = true }

    fun call(service: String, method: String, jwt: Jwt, bytes: ByteArray): ByteArray {
        if (jwt.subject.isNullOrBlank() || jwt.expiresAt?.isAfter(Instant.now()) != true)
            throw Status.UNAUTHENTICATED.asRuntimeException()
        val user = Caller(jwt)
        val key = "$service/$method"
        val today = LocalDate.now(zone).toString()
        fun read(operation: () -> ByteArray) = checkNotNull(readOnly.execute { operation() })
        val query = when (key) {
            "BodyCompositionService/List",
            "BodyCompositionService/ListRevisions" ->
                read { BodyQuery(journal, user).call(method, bytes) }
            "ImagingService/ListStudies",
            "ImagingService/OpenStudy",
            "ImagingService/ReadFramePreview" ->
                read { ImagingQuery(journal, user).call(method, bytes) }
            "ImagingReportService/ListWorklist",
            "ImagingReportService/ReadHistory",
            "ImagingReportService/ReadAttachment" ->
                read { ImagingQuery(journal, user).call(method, bytes) }
            "ReceptionService/ListQueue" ->
                read { ReceptionQuery(journal, user).call(method, bytes) }
            "FollowUpService/ReadScreeningResult",
            "FollowUpService/ListAssignedFollowUps",
            "FollowUpService/ListFollowUps" ->
                read { FollowUpQuery(journal, user, today).call(method, bytes) }
            "PatientRecordsService/ReadMyRecords",
            "PatientRecordsService/ListMyAppointments",
            "PatientRecordsService/ListMyMessages",
            "PatientRecordsService/ListMyReleases" ->
                read { PersonalQuery(journal, user).call(method, bytes) }
            else -> null
        }
        if (query != null) return query
        return transaction.execute {
            when (key) {
                "BodyCompositionService/Record",
                "BodyCompositionService/RecordOrMatch",
                "BodyCompositionService/Correct",
                "BodyCompositionService/Void" ->
                    BodyCommand(journal, user).call(method, bytes)
                "ImagingService/SaveAnnotationRevision" ->
                    ImagingCommand(journal, user).call(method, bytes)
                "ImagingReportService/SaveDraft",
                "ImagingReportService/PublishPreliminary",
                "ImagingReportService/Issue",
                "ImagingReportService/Amend",
                "ImagingReportService/AppendAddendum",
                "ImagingReportService/Acknowledge",
                "ImagingReportService/RecordNotification" ->
                    ImagingCommand(journal, user).call(method, bytes)
                "FollowUpService/ChangeFollowUp" ->
                    FollowUpCommand(journal, user).call(method, bytes)
                "PatientRecordsService/ChangeMyAppointment",
                "PatientRecordsService/RequestVisitConfirmation" ->
                    PersonalCommand(journal, user).call(method, bytes)
                else -> throw Status.UNIMPLEMENTED.asRuntimeException()
            }
        }
    }
}
