package us.myong.openhealth.api.personal.application.query

import com.google.protobuf.Message
import java.time.Instant
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.api.personal.application.PersonalProjection
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class PersonalQuery(journal: Journal, user: Caller) : PersonalProjection(journal, user) {
    fun call(method: String, bytes: ByteArray): ByteArray {
        val q = MyRecordsQuery.parseFrom(bytes)
        fun <T: Message> page(rows: List<T>) = user.page(q.page, MyRecordsQuery.getDefaultInstance(), rows, "$method:$id")
        val result: Message = when (method) {
            "ListMyAppointments" -> {
                val limit = q.page.limit.takeUnless { it == 0 } ?: 100
                val ordered = appointments.values.sortedByDescending { Instant.parse(it.startsAt) }
                val pages = appointmentPages(ordered, offers(), limit)
                val (current, info) = user.page(
                    q.page.toBuilder().setLimit(1).build(), MyRecordsQuery.getDefaultInstance(),
                    pages, "$method:$id:$limit",
                )
                current.single().toBuilder().setPatientId(id).setPage(info).build()
            }
            "ListMyMessages" -> {
                val messages = journal.load("messages:$id").lastOrNull()?.let { MyMessages.parseFrom(it.result) }
                val (rows, info) = page(messages?.messagesList.orEmpty().filter { it.patientId == id }
                    .sortedByDescending { Instant.parse(it.releasedAt) })
                MyMessages.newBuilder().setPatientId(id).addAllMessages(rows).setPage(info).build()
            }
            "ListMyReleases" -> {
                val (rows, info) = page(journal.load("release:$id").asReversed()
                    .map { MyRelease.parseFrom(it.command) }.filter { it.patientId == id })
                MyReleases.newBuilder().setPatientId(id).setPage(info).addAllEvents(rows).build()
            }
            else -> {
                val data = journal.load("release:$id").lastOrNull()?.let { MyRecords.parseFrom(it.result) }
                val entries = data?.measurementsList.orEmpty().filter { it.patientId == id }
                    .map { Triple(Instant.parse(it.measuredAt), it.panelId, it as Message) } +
                    data?.reportsList.orEmpty().filter { it.patientId == id }
                        .map { Triple(Instant.parse(it.releasedAt), it.reportId, it as Message) }
                val (rows, info) = page(entries.sortedWith(compareByDescending<Triple<Instant,String,Message>> { it.first }
                    .thenBy { it.second }).map { it.third })
                MyRecords.newBuilder().setPatientId(id).setPage(info).addAllReports(rows.filterIsInstance<ReleasedReport>())
                    .addAllMeasurements(rows.filterIsInstance<ReleasedMeasurement>()).build()
            }
        }
        return result.toByteArray()
    }
}
