package us.myong.openhealth.api.personal.application.command

import us.myong.openhealth.core.personal.domain.VisitConfirmation
import com.github.f4b6a3.ulid.UlidCreator
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.api.personal.application.PersonalProjection
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.clinic.v1.MyBookingOffer.Action.*
import us.myong.openhealth.core.kernel.domain.allowed
import us.myong.openhealth.core.kernel.domain.version
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class PersonalCommand(journal: Journal, user: Caller) : PersonalProjection(journal, user) {
    fun call(method: String, bytes: ByteArray): ByteArray {
        if (method == "ChangeMyAppointment") {
            user.scope("emr.self.write")
            val c = MyBookingRequest.parseFrom(bytes)
            return schedule.change(user.actor, method, c.requestId, c) { now ->
                val o = offers().singleOrNull { it.offerId == c.offerId }.found()
                require(c.action == o.action && c.appointmentId == o.appointmentId &&
                    c.appointmentVersion == o.appointmentVersion && c.slotId == o.slotId && c.slotVersion == o.slotVersion)
                require(o.action in listOf(BOOK, MOVE, CANCEL))
                if (o.action != CANCEL) {
                    journal.append("slot:${o.slotId}", o.slotVersion, Entry(user.actor, "Reserved",
                        c.requestId, c.toByteArray(), byteArrayOf(), now))
                }
                val a = MyAppointment.newBuilder().setPatientId(id).setVersion(o.appointmentVersion + 1)
                    .setAppointmentId(o.appointmentId.ifEmpty { UlidCreator.getUlid().toString() })
                    .setClinic(o.clinic).setService(o.service).setStartsAt(o.startsAt).setEndsAt(o.endsAt)
                    .setState(if (o.action == CANCEL) MyAppointment.State.CANCELLED else MyAppointment.State.REQUESTED)
                MyBookingReceipt.newBuilder().setPatientId(id).setRequest(c).setAppointment(a).build()
            }
        }
        if (method == "RequestVisitConfirmation") {
            user.scope("emr.self.write")
            val c = VisitConfirmationRequest.parseFrom(bytes)
            return schedule.change(user.actor, method, c.requestId, c) { now ->
                val a = appointments[c.appointmentId].found()
                val pending = a.confirmationReference.isNotEmpty() || schedule.events.any { it.method == method &&
                    VisitConfirmationReceipt.parseFrom(it.result).request.appointmentId == a.appointmentId }
                VisitConfirmation(a.version, a.state == MyAppointment.State.COMPLETED,
                    a.canRequestConfirmation, pending).request(c.expectedVersion)
                VisitConfirmationReceipt.newBuilder().setPatientId(id).setRequest(c)
                    .setReference(UlidCreator.getUlid().toString()).setReceivedAt(now).build()
            }
        }
        error("Unknown personal command")
    }
}
