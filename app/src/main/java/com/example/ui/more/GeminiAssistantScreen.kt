package com.example.ui.more

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.GeminiAssistantEngine
import com.example.ai.PendingFinancialAction
import com.example.data.model.HisabTransactionEntity
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.preferences.AuraUiSettings
import com.example.hisab.HisabLedgerCalculator
import com.example.security.SecureCredentialStore
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletNeon
import com.example.util.AuraHaptics
import com.example.voice.VoiceNavTarget
import kotlinx.coroutines.launch
import java.util.UUID

private data class AssistantChatBubble(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val badge: String? = null
)

@Composable
fun GeminiAssistantScreen(
    assistantEngine: GeminiAssistantEngine,
    credentialStore: SecureCredentialStore,
    preferences: AuraPreferencesManager,
    uiSettings: AuraUiSettings,
    onNavigate: (VoiceNavTarget) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current

    BackHandler { onBack() }

    val messages = remember {
        mutableStateListOf(
            AssistantChatBubble(
                isUser = false,
                text = "Aura Assistant ready. Works 100% locally for music, Notebook, and My Hisaab commands—or connect your personal Gemini API key below for flexible natural language.",
                badge = if (uiSettings.geminiLocalOnlyMode) "Local Mode" else "Gemini Optional"
            )
        )
    }

    var inputText by remember { mutableStateOf("") }
    var isProcessing by remember { mutableStateOf(false) }
    var pendingFinancialAction by remember { mutableStateOf<PendingFinancialAction?>(null) }

    // Secure API Key Config dialog
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var apiKeyInput by remember { mutableStateOf("") }
    var hasApiKey by remember { mutableStateOf(credentialStore.hasGeminiApiKey()) }
    var maskedKey by remember { mutableStateOf(credentialStore.maskSecret(credentialStore.getGeminiApiKey())) }

    fun submitCommand(commandText: String) {
        val clean = commandText.trim()
        if (clean.isEmpty() || isProcessing) return
        messages.add(AssistantChatBubble(isUser = true, text = clean))
        inputText = ""
        isProcessing = true
        scope.launch {
            val response = assistantEngine.handleCommand(
                rawInput = clean,
                localOnlyMode = uiSettings.geminiLocalOnlyMode,
                onNavigate = onNavigate
            )
            messages.add(
                AssistantChatBubble(
                    isUser = false,
                    text = response.replyText,
                    badge = if (response.usedGeminiApi) "Gemini API" else "Local Engine"
                )
            )
            pendingFinancialAction = response.pendingFinancialAction
            isProcessing = false
        }
    }

    val manualMicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                submitCommand(spoken)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBottom)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("gemini_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Intelligent App Assistant", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Optional Gemini API • Safe local fallback", color = palette.textSecondary, fontSize = 11.sp)
            }
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = VioletNeon, modifier = Modifier.size(24.dp))
        }

        // Secure API Key & Mode Configuration Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, VioletNeon.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = CyanBright, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("Personal Gemini API Key", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(maskedKey, color = if (hasApiKey) EmeraldNeon else palette.textSecondary, fontSize = 11.sp)
                        }
                    }
                    TextButton(
                        onClick = {
                            apiKeyInput = ""
                            showApiKeyDialog = true
                        },
                        modifier = Modifier.testTag("gemini_edit_key_button")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = CyanBright, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Edit Key", color = CyanBright, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Local-Only Offline Fallback Mode", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (uiSettings.geminiLocalOnlyMode) {
                                "Active: Zero internet calls. All 17 commands run locally."
                            } else if (hasApiKey) {
                                "Gemini API enabled with automatic local fallback."
                            } else {
                                "No API key set — automatically using local engine."
                            },
                            color = palette.textSecondary,
                            fontSize = 10.sp
                        )
                    }
                    Switch(
                        checked = uiSettings.geminiLocalOnlyMode,
                        onCheckedChange = { enabled ->
                            preferences.setGeminiLocalOnlyMode(enabled)
                            AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = CyanNeon)
                    )
                }

                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = AmberNeon, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Security note: Your personal key is encrypted in Android Keystore and never hardcoded in source code. Never share this personal APK with others; production multi-user apps should route AI keys through a secure backend proxy.",
                        color = palette.textSecondary,
                        fontSize = 10.sp,
                        lineHeight = 13.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Quick Example Command Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "Total receivable",
                "Total payable",
                "Pause music",
                "Next song",
                "Open Notebook",
                "Open My Hisaab",
                "Add to favorites"
            ).forEach { chip ->
                AssistChip(
                    onClick = { submitCommand(chip) },
                    label = { Text(chip, fontSize = 11.sp, color = palette.textPrimary) }
                )
            }
        }

        // Chat Feed
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { bubble ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (bubble.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (bubble.isUser) CyanNeon.copy(alpha = 0.2f) else palette.surface,
                        border = BorderStroke(
                            1.dp,
                            if (bubble.isUser) CyanNeon.copy(alpha = 0.5f) else palette.borderSubtle
                        ),
                        modifier = Modifier.fillMaxWidth(0.88f)
                    ) {
                        Column(modifier = Modifier.padding(11.dp)) {
                            bubble.badge?.let { badge ->
                                Text(badge, color = VioletNeon, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(2.dp))
                            }
                            Text(bubble.text, color = palette.textPrimary, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                    }
                }
            }
        }

        // Explicit Financial Safety Confirmation Banner (if active)
        pendingFinancialAction?.let { pending ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.5.dp, AmberNeon),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("assistant_financial_confirm_card")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = AmberNeon, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Accounting Safety Confirmation Required", color = AmberNeon, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    when (pending) {
                        is PendingFinancialAction.SaveTransaction -> {
                            val dir = if (pending.type == HisabTransactionEntity.TYPE_RECEIVED) "Money Received" else "Money Given"
                            Text(
                                text = "Customer: ${pending.customer.name}\nAmount: ${HisabLedgerCalculator.formatRupees(pending.amountPaise)}\nType: $dir" +
                                    if (pending.description.isNotBlank()) "\nNote: ${pending.description}" else "",
                                color = palette.textPrimary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                        is PendingFinancialAction.CreateCustomer -> {
                            Text(
                                text = "New Customer: ${pending.name}\nMobile: ${pending.phone}",
                                color = palette.textPrimary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val actionToCommit = pending
                                pendingFinancialAction = null
                                scope.launch {
                                    assistantEngine.executeConfirmedFinancialAction(actionToCommit)
                                        .onSuccess { msg ->
                                            AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                            messages.add(AssistantChatBubble(isUser = false, text = msg, badge = "Saved"))
                                        }
                                        .onFailure { err ->
                                            messages.add(AssistantChatBubble(isUser = false, text = "Could not save: ${err.message}", badge = "Error"))
                                        }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldNeon, contentColor = ObsidianBg),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("assistant_confirm_financial_button")
                        ) {
                            Text("Confirm & Save", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                pendingFinancialAction = null
                                messages.add(AssistantChatBubble(isUser = false, text = "Cancelled — no financial record was saved.", badge = "Cancelled"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel", color = RoseNeon, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Bottom Input Bar + Manual Microphone Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a command (e.g. Received 500 from Rahul)")
                    }
                    try {
                        manualMicLauncher.launch(intent)
                    } catch (_: Exception) {
                        messages.add(AssistantChatBubble(isUser = false, text = "Voice input unavailable on this device. Please type your command instead."))
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .background(VioletNeon.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                    .testTag("gemini_manual_mic_button")
            ) {
                Icon(Icons.Default.Mic, contentDescription = "Manual Voice Command", tint = VioletNeon)
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Type a command...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("gemini_command_input")
            )

            IconButton(
                onClick = { submitCommand(inputText) },
                enabled = inputText.isNotBlank() && !isProcessing,
                modifier = Modifier
                    .size(48.dp)
                    .background(CyanNeon, RoundedCornerShape(12.dp))
                    .testTag("gemini_send_button")
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ObsidianBg, strokeWidth = 2.dp)
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send Command", tint = ObsidianBg)
                }
            }
        }
    }

    // Secure Gemini API Key Edit Dialog
    if (showApiKeyDialog) {
        AlertDialog(
            onDismissRequest = { showApiKeyDialog = false },
            title = { Text("Configure Personal Gemini API Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your API key is encrypted locally via Android Keystore (AES-256-GCM) and never hardcoded in code. Leave blank and tap Clear Key to stay strictly local-only.",
                        fontSize = 12.sp,
                        color = palette.textSecondary
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_api_key_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        credentialStore.saveGeminiApiKey(apiKeyInput.trim())
                        hasApiKey = credentialStore.hasGeminiApiKey()
                        maskedKey = credentialStore.maskSecret(credentialStore.getGeminiApiKey())
                        if (hasApiKey) preferences.setGeminiLocalOnlyMode(false)
                        AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                        showApiKeyDialog = false
                    }
                ) { Text("Save Key") }
            },
            dismissButton = {
                Row {
                    if (hasApiKey) {
                        TextButton(
                            onClick = {
                                credentialStore.saveGeminiApiKey(null)
                                hasApiKey = false
                                maskedKey = "Not configured"
                                preferences.setGeminiLocalOnlyMode(true)
                                AuraHaptics.performSettingChanged(view, context, uiSettings.hapticFeedbackEnabled)
                                showApiKeyDialog = false
                            }
                        ) { Text("Clear Key", color = RoseNeon) }
                    }
                    TextButton(onClick = { showApiKeyDialog = false }) { Text("Cancel") }
                }
            }
        )
    }
}
