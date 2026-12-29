package us.myong.openhealth.core.kernel.infrastructure.repository

interface Journal {
    fun load(stream: String): List<Entry>
    fun append(stream: String, version: Int, event: Entry)
}
