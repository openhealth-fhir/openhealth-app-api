package us.myong.openhealth.api.personal.application.query

import us.myong.openhealth.clinic.v1.MyAppointment
import us.myong.openhealth.clinic.v1.MyAppointments
import us.myong.openhealth.clinic.v1.MyBookingOffer

/** Include the matching appointment on every page carrying a move or cancellation. */
internal fun appointmentPages(
    appointments: List<MyAppointment>,
    offers: List<MyBookingOffer>,
    limit: Int,
): List<MyAppointments> {
    require(limit in 1..100)
    val (book, changes) = offers.partition { it.action == MyBookingOffer.Action.BOOK }
    val byId = changes.groupBy { it.appointmentId }
    val choices = book.iterator()
    val pages = mutableListOf<MyAppointments>()
    fun emit(rows: List<MyAppointment>, linked: List<MyBookingOffer>) {
        val page = MyAppointments.newBuilder().addAllAppointments(rows).addAllOffers(linked)
        while (page.offersCount < 20 && choices.hasNext()) page.addOffers(choices.next())
        pages.add(page.build())
    }
    for (rows in appointments.chunked(limit)) {
        val linked = rows.flatMap { byId[it.appointmentId].orEmpty() }
        emit(rows, linked.take(20))
        for (extra in linked.drop(20).chunked(20)) {
            val ids = extra.mapTo(mutableSetOf()) { it.appointmentId }
            emit(rows.filter { it.appointmentId in ids }, extra)
        }
    }
    while (choices.hasNext() || pages.isEmpty()) emit(emptyList(), emptyList())
    return pages
}
