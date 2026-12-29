package us.myong.openhealth.api.personal.application

import us.myong.openhealth.api.personal.application.command.PersonalCommand
import us.myong.openhealth.api.personal.application.query.PersonalQuery
import us.myong.openhealth.api.kernel.application.Caller
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal

object PersonalOperations {
    fun personalCommand(journal: Journal, user: Caller, method: String, bytes: ByteArray) =
        PersonalCommand(journal, user).call(method, bytes)

    fun personalQuery(journal: Journal, user: Caller, method: String, bytes: ByteArray) =
        PersonalQuery(journal, user).call(method, bytes)
}
