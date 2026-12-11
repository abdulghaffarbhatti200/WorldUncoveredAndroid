package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatMessageEntity
import com.example.model.StudioTool
import com.example.model.ToolSpecs
import com.example.ui.ChatUiState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiveStreamingDot
import com.example.ui.components.SelectableGlassChip
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.PrimaryGradientBrush
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel

private val CHAT_STARTER_PROMPTS = listOf(
    "Brainstorm 5 viral YouTube video ideas around mobile productivity",
    "Outline a cinematic 3-act short sci-fi story set on Europa",
    "Explain Kotlin Coroutines vs Flow with clear real-world examples",
    "Write a crisp 30-second launch voiceover for a dark-mode app"
)

@Composable
fun ChatToolScreen(
    messages: List<ChatMessageEntity>,
    chatState: ChatUiState,
    onDraftChange: (String) -> Unit,
    onSelectPersona: (String) -> Unit,
    onSelectStyle: (String) -> Unit,
    onSendMessage: (String?) -> Unit,
    onStopGenerating: () -> Unit,
    onClearChat: () -> Unit,
    onCopyText: (String) -> Unit,
    onSaveMessage: (ChatMessageEntity) -> Unit,
    onDownloadText: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = ToolSpecs.forTool(StudioTool.CHAT)
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, chatState.streamingReply.length) {
        val targetIndex = messages.size + (if (chatState.isLoading) 1 else 0)
        if (targetIndex > 0) {
            listState.animateScrollToItem((targetIndex - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Persona & Style Toolbar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassBadge(
                        text = chatState.persona,
                        accentColor = ElectricViolet,
                        leadingIcon = Icons.Rounded.AutoAwesome
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = chatState.style,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
                if (messages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier.testTag("clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear conversation",
                            tint = TextSecondary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                spec.optionAChoices.forEach { persona ->
                    SelectableGlassChip(
                        label = persona,
                        selected = chatState.persona == persona,
                        onClick = { onSelectPersona(persona) }
                    )
                }
                spec.optionBChoices.forEach { style ->
                    SelectableGlassChip(
                        label = style,
                        selected = chatState.style == style,
                        accentColor = NeonAmethyst,
                        onClick = { onSelectStyle(style) }
                    )
                }
            }
        }

        // Chat Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (messages.isEmpty() && !chatState.isLoading) {
                item {
                    ChatWelcomeState(
                        onPickStarter = { starter -> onSendMessage(starter) }
                    )
                }
            }

            items(messages, key = { it.id }) { msg ->
                ChatBubble(
                    message = msg,
                    onCopy = { onCopyText(msg.content) },
                    onSave = { onSaveMessage(msg) },
                    onDownload = { onDownloadText("chat_reply", msg.content) }
                )
            }

            if (chatState.isLoading) {
                item {
                    StreamingChatBubble(
                        text = chatState.streamingReply,
                        modelName = chatState.streamingModel
                    )
                }
            }

            if (chatState.errorMessage != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = RoseAlert.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = chatState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseAlert,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }

        // Bottom Glass Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .glassPanel(
                    shape = RoundedCornerShape(22.dp),
                    containerColor = GlassSurfaceStrong,
                    borderAccent = GlassBorder
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = chatState.draftInput,
                onValueChange = onDraftChange,
                placeholder = {
                    Text(
                        text = "Ask AI Studio anything...",
                        color = TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = NeonAmethyst
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input_field")
            )

            Spacer(Modifier.width(8.dp))

            if (chatState.isLoading) {
                IconButton(
                    onClick = onStopGenerating,
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(RoseAlert.copy(alpha = 0.22f))
                        .testTag("chat_stop_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "Stop response",
                        tint = RoseAlert
                    )
                }
            } else {
                val canSend = chatState.draftInput.isNotBlank()
                IconButton(
                    onClick = { onSendMessage(null) },
                    enabled = canSend,
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            brush = PrimaryGradientBrush,
                            alpha = if (canSend) 1f else 0.35f
                        )
                        .testTag("chat_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send message",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatWelcomeState(onPickStarter: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassBadge(
                text = "Multi-Turn Gemini Chat",
                accentColor = NeonAmethyst,
                leadingIcon = Icons.Rounded.AutoAwesome
            )
            Text(
                text = "What would you like to create today?",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                text = "Your conversation is preserved locally in Room so you can continue anytime or save any reply into your Projects.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        Text(
            text = "Starter Ideas",
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        CHAT_STARTER_PROMPTS.forEachIndexed { idx, prompt ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(
                        shape = RoundedCornerShape(16.dp),
                        containerColor = GlassSurface,
                        borderAccent = GlassBorderSubtle
                    )
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onPickStarter(prompt) }
                    .testTag("chat_starter_$idx")
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = NeonAmethyst,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = prompt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessageEntity,
    onCopy: () -> Unit,
    onSave: () -> Unit,
    onDownload: () -> Unit
) {
    val isUser = message.role == "user"
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .glassPanel(
                    shape = RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomStart = if (isUser) 20.dp else 6.dp,
                        bottomEnd = if (isUser) 6.dp else 20.dp
                    ),
                    containerColor = if (isUser) {
                        ElectricViolet.copy(alpha = 0.28f)
                    } else {
                        GlassSurfaceStrong
                    },
                    borderAccent = if (isUser) {
                        ElectricViolet.copy(alpha = 0.55f)
                    } else {
                        GlassBorder
                    }
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isUser) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = message.persona,
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonAmethyst
                    )
                    if (message.modelUsed.isNotBlank()) {
                        Text(
                            text = message.modelUsed,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            SelectionContainer {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
            }

            if (!isUser) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniBubbleAction(Icons.Rounded.ContentCopy, "Copy", onCopy)
                    MiniBubbleAction(Icons.Rounded.BookmarkAdd, "Save", onSave)
                    MiniBubbleAction(Icons.Rounded.Download, "Download", onDownload)
                }
            }
        }
    }
}

@Composable
private fun MiniBubbleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianElevated.copy(alpha = 0.8f))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = TextSecondary,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

@Composable
private fun StreamingChatBubble(
    text: String,
    modelName: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = NeonAmethyst.copy(alpha = 0.5f)
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiveStreamingDot()
            if (modelName.isNotBlank()) {
                Text(
                    text = modelName,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }
        Text(
            text = text.ifBlank { "Thinking..." },
            style = MaterialTheme.typography.bodyMedium,
            color = if (text.isBlank()) TextMuted else TextPrimary
        )
    }
}
