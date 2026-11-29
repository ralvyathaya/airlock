package com.ralvyathaya.airlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ApprovedDocumentTest {
    @Test fun firestoreRecordContainsOnlyTheApprovedMvpSchema() {
        val draft = Draft(id = "sample-id", original = "a@example.com", review = redactContacts("a@example.com"))
        val approved = draft.approve()!!.approvedDocument()!!
        val serverTimestamp = Any()
        val record = approved.firestoreRecord("uid-1", serverTimestamp)

        assertEquals(mapOf(
            "schemaVersion" to 1,
            "id" to "sample-id",
            "ownerUid" to "uid-1",
            "title" to "Freelance agreement",
            "sanitizedText" to "[EMAIL_1]",
            "redactionCount" to 1,
            "status" to "approved",
            "approvedForSync" to true,
            "createdAt" to serverTimestamp,
            "updatedAt" to serverTimestamp,
        ), record)
        assertFalse(record.values.contains("a@example.com"))
    }
}
