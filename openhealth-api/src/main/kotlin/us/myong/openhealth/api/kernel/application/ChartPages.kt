package us.myong.openhealth.api.kernel.application

import com.google.protobuf.Message
import io.grpc.Status
import java.util.UUID
import us.myong.openhealth.clinic.v1.*

import us.myong.openhealth.core.kernel.infrastructure.repository.PageCursor

fun <T: Message> Caller.page(q: ChartPageRequest, filter: Message, rows: List<T>,
                            context: String = ""): Pair<List<T>, ChartPageInfo> {
    val limit = if (q.limit == 0) 100 else q.limit
    require(limit in 1..100)
    val hash = java.security.MessageDigest.getInstance("SHA-256")
    fun add(bytes: ByteArray) {
        hash.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
        hash.update(bytes)
    }
    add(actor.toByteArray())
    add(context.toByteArray())
    add(filter.descriptorForType.fullName.toByteArray())
    add(filter.toByteArray())
    hash.update(limit.toByte())
    rows.forEach { add(it.toByteArray()) }
    val digest = java.util.Base64.getEncoder().encodeToString(hash.digest())
    val now = System.currentTimeMillis()
    val cursor = if (q.token.isEmpty()) {
        require(q.snapshotId.isEmpty())
        PageCursor(UUID.randomUUID().toString(), digest, 1, now + 300000)
    } else cursors.get("clinic:${q.token}")?.takeIf {
        it.position.toLong() <= (rows.size.toLong() + limit - 1) / limit && it.expires > now && it.digest == digest && it.snapshot == q.snapshotId
    } ?: throw Status.ABORTED.asRuntimeException()
    fun link(n: Int) = UUID.randomUUID().toString().also {
        cursors.put("clinic:$it", cursor.copy(position = n))
    }
    val offset = (cursor.position - 1) * limit
    val info = ChartPageInfo.newBuilder().setNumber(cursor.position).setSnapshotId(cursor.snapshot)
    if (offset > 0) info.previousToken = link(cursor.position - 1)
    if (offset + limit < rows.size) info.nextToken = link(cursor.position + 1)
    return rows.subList(offset, minOf(offset + limit, rows.size)) to info.build()
}
