package com.ralvyathaya.airlock

import java.util.UUID

internal const val DOCUMENT_TITLE = "Freelance agreement"
internal val placeholderPattern = Regex("""\[(?:EMAIL|PHONE|PERSON|CLIENT|AMOUNT|ADDRESS|ID)_\d+]""")

internal data class Replacement(val original: String, val token: String)
internal data class Review(val text: String, val replacements: List<Replacement>)

internal data class Draft(
    val id: String = UUID.randomUUID().toString(),
    val original: String = "",
    val review: Review? = null,
    val approved: Boolean = false,
    val pendingOwnerUid: String? = null,
) {
    fun editReview(text: String): Draft {
        val current = review ?: return this
        if (pendingOwnerUid != null || current.text == text) return this
        return copy(review = current.copy(text = text), approved = false)
    }

    fun approve(): Draft? = takeIf { review?.text?.isNotBlank() == true }?.copy(approved = true)

    fun approvedDocument(): ApprovedDocument? {
        val text = review?.text ?: return null
        if (!approved || text.isBlank()) return null
        return ApprovedDocument(id, DOCUMENT_TITLE, text, placeholderPattern.findAll(text).count())
    }
}

internal data class ApprovedDocument(
    val id: String,
    val title: String,
    val sanitizedText: String,
    val redactionCount: Int,
) {
    fun firestoreRecord(ownerUid: String, serverTimestamp: Any): Map<String, Any> = mapOf(
        "schemaVersion" to 1,
        "id" to id,
        "ownerUid" to ownerUid,
        "title" to title,
        "sanitizedText" to sanitizedText,
        "redactionCount" to redactionCount,
        "status" to "approved",
        "approvedForSync" to true,
        "createdAt" to serverTimestamp,
        "updatedAt" to serverTimestamp,
    )
}
