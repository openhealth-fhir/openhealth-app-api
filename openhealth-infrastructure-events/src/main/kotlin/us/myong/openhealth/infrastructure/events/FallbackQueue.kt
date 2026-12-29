package us.myong.openhealth.infrastructure.events

interface FallbackQueue {
    fun send(bytes: ByteArray)
    fun drain(accept: (ByteArray) -> Unit): Boolean
}
