package us.myong.openhealth.core.kernel.infrastructure.repository

/** Opaque metadata only. A projection must still check digest, expiry and scope on every read. */
data class PageCursor(val snapshot: String, val digest: String, val position: Int, val expires: Long)
