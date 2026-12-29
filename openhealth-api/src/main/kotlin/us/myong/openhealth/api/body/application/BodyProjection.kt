package us.myong.openhealth.api.body.application

import us.myong.openhealth.api.kernel.application.*
import us.myong.openhealth.clinic.v1.*
import us.myong.openhealth.core.kernel.infrastructure.repository.*

internal abstract class BodyProjection(protected val journal: Journal, protected val user: Caller) {
    protected fun ledger(history: History) = BodyLedger(history.events.map {
        BodyRecordResult.parseFrom(it.result)
    }.filter { it.outcome == BodyRecordResult.Outcome.CREATED }.map { it.panel })

}
