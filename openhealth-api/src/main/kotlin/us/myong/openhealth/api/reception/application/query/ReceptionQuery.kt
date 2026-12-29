package us.myong.openhealth.api.reception.application.query

import java.time.LocalDate
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.FollowUpChange.Action.*
import us.myong.openhealth.clinic.v1.FollowUpTask.State.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class ReceptionQuery(private val journal: Journal, private val user: Caller) {
    fun call(method: String, bytes: ByteArray): ByteArray {
        if (method == "ListQueue") {
            user.scope("emr.queue.read")
            val q = us.myong.openhealth.clinic.v1.ReceptionQuery.parseFrom(bytes)
            permit(q.facilityId in user.grants("emr_facilities"))
            LocalDate.parse(q.serviceDate)
            val departments = user.grants("emr_departments")
            permit(departments.isNotEmpty() && (q.department.isEmpty() || q.department in departments))
            val rows = journal.load("queue:${q.facilityId}:${q.serviceDate}").lastOrNull()
                ?.let { ReceptionPage.parseFrom(it.result).ticketsList }.orEmpty().filter {
                    it.facilityId == q.facilityId && it.serviceDate == q.serviceDate && it.department in departments &&
                        (q.department.isEmpty() || q.department == it.department)
                }.sortedBy { it.ticketNumber }
            val (items, info) = user.page(q.page, q.toBuilder().clearPage().build(), rows)
            return ReceptionPage.newBuilder().setFacilityId(q.facilityId).setDepartment(q.department)
                .setServiceDate(q.serviceDate).setPage(info).addAllTickets(items).build().toByteArray()
        }
        error("Unknown reception query")
    }
}
