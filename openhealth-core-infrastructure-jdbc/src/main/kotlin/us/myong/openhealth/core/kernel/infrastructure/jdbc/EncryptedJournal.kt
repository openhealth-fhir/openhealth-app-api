package us.myong.openhealth.core.kernel.infrastructure.jdbc

import java.security.MessageDigest
import java.util.Base64
import org.springframework.stereotype.Repository
import us.myong.openhealth.core.kernel.infrastructure.repository.Entry
import us.myong.openhealth.core.kernel.infrastructure.repository.Journal
import us.myong.openhealth.emr.infrastructure.EventStore
import us.myong.openhealth.emr.v1.*

@Repository
class EncryptedJournal(private val store: EventStore) : Journal {
    // The reserved prefix cannot match a clinical patient ID or desk stream.
    private fun key(stream: String) = "clinic:" + Base64.getUrlEncoder().withoutPadding()
        .encodeToString(MessageDigest.getInstance("SHA-256").digest(stream.toByteArray()))

    override fun load(stream: String) = store.load(key(stream)).map {
        Entry(it.actor, it.recordId, it.requestId, Base64.getDecoder().decode(it.getFieldsOrThrow("command")),
            Base64.getDecoder().decode(it.getFieldsOrThrow("result")), it.recordedAt)
    }

    override fun append(stream: String, version: Int, event: Entry) {
        val context = when (stream.substringBefore(':')) {
            "annotations", "reports", "studies", "frames" -> "imaging"
            "appointments", "messages", "release", "slot", "offers", "confirmation" -> "personal"
            "tasks", "queue", "screenings", "eligible" -> "care"
            else -> "records"
        }
        store.append(key(stream), RecordEvent.newBuilder().setVersion(version).setActor(event.actor)
            .setRequestId(event.requestId).setRecordId(event.method).setRecordedAt(event.timestamp)
            .setKind(Kind.CUSTOM).setAction(Action.CREATE)
            .putFields("command", Base64.getEncoder().encodeToString(event.command))
            .putFields("result", Base64.getEncoder().encodeToString(event.result)).build(), context)
    }
}
