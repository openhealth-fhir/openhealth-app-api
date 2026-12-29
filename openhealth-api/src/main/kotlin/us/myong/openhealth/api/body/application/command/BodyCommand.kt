package us.myong.openhealth.api.body.application.command

import us.myong.openhealth.api.body.application.BodyProjection
import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal class BodyCommand(journal: Journal, user: Caller) : BodyProjection(journal, user) {
    fun call(method: String, bytes: ByteArray): ByteArray {
        val c = BodyChange.parseFrom(bytes)
        user.patient(c.revision.patientId, true)
        val h = journal.history("body:${c.revision.patientId}")
        val result = h.change(user.actor, method, c.revision.requestId, c) { ledger(h).decide(method, c, it) }
        return if (method == "RecordOrMatch") result else BodyRecordResult.parseFrom(result).panel.toByteArray()
    }
}
