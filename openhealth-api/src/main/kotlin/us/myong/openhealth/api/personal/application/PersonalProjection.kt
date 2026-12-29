package us.myong.openhealth.api.personal.application

import java.time.Instant
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.MyBookingOffer.Action.*
import us.myong.openhealth.core.kernel.domain.version
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal abstract class PersonalProjection(protected val journal: Journal, protected val user: Caller) {
    protected val id = user.self()
    protected val schedule by lazy { journal.history("appointments:$id") }
    protected val appointments by lazy {
        val rows = mutableMapOf<String, MyAppointment>()
        schedule.events.forEach {
            when (it.method) {
                "Appointment" -> MyAppointment.parseFrom(it.result).also { row -> rows[row.appointmentId] = row }
                "ChangeMyAppointment" -> MyBookingReceipt.parseFrom(it.result).appointment.also { row -> rows[row.appointmentId] = row }
                "RequestVisitConfirmation" -> {
                    val r = VisitConfirmationReceipt.parseFrom(it.result)
                    val key = r.request.appointmentId
                    rows[key] = rows.getValue(key).toBuilder().setConfirmationReference(r.reference)
                        .setCanRequestConfirmation(false).build()
                }
            }
        }
        rows.also { check(it.values.all { row -> row.patientId == id }) }
    }

    protected fun offers(): List<MyBookingOffer> {
        val source = schedule.events.lastOrNull { it.method == "Offers" && it.actor == user.actor } ?: return emptyList()
        if (!Instant.parse(source.command.decodeToString()).isAfter(Instant.now())) return emptyList()
        return MyAppointments.parseFrom(source.result).offersList.filter { o ->
            val old = appointments[o.appointmentId]
            o.patientId == id && (if (o.action == BOOK) o.appointmentId.isEmpty() && o.appointmentVersion == 0
                else old != null && old.version == o.appointmentVersion &&
                    old.state in listOf(MyAppointment.State.REQUESTED, MyAppointment.State.CONFIRMED)) &&
                (o.action == CANCEL || (o.slotId.isNotBlank() && o.slotVersion > 0 &&
                    journal.load("slot:${o.slotId}").size + 1 == o.slotVersion))
        }
    }

}
