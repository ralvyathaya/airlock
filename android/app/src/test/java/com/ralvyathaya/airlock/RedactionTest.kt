package com.ralvyathaya.airlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactionTest {
    @Test fun redactsContactsWhilePreservingContractTerms() {
        val original = "Email ada@example.com or call +1 (415) 555-0123. Pay $2,400 by 2026-12-05."
        val reviewed = redactContacts(original)

        assertEquals("Email [EMAIL_1] or call [PHONE_1]. Pay $2,400 by 2026-12-05.", reviewed.text)
        assertEquals(listOf("ada@example.com", "+1 (415) 555-0123"), reviewed.replacements.map { it.original })
    }

    @Test fun reusesTokensAndSkipsExistingPlaceholders() {
        val original = "[EMAIL_1] a@example.com b@example.com a@example.com"
        val reviewed = redactContacts(original)

        assertEquals("[EMAIL_1] [EMAIL_2] [EMAIL_3] [EMAIL_2]", reviewed.text)
        assertEquals(2, reviewed.replacements.size)
    }

    @Test fun preservesGroupedAmountsWithCurrencyMarkers() {
        val original = "Pay IDR 15.000.000, EUR 15 000 000, or 15 000 000 USD. Contact +62 812-3456-7890."

        assertEquals(
            "Pay IDR 15.000.000, EUR 15 000 000, or 15 000 000 USD. Contact [PHONE_1].",
            redactContacts(original).text,
        )
    }

    @Test fun appliesOnlyExactLocalSuggestionsAndKeepsTerms() {
        val reviewed = redactContacts("Ann and Annex Studio. Ann is owed 2500. Pay on 2026-12-05. a@example.com")
        val result = applySuggestions(reviewed, listOf(
            EntitySuggestion("PERSON", "Ann"),
            EntitySuggestion("CLIENT", "Annex Studio"),
            EntitySuggestion("PERSON", "Invented Name"),
            EntitySuggestion("PERSON", "2500"),
            EntitySuggestion("CLIENT", "Pay on 2026-12-05"),
            EntitySuggestion("PERSON", "[EMAIL_1]"),
        ))

        assertEquals("[PERSON_1] and [CLIENT_1]. [PERSON_1] is owed 2500. Pay on 2026-12-05. [EMAIL_1]", result.text)
        assertEquals(3, result.replacements.size)
    }

    @Test fun editedReviewRequiresNewApprovalAndCountsRetainedTokens() {
        val draft = Draft(original = "a@example.com b@example.com")
            .copy(review = redactContacts("a@example.com b@example.com"))
            .approve()!!
        assertTrue(draft.approved)
        val edited = draft.editReview("[EMAIL_1] only [CLIENT_4]")

        assertFalse(edited.approved)
        assertEquals(null, edited.approvedDocument())
        assertEquals(2, edited.approve()!!.approvedDocument()!!.redactionCount)
    }

    @Test fun aDraftBoundToAnUploadRetainsTheApprovedSnapshotForRetry() {
        val initial = Draft(original = "a@example.com", review = redactContacts("a@example.com")).approve()!!
        val pending = initial.copy(pendingOwnerUid = "owner")
        assertEquals(pending, pending.editReview("different version"))
        assertEquals(initial.approvedDocument(), pending.approvedDocument())
    }
}
