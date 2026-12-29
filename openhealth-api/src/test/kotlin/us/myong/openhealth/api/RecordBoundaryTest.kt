package us.myong.openhealth.api

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import us.myong.openhealth.api.imaging.application.ReportLedger
import us.myong.openhealth.api.personal.application.query.appointmentPages
import us.myong.openhealth.clinic.v1.*

class RecordBoundaryTest {
    @Test
    fun everyOfferHasAPageEvenWithoutAppointments() {
        val choices = (1..41).map {
            MyBookingOffer.newBuilder().setOfferId("choice-$it").setAction(MyBookingOffer.Action.BOOK).build()
        }
        val pages = appointmentPages(emptyList(), choices, 100)
        assertEquals(listOf(20, 20, 1), pages.map { it.offersCount })
        assertEquals(choices, pages.flatMap { it.offersList })
        assertEquals(1, appointmentPages(emptyList(), emptyList(), 1).size)
        assertThrows(IllegalArgumentException::class.java) { appointmentPages(emptyList(), choices, 101) }
    }

    @Test
    fun overflowIncludesTheAppointmentRequiredByTheClient() {
        val appointments = listOf("a", "b").map { MyAppointment.newBuilder().setAppointmentId(it).build() }
        val choices = (1..21).map {
            MyBookingOffer.newBuilder().setOfferId("move-$it").setAction(MyBookingOffer.Action.MOVE)
                .setAppointmentId("a").build()
        }
        val pages = appointmentPages(appointments, choices, 1)
        assertEquals(listOf("a", "a", "b"), pages.map { it.appointmentsList.single().appointmentId })
        assertEquals(choices, pages.flatMap { it.offersList })
    }

    @Test
    fun contactMustAlreadyHaveOccurredAtTheCommandInstant() {
        val report = Report.newBuilder().setVersion(1).setContentVersion(1).setStatus(Report.Status.FINAL).build()
        fun contact(time: String): Report {
            val change = ReportChange.newBuilder()
            change.revisionBuilder.setRequestId("notice").setExpectedVersion(1)
            change.notificationBuilder.setSentAt(time).setContentVersion(1)
                .setRequestId("notice").setChannel("fixture").setRecipient("example")
            return ReportLedger(report).decide("RecordNotification", change.build(), "author", "2026-01-01T00:00:00Z")
        }
        assertThrows(IllegalArgumentException::class.java) { contact("2026-01-01T09:00:01+09:00") }
        assertEquals(1, contact("2026-01-01T09:00:00+09:00").notificationsCount)
        assertEquals(0, report.notificationsCount)
    }
}
