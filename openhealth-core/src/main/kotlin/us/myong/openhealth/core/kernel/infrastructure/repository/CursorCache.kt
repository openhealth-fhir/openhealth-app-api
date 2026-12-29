package us.myong.openhealth.core.kernel.infrastructure.repository

interface CursorCache {
    fun get(token: String): PageCursor?
    fun put(token: String, cursor: PageCursor)
}
