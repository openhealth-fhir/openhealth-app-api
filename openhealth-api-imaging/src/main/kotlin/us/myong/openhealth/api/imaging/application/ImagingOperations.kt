package us.myong.openhealth.api.imaging.application

import us.myong.openhealth.api.imaging.application.command.ImagingCommand
import us.myong.openhealth.api.imaging.application.query.ImagingQuery
import us.myong.openhealth.api.kernel.application.Caller
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal

object ImagingOperations {
    fun imagingCommand(journal: Journal, user: Caller, method: String, bytes: ByteArray) =
        ImagingCommand(journal, user).call(method, bytes)

    fun imagingQuery(journal: Journal, user: Caller, method: String, bytes: ByteArray) =
        ImagingQuery(journal, user).call(method, bytes)
}
