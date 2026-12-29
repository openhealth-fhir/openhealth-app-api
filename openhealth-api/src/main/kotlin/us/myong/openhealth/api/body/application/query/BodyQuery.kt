package us.myong.openhealth.api.body.application.query

import java.time.OffsetDateTime
import us.myong.openhealth.api.body.application.BodyProjection
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.domain.version
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class BodyQuery(journal: Journal, user: Caller) : BodyProjection(journal, user) {
    fun call(method: String, bytes: ByteArray): ByteArray {
        if (method == "List") {
            val q = PatientQuery.parseFrom(bytes)
            user.patient(q.patientId)
            require(q.studyUid.isEmpty())
            val from = q.fromTime.takeIf(String::isNotEmpty)?.let { OffsetDateTime.parse(it).toInstant() }
            val to = q.toTime.takeIf(String::isNotEmpty)?.let { OffsetDateTime.parse(it).toInstant() }
            require(from == null || to == null || from <= to)
            val rows = ledger(journal.history("body:${q.patientId}")).current.filter {
                val time = OffsetDateTime.parse(it.input.measuredAt).toInstant()
                (q.deviceId.isEmpty() || q.deviceId == it.input.deviceId) &&
                    (q.visitId.isEmpty() || q.visitId == it.input.visitId) &&
                    (from == null || time >= from) && (to == null || time <= to)
            }.sortedWith(compareByDescending<BodyPanel> { OffsetDateTime.parse(it.input.measuredAt).toInstant() }
                .thenBy { it.panelId })
            val (items, page) = user.page(q.page, q.toBuilder().clearPage().build(), rows, method)
            return BodyHistory.newBuilder().setPatientId(q.patientId).addAllPanels(items).setPage(page).build().toByteArray()
        }
        if (method == "ListRevisions") {
            val q = BodyRevisionQuery.parseFrom(bytes)
            user.patient(q.patientId)
            val all = ledger(journal.history("body:${q.patientId}")).revisions[q.panelId].found()
            version(all.last().version, q.expectedVersion)
            val (prior, page) = user.page(q.page, q.toBuilder().clearPage().build(), all.dropLast(1).reversed())
            return BodyRevisions.newBuilder().setPatientId(q.patientId).setPanelId(q.panelId)
                .setCurrentVersion(q.expectedVersion).addAllPrior(prior).setPage(page).build().toByteArray()
        }
        error("Unknown body query")
    }
}
