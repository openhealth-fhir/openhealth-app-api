package us.myong.openhealth.infrastructure.events

import us.myong.openhealth.events.v1.StreamCommitted

/** Implementations must tolerate redelivery after an external write and before SQL commit. */
fun interface ChangeHandler {
    fun apply(change: StreamCommitted)
}
