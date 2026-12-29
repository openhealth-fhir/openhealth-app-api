package us.myong.openhealth.api.kernel.application

import com.google.protobuf.Message
import io.grpc.Status
import java.time.Instant
import us.myong.openhealth.core.kernel.infrastructure.repository.*

class History(val id: String, val events: List<Entry>, private val journal: Journal) {
    fun change(actor: String, method: String, requestId: String, command: Message,
               decide: (String) -> Message): ByteArray {
        require(requestId.matches(Regex("[A-Za-z0-9_-]{1,36}")))
        val bytes = command.toByteArray()
        val replay = events.find { it.requestId == requestId }
        if (replay != null) {
            if (replay.actor != actor || replay.method != method || !replay.command.contentEquals(bytes))
                throw Status.ALREADY_EXISTS.asRuntimeException()
            return replay.result
        }
        val now = Instant.now().toString()
        val result = decide(now).toByteArray()
        journal.append(id, events.size + 1, Entry(actor, method, requestId, bytes, result, now))
        return result
    }
}

fun Journal.history(id: String) = History(id, load(id), this)
