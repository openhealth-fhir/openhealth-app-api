package us.myong.openhealth.api.records.application

import us.myong.openhealth.api.body.application.command.BodyCommand
import us.myong.openhealth.api.body.application.query.BodyQuery
import us.myong.openhealth.api.kernel.application.Caller
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal

object RecordsOperations {
    fun bodyCommand(journal: Journal, user: Caller, method: String, bytes: ByteArray) =
        BodyCommand(journal, user).call(method, bytes)

    fun bodyQuery(journal: Journal, user: Caller, method: String, bytes: ByteArray) =
        BodyQuery(journal, user).call(method, bytes)
}
