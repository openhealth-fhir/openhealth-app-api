package us.myong.openhealth.infrastructure.events

import us.myong.openhealth.events.v1.StreamCommitted

fun interface ChangePublisher {
    fun publish(change: StreamCommitted)
}
