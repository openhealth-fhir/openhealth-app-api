package us.myong.openhealth.api.care.application

import us.myong.openhealth.api.followup.application.command.FollowUpCommand
import us.myong.openhealth.api.followup.application.query.FollowUpQuery
import us.myong.openhealth.api.reception.application.query.ReceptionQuery
import us.myong.openhealth.api.kernel.application.Caller
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal

object CareOperations {
    fun followUpCommand(journal: Journal, user: Caller, method: String, bytes: ByteArray) =
        FollowUpCommand(journal, user).call(method, bytes)

    fun followUpQuery(journal: Journal, user: Caller, method: String, bytes: ByteArray, today: String) =
        FollowUpQuery(journal, user, today).call(method, bytes)

    fun receptionQuery(journal: Journal, user: Caller, method: String, bytes: ByteArray) =
        ReceptionQuery(journal, user).call(method, bytes)
}
