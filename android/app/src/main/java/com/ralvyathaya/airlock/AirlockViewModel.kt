package com.ralvyathaya.airlock

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray

internal enum class Screen { Documents, Edit, Review, Approved }

internal data class AirlockState(
    val firebaseReady: Boolean,
    val screen: Screen = Screen.Documents,
    val drafts: List<Draft> = emptyList(),
    val draft: Draft? = null,
    val synced: ApprovedDocument? = null,
    val remoteDocuments: List<ApprovedDocument> = emptyList(),
    val remoteError: Boolean = false,
    val account: FirebaseUser? = null,
    val showAccount: Boolean = false,
    val analysis: ContractAnalysis? = null,
    val busy: String? = null,
    val notice: String? = null,
    val error: String? = null,
)

internal class AirlockViewModel(application: Application) : AndroidViewModel(application) {
    private val firebase = (application as AirlockApplication).firebase
    private val store = DraftStore(application)
    private val cloud = firebase?.let(::CloudDocuments)
    private val ai = firebase?.let(::AirlockAi)
    private var remoteListener: ListenerRegistration? = null
    private val authListener = FirebaseAuth.AuthStateListener { updateAccount(it.currentUser) }

    var state by mutableStateOf(AirlockState(firebaseReady = firebase != null))
        private set

    init {
        cloud?.auth?.addAuthStateListener(authListener)
        task("Opening drafts…", "Local drafts could not be opened.") {
            val loaded = withContext(Dispatchers.IO) { store.load() }
            state = state.copy(
                drafts = loaded.drafts,
                error = if (loaded.unreadable) "Some local drafts could not be opened." else null,
            )
        }
    }

    override fun onCleared() {
        remoteListener?.remove()
        cloud?.auth?.removeAuthStateListener(authListener)
        super.onCleared()
    }

    fun newDraft() = openDraft(Draft())

    fun openDraft(draft: Draft) {
        if (state.busy != null) return
        if (draft.pendingOwnerUid != null && draft.pendingOwnerUid != state.account?.uid) return
        val screen = when {
            draft.approved -> Screen.Approved
            draft.review != null -> Screen.Review
            else -> Screen.Edit
        }
        state = state.copy(screen = screen, draft = draft, synced = null, analysis = null, notice = null, error = null)
    }

    fun openSynced(document: ApprovedDocument) {
        if (state.busy != null) return
        state = state.copy(
            screen = Screen.Approved, draft = null, synced = document, analysis = null, notice = null, error = null,
        )
    }

    fun setOriginal(text: String) {
        val draft = state.draft ?: return
        if (draft.original == text || draft.pendingOwnerUid != null) return
        state = state.copy(draft = draft.copy(original = text, review = null, approved = false), notice = null, error = null)
    }

    fun editReview(text: String) {
        val draft = state.draft ?: return
        state = state.copy(draft = draft.editReview(text), analysis = null, error = null)
    }

    fun editContract() {
        if (state.draft?.pendingOwnerUid != null || state.busy != null) return
        state = state.copy(screen = Screen.Edit, analysis = null, notice = null, error = null)
    }

    fun reviewAgain() {
        if (state.draft?.pendingOwnerUid != null || state.busy != null) return
        state = state.copy(screen = Screen.Review, analysis = null, notice = null, error = null)
    }

    fun saveAndClose() {
        val draft = state.draft?.takeIf { current ->
            current.original.isNotBlank() || state.drafts.any { it.id == current.id }
        }
        if (draft == null) {
            closeDocument()
            return
        }
        task("Saving draft…", "The draft could not be saved. Your changes are still open.") {
            persist(draft)
            closeDocument()
        }
    }

    fun redact() {
        val draft = state.draft?.takeIf { it.original.isNotBlank() && it.pendingOwnerUid == null } ?: return
        task("Checking this excerpt…", "The privacy review could not be saved. Try again.") {
            val local = withContext(Dispatchers.Default) { redactContacts(draft.original) }
            var reviewed = draft.copy(review = local, approved = false)
            state = state.copy(screen = Screen.Review, draft = reviewed, analysis = null)
            persist(reviewed)

            state = state.copy(busy = "Checking Gemini Nano on this device…")
            val message = if (ai == null) {
                "Pattern detection is ready. Configure Firebase to use Gemini Nano on a compatible device."
            } else {
                try {
                    when (val result = withTimeoutOrNull(30_000) { ai.suggestRedactions(local.text) }) {
                        is LocalSuggestions.Found -> {
                            val suggestions = parseSuggestions(result.json)
                            reviewed = reviewed.copy(review = applySuggestions(local, suggestions))
                            "Gemini Nano checked this excerpt on your device."
                        }
                        is LocalSuggestions.Unavailable -> result.message
                        null -> "The local model took too long. Review the pattern matches and edit the draft."
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    "Gemini Nano could not suggest redactions. Review the pattern matches and edit the draft."
                }
            }
            state = state.copy(draft = reviewed, notice = message)
            if (reviewed.review != local) persist(reviewed)
        }
    }

    fun approve() {
        val draft = state.draft?.approve() ?: return
        task("Saving approval…", "Your approval could not be saved. Try again.") {
            persist(draft)
            state = state.copy(screen = Screen.Approved, draft = draft, notice = null)
        }
    }

    fun sync() {
        val repository = cloud ?: return
        val draft = state.draft ?: return
        val document = draft.approvedDocument() ?: return
        val uid = state.account?.uid ?: return showAccount()
        if (draft.pendingOwnerUid != null && draft.pendingOwnerUid != uid) return

        task("Syncing approved excerpt…", "Sync failed. Connect to the internet and retry this approved version.") {
            val pinned = draft.copy(pendingOwnerUid = uid)
            persist(pinned)
            if (state.account?.uid != uid || state.draft?.id != draft.id) return@task
            state = state.copy(draft = pinned)
            check(withTimeoutOrNull(25_000) { repository.sync(uid, document); true } == true)
            if (state.account?.uid == uid && state.draft?.id == draft.id) {
                state = state.copy(synced = document, draft = null)
            }
            val removed = withContext(Dispatchers.IO) { runCatching { store.delete(draft.id) }.isSuccess }
            if (removed) {
                state = state.copy(drafts = state.drafts.filterNot { it.id == draft.id })
            } else {
                state = state.copy(error = "The excerpt synced, but Airlock could not remove its encrypted local draft.")
            }
        }
    }

    fun analyzeWithCloudConsent() {
        val service = ai ?: return
        val document = state.synced ?: state.draft?.approvedDocument() ?: return
        task("Analyzing approved excerpt…", "Analysis is unavailable. Check your connection or Firebase setup and try again.") {
            val analysis = checkNotNull(withTimeoutOrNull(60_000) { service.analyze(document) })
            val current = state.synced ?: state.draft?.approvedDocument()
            if (current == document) state = state.copy(analysis = analysis)
        }
    }

    fun showAccount() {
        if (state.busy == null) state = state.copy(showAccount = true, error = null)
    }

    fun hideAccount() {
        if (state.busy == null) state = state.copy(showAccount = false, error = null)
    }

    fun authenticate(email: String, password: String, create: Boolean) {
        val auth = cloud?.auth ?: return
        val failure = if (create) "Account creation failed. Check your email, password, and Firebase setup."
        else "Sign-in failed. Check your details and connection."
        task(if (create) "Creating account…" else "Signing in…", failure) {
            val request = if (create) auth.createUserWithEmailAndPassword(email.trim(), password)
            else auth.signInWithEmailAndPassword(email.trim(), password)
            checkNotNull(withTimeoutOrNull(25_000) { request.await() })
            state = state.copy(showAccount = false)
        }
    }

    fun signOut() {
        cloud?.auth?.signOut()
        hideAccount()
    }

    fun retryDocumentList() {
        state.account?.let { updateAccount(it) }
    }

    private suspend fun persist(draft: Draft) {
        withContext(Dispatchers.IO) { store.save(draft) }
        state = state.copy(drafts = listOf(draft) + state.drafts.filterNot { it.id == draft.id })
    }

    private fun closeDocument() {
        state = state.copy(screen = Screen.Documents, draft = null, synced = null, analysis = null, notice = null, error = null)
    }

    private fun updateAccount(user: FirebaseUser?) {
        val changed = state.account?.uid != user?.uid
        if (changed && (state.synced != null || state.draft?.pendingOwnerUid != null)) closeDocument()
        remoteListener?.remove()
        state = state.copy(account = user, remoteDocuments = emptyList(), remoteError = false)
        if (user != null) {
            remoteListener = cloud?.listen(user.uid) { result ->
                if (state.account?.uid == user.uid) {
                    state = state.copy(remoteDocuments = result.getOrDefault(emptyList()), remoteError = result.isFailure)
                }
            }
        }
    }

    private fun task(label: String, failure: String, run: suspend () -> Unit) {
        if (state.busy != null) return
        state = state.copy(busy = label, error = null)
        viewModelScope.launch {
            try {
                run()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                state = state.copy(error = failure)
            } finally {
                state = state.copy(busy = null)
            }
        }
    }
}

private fun parseSuggestions(response: String): List<EntitySuggestion> {
    val trimmed = response.trim()
    val text = if (trimmed.startsWith("```")) trimmed.substringAfter('\n').substringBeforeLast("```").trim()
    else trimmed
    val suggestions = JSONArray(text)
    return List(suggestions.length().coerceAtMost(60)) { index ->
        val entry = suggestions.getJSONObject(index)
        EntitySuggestion(entry.getString("type"), entry.getString("value"))
    }
}
