package us.myong.openhealth.core.imaging.domain

import us.myong.openhealth.core.kernel.domain.allowed

enum class Publication {
    NEW, DRAFT, PRELIMINARY, FINAL, AMENDED;

    val signed get() = this == FINAL || this == AMENDED
    val canIssue get() = this == DRAFT || this == PRELIMINARY

    fun advance(action: String): Publication = when (action) {
        "SaveDraft" -> DRAFT.also { allowed(this == NEW || this == DRAFT) }
        "PublishPreliminary" -> PRELIMINARY.also { allowed(this == DRAFT) }
        "Issue" -> FINAL.also { allowed(canIssue) }
        "Amend", "AppendAddendum" -> AMENDED.also { allowed(signed) }
        "Acknowledge", "RecordNotification" -> this.also { allowed(signed) }
        else -> throw IllegalArgumentException()
    }
}
