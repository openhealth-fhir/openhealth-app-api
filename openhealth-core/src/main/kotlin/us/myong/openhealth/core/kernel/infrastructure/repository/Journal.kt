package us.myong.openhealth.core.kernel.infrastructure.repository

data class Entry(val actor: String, val method: String, val requestId: String, val command: ByteArray,
                 val result: ByteArray, val timestamp: String)

interface Journal {
    fun load(stream: String): List<Entry>
    fun append(stream: String, version: Int, event: Entry)
}
