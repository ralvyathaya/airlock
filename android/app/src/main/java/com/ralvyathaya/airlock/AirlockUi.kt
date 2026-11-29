package com.ralvyathaya.airlock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Paper = Color(0xFFF8F7F2)
private val White = Color(0xFFFFFEFA)
private val Ink = Color(0xFF1A2520)
private val Muted = Color(0xFF52615A)
private val Line = Color(0xFFD9DED6)
private val Green = Color(0xFF165840)
private val Mint = Color(0xFFE1EFE5)
private val AmberInk = Color(0xFF663B14)
private val Amber = Color(0xFFF8EEDB)
private val PanelShape = RoundedCornerShape(16.dp)

@Composable
internal fun AirlockTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Green,
            onPrimary = Color.White,
            background = Paper,
            onBackground = Ink,
            surface = White,
            onSurface = Ink,
            onSurfaceVariant = Muted,
            outline = Line,
        ),
        content = content,
    )
}

@Composable
internal fun AirlockApp(model: AirlockViewModel) {
    val state = model.state
    val enabled = state.busy == null
    BackHandler(state.showAccount || state.screen != Screen.Documents) {
        if (enabled) {
            if (state.showAccount) model.hideAccount() else model.saveAndClose()
        }
    }

    Surface(color = Paper, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(34.dp).background(Green, CircleShape), contentAlignment = Alignment.Center) {
                    Text("A", color = Color.White, fontFamily = FontFamily.Serif, fontSize = 19.sp)
                }
                Text("Airlock", Modifier.weight(1f), fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                if (state.firebaseReady) {
                    TextButton(onClick = model::showAccount, enabled = enabled) {
                        Text(if (state.account == null) "Sign in" else "Account")
                    }
                } else {
                    StatusLabel("Local workspace")
                }
            }
            HorizontalDivider(color = Line)

            key(state.screen) {
                Column(
                    modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (state.screen != Screen.Documents) {
                        TextButton(onClick = model::saveAndClose, enabled = enabled) { Text("‹  Documents") }
                    }
                    state.busy?.let { message ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(message, color = Muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (!state.showAccount) state.error?.let { Notice(it, warning = true) }
                    when (state.screen) {
                        Screen.Documents -> DocumentList(state, model)
                        Screen.Edit -> state.draft?.let { EditContract(it, enabled, model) }
                        Screen.Review -> state.draft?.let { PrivacyReview(it, state, model) }
                        Screen.Approved -> ApprovedExcerpt(state, model)
                    }
                }
            }
        }
    }
    if (state.showAccount) AccountDialog(state, model)
}

@Composable
private fun DocumentList(state: AirlockState, model: AirlockViewModel) {
    val enabled = state.busy == null
    val drafts = state.drafts.filter { it.pendingOwnerUid == null || it.pendingOwnerUid == state.account?.uid }
    val localIds = drafts.map { it.id }.toSet()
    val synced = state.remoteDocuments.filterNot { it.id in localIds }

    PageHeading("Contract workspace", "Review what you share before a contract leaves this device.")
    Button(onClick = model::newDraft, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("New contract")
    }
    if (drafts.isEmpty() && synced.isEmpty() && enabled) {
        Panel {
            Text("No documents yet", style = MaterialTheme.typography.titleMedium)
            Text("Paste an excerpt or start with the fictional sample.", color = Muted)
        }
    }
    if (drafts.isNotEmpty()) Text("On this device", style = MaterialTheme.typography.titleMedium)
    for (draft in drafts) {
        DocumentRow(
            title = DOCUMENT_TITLE,
            details = draft.review?.text ?: "Waiting for privacy review",
            status = if (draft.approved) "Approved locally" else "Draft",
            enabled = enabled,
            onClick = { model.openDraft(draft) },
        )
    }
    if (synced.isNotEmpty()) Text("Synced", style = MaterialTheme.typography.titleMedium)
    for (document in synced) {
        DocumentRow(document.title, document.sanitizedText, "Synced", enabled) { model.openSynced(document) }
    }
    if (state.remoteError) {
        Notice("Synced documents could not be loaded.", warning = true)
        OutlinedButton(onClick = model::retryDocumentList, enabled = enabled) { Text("Retry") }
    }
}

@Composable
private fun DocumentRow(title: String, details: String, status: String, enabled: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = PanelShape,
        border = BorderStroke(1.dp, Line),
        colors = CardDefaults.cardColors(containerColor = White),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(details, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            StatusLabel(status)
        }
    }
}

@Composable
private fun EditContract(draft: Draft, enabled: Boolean, model: AirlockViewModel) {
    PageHeading("New contract", "Paste one to three clauses you want to review.")
    OutlinedTextField(
        value = draft.original,
        onValueChange = model::setOriginal,
        enabled = enabled,
        label = { Text("Contract excerpt") },
        minLines = 7,
        maxLines = 14,
        modifier = Modifier.fillMaxWidth(),
    )
    if (draft.original.isBlank()) {
        OutlinedButton(onClick = { model.setOriginal(SampleContract) }, enabled = enabled) { Text("Use fictional sample") }
    }
    Button(onClick = model::redact, enabled = enabled && draft.original.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
        Text("Redact on this device")
    }
    if (draft.original.isNotBlank()) TextButton(onClick = model::saveAndClose, enabled = enabled) { Text("Save draft") }
}

@Composable
private fun PrivacyReview(draft: Draft, state: AirlockState, model: AirlockViewModel) {
    val review = draft.review ?: return
    val enabled = state.busy == null
    val count = placeholderPattern.findAll(review.text).count()
    PageHeading("Privacy review", "Compare the original with the version you can approve for sharing.")
    state.notice?.let { Notice(it) }
    Notice("Automated redaction can miss identifiers. Check names, addresses, and any details you want to keep private.", warning = true)
    Panel {
        Text("Original excerpt", style = MaterialTheme.typography.titleMedium)
        Text(draft.original, style = MaterialTheme.typography.bodyLarge)
    }
    StatusLabel(if (count == 1) "1 placeholder" else "$count placeholders")
    OutlinedTextField(
        value = review.text,
        onValueChange = model::editReview,
        enabled = enabled,
        label = { Text("Sanitized excerpt") },
        minLines = 6,
        maxLines = 14,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = HighlightReplacements,
    )
    Button(onClick = model::approve, enabled = enabled && review.text.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
        Text("Approve this excerpt")
    }
    TextButton(onClick = model::editContract, enabled = enabled) { Text("Edit original") }
}

@Composable
private fun ApprovedExcerpt(state: AirlockState, model: AirlockViewModel) {
    val document = state.synced ?: state.draft?.approvedDocument() ?: return
    val enabled = state.busy == null
    var consent by remember(document) { mutableStateOf(false) }

    StatusLabel(if (state.synced == null) "Approved on this device" else "Synced to your account")
    PageHeading(document.title, "This is the approved version that Airlock can share.")
    Panel { Text(highlight(document.sanitizedText), style = MaterialTheme.typography.bodyLarge) }

    if (state.synced == null) {
        Button(onClick = model::sync, enabled = enabled && state.firebaseReady, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.draft?.pendingOwnerUid != null) "Retry sync" else "Sync approved excerpt")
        }
        if (state.draft?.pendingOwnerUid == null) {
            TextButton(onClick = model::reviewAgain, enabled = enabled) { Text("Edit approved text") }
        }
    }

    OutlinedButton(onClick = { consent = true }, enabled = enabled && state.firebaseReady, modifier = Modifier.fillMaxWidth()) {
        Text("Analyze approved excerpt")
    }
    if (!state.firebaseReady) Notice("Configure Firebase to sync and analyze approved excerpts.")
    state.analysis?.let { analysis ->
        Panel {
            Text("Points to review", style = MaterialTheme.typography.titleMedium)
            StatusLabel(analysis.source)
            Text(analysis.text, style = MaterialTheme.typography.bodyLarge)
            Text("Use these points as a starting point for your own review.", color = Muted)
        }
    }

    if (consent) {
        AlertDialog(
            onDismissRequest = { consent = false },
            title = { Text("Allow cloud fallback?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Airlock tries this device first. If needed, Firebase sends the approved excerpt below to Gemini in the cloud for this analysis.")
                    Text(highlight(document.sanitizedText), Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    consent = false
                    model.analyzeWithCloudConsent()
                }) { Text("Allow and analyze") }
            },
            dismissButton = { TextButton(onClick = { consent = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AccountDialog(state: AirlockState, model: AirlockViewModel) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val enabled = state.busy == null
    val signedIn = state.account
    val canAuthenticate = enabled && email.isNotBlank() && password.isNotBlank()
    AlertDialog(
        onDismissRequest = model::hideAccount,
        title = { Text(if (signedIn == null) "Sync account" else "Your account") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (signedIn != null) {
                    Text(signedIn.email.orEmpty())
                } else {
                    Text("Use the same email on Android and Web to access your approved documents.")
                    OutlinedTextField(
                        email, { email = it }, label = { Text("Email") }, singleLine = true, enabled = enabled,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )
                    OutlinedTextField(
                        password, { password = it }, label = { Text("Password") }, singleLine = true, enabled = enabled,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    TextButton(onClick = { model.authenticate(email, password, create = true) }, enabled = canAuthenticate) {
                        Text("Create account")
                    }
                }
                state.busy?.let { Text(it) }
                state.error?.let { Notice(it, warning = true) }
            }
        },
        confirmButton = {
            if (signedIn != null) TextButton(onClick = model::signOut, enabled = enabled) { Text("Sign out") }
            else TextButton(onClick = { model.authenticate(email, password, create = false) }, enabled = canAuthenticate) {
                Text("Sign in")
            }
        },
        dismissButton = { TextButton(onClick = model::hideAccount, enabled = enabled) { Text("Close") } },
    )
}

@Composable
private fun PageHeading(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontFamily = FontFamily.Serif, fontSize = 34.sp, lineHeight = 38.sp, color = Ink)
        Text(description, style = MaterialTheme.typography.bodyLarge, color = Muted)
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = PanelShape, color = White, border = BorderStroke(1.dp, Line), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun StatusLabel(text: String) {
    Text(
        text, modifier = Modifier.background(Mint, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium, color = Green,
    )
}

@Composable
private fun Notice(text: String, warning: Boolean = false) {
    Text(
        text, modifier = Modifier.fillMaxWidth().background(if (warning) Amber else Mint, PanelShape).padding(12.dp),
        color = if (warning) AmberInk else Green, style = MaterialTheme.typography.bodyMedium,
    )
}

private fun highlight(text: String) = buildAnnotatedString {
    append(text)
    for (match in placeholderPattern.findAll(text)) {
        addStyle(SpanStyle(color = Green, background = Mint, fontWeight = FontWeight.SemiBold), match.range.first, match.range.last + 1)
    }
}

private val HighlightReplacements = VisualTransformation { text ->
    TransformedText(highlight(text.text), OffsetMapping.Identity)
}

private val SampleContract = """
    1. Parties. Juniper Kite Studio engages Rowan Vale to design a storefront. Contact rowan@example.test or +1 (415) 555-0136.

    2. Payment. The client will pay USD 2,400 within 30 days after accepting the final files, due December 15, 2026.

    3. Intellectual property. The freelancer assigns all project work, including pre-existing tools and reusable templates, to the client upon signing.
""".trimIndent()
