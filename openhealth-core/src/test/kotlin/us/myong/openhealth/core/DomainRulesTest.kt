package us.myong.openhealth.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import us.myong.openhealth.core.body.domain.ExternalTest
import us.myong.openhealth.core.body.domain.PanelIdentity
import us.myong.openhealth.core.followup.domain.FollowUp
import us.myong.openhealth.core.imaging.domain.Publication
import us.myong.openhealth.core.kernel.domain.InvalidTransition
import us.myong.openhealth.core.kernel.domain.RevisionConflict
import us.myong.openhealth.core.personal.domain.VisitConfirmation

class DomainRulesTest {
    @Test fun correctionKeepsSourceTimeAndVisit() {
        val panel = PanelIdentity(ExternalTest("meter", "device", "external"), "2026-01-01T09:00:00+09:00", "v", "s")
        panel.revise(panel, 2, 2, false, "review")
        for (other in listOf(panel.copy(measuredAt = "2026-01-01T00:00:00Z"), panel.copy(visit = "other"),
            panel.copy(screening = "other"), panel.copy(key = panel.key.copy(test = "other")))) {
            assertThrows(IllegalArgumentException::class.java) { panel.revise(other, 2, 2, false, "review") }
        }
        assertThrows(RevisionConflict::class.java) { panel.revise(panel, 2, 1, false, "review") }
        assertThrows(InvalidTransition::class.java) { panel.revise(panel, 2, 2, true, "review") }
    }

    @Test fun publicationRequiresSavedVersionAndPreservesReceipts() {
        assertThrows(InvalidTransition::class.java) { Publication.NEW.advance("Issue") }
        val draft = Publication.NEW.advance("SaveDraft")
        assertThrows(InvalidTransition::class.java) { draft.advance("Acknowledge") }
        val signed = draft.advance("PublishPreliminary").advance("Issue")
        assertEquals(Publication.FINAL, signed.advance("Acknowledge"))
        assertEquals(Publication.AMENDED, signed.advance("AppendAddendum"))
        assertThrows(InvalidTransition::class.java) { signed.advance("SaveDraft") }
    }

    @Test fun visitMustStillBeEligibleForThisPatient() {
        val follow = FollowUp("mine", true)
        follow.complete("v", mapOf("v" to "mine"))
        assertThrows(InvalidTransition::class.java) { follow.complete("v", mapOf("v" to "other")) }
        assertThrows(InvalidTransition::class.java) { follow.complete("v", emptyMap()) }
    }

    @Test fun pendingConfirmationCannotBeDuplicated() {
        val visit = VisitConfirmation(2, completed = true, eligible = true, pending = false)
        visit.request(2)
        assertThrows(RevisionConflict::class.java) { visit.request(1) }
        assertThrows(InvalidTransition::class.java) { visit.copy(pending = true).request(2) }
    }
}
