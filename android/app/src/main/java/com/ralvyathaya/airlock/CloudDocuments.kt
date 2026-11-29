package com.ralvyathaya.airlock

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

internal class CloudDocuments(app: FirebaseApp) {
    val auth = FirebaseAuth.getInstance(app)
    private val firestore = FirebaseFirestore.getInstance(app)
    private val documents = firestore.collection("documents")

    fun listen(ownerUid: String, onChange: (Result<List<ApprovedDocument>>) -> Unit) =
        documents.whereEqualTo("ownerUid", ownerUid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                onChange(Result.failure(error))
            } else if (snapshot != null) {
                val approved = snapshot.documents
                    .filterNot { it.metadata.hasPendingWrites() }
                    .sortedByDescending { it.getTimestamp("updatedAt") }
                    .mapNotNull { it.approvedDocument(ownerUid) }
                onChange(Result.success(approved))
            }
        }

    suspend fun sync(ownerUid: String, document: ApprovedDocument) {
        check(auth.currentUser?.uid == ownerUid)
        val ref = documents.document(document.id)
        firestore.runTransaction { transaction ->
            val stored = transaction.get(ref)
            if (stored.exists()) {
                check(stored.approvedDocument(ownerUid) == document)
            } else {
                transaction.set(ref, document.firestoreRecord(ownerUid, FieldValue.serverTimestamp()))
            }
        }.await()
    }

    private fun DocumentSnapshot.approvedDocument(ownerUid: String): ApprovedDocument? {
        if (getString("ownerUid") != ownerUid || getLong("schemaVersion") != 1L ||
            getBoolean("approvedForSync") != true || getString("status") != "approved" ||
            getString("id") != id
        ) return null

        return ApprovedDocument(
            id = id,
            title = getString("title") ?: return null,
            sanitizedText = getString("sanitizedText") ?: return null,
            redactionCount = getLong("redactionCount")?.toInt() ?: return null,
        )
    }
}
