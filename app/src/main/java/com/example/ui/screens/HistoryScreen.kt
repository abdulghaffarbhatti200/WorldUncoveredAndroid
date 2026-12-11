package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.StudioProjectEntity
import com.example.model.StudioTool
import com.example.ui.components.GlassBadge
import com.example.ui.components.OutputActionBar
import com.example.ui.components.SelectableGlassChip
import com.example.ui.components.StudioGradientButton
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import com.example.util.ExportHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    projects: List<StudioProjectEntity>,
    searchQuery: String,
    selectedToolFilter: StudioTool?,
    pinnedOnly: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectToolFilter: (StudioTool?) -> Unit,
    onTogglePinnedOnly: () -> Unit,
    onOpenInTool: (StudioProjectEntity) -> Unit,
    onTogglePin: (StudioProjectEntity) -> Unit,
    onDeleteProject: (Long) -> Unit,
    onCopy: (String) -> Unit,
    onDownload: (String, String) -> Unit,
    onShare: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var previewProject by remember { mutableStateOf<StudioProjectEntity?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        // Search & Filters Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = {
                    Text(
                        text = "Search saved scripts, prompts, code...",
                        color = TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = NeonAmethyst
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = TextMuted
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricViolet,
                    unfocusedBorderColor = GlassBorderSubtle,
                    focusedContainerColor = ObsidianElevated.copy(alpha = 0.6f),
                    unfocusedContainerColor = ObsidianElevated.copy(alpha = 0.45f),
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("history_search_field")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectableGlassChip(
                    label = "Pinned",
                    selected = pinnedOnly,
                    accentColor = NeonAmethyst,
                    onClick = onTogglePinnedOnly
                )
                SelectableGlassChip(
                    label = "All Tools",
                    selected = selectedToolFilter == null,
                    onClick = { onSelectToolFilter(null) }
                )
                StudioTool.entries.forEach { tool ->
                    SelectableGlassChip(
                        label = tool.shortTitle,
                        selected = selectedToolFilter == tool,
                        accentColor = tool.accentColor,
                        onClick = { onSelectToolFilter(tool) }
                    )
                }
            }
        }

        if (projects.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(shape = RoundedCornerShape(22.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOff,
                        contentDescription = null,
                        tint = NeonAmethyst,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "No matching saved projects",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Generate content in any AI tool to automatically build your local library.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(projects, key = { it.id }) { project ->
                    HistoryProjectCard(
                        project = project,
                        onPreview = { previewProject = project },
                        onOpenInTool = { onOpenInTool(project) },
                        onTogglePin = { onTogglePin(project) },
                        onDelete = { onDeleteProject(project.id) }
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    val inspecting = previewProject
    if (inspecting != null) {
        val tool = StudioTool.fromId(inspecting.toolId)
        ModalBottomSheet(
            onDismissRequest = { previewProject = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ObsidianDark,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassBadge(
                        text = tool.title,
                        accentColor = tool.accentColor,
                        leadingIcon = tool.icon
                    )
                    Text(
                        text = ExportHelper.formatRelativeTime(inspecting.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                Text(
                    text = inspecting.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )

                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ObsidianElevated.copy(alpha = 0.7f))
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    ) {
                        Text(
                            text = inspecting.outputContent,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    }
                }

                OutputActionBar(
                    onCopy = { onCopy(inspecting.outputContent) },
                    onDownload = { onDownload(tool.id, inspecting.outputContent) },
                    onShare = { onShare(inspecting.title, inspecting.outputContent) }
                )

                if (!tool.isChat) {
                    StudioGradientButton(
                        text = "Re-open in ${tool.shortTitle}",
                        icon = Icons.Rounded.OpenInNew,
                        onClick = {
                            previewProject = null
                            onOpenInTool(inspecting)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryProjectCard(
    project: StudioProjectEntity,
    onPreview: () -> Unit,
    onOpenInTool: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val tool = remember(project.toolId) { StudioTool.fromId(project.toolId) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                containerColor = GlassSurfaceStrong.copy(alpha = 0.72f),
                borderAccent = if (project.isPinned) tool.accentColor.copy(alpha = 0.55f) else GlassBorder
            )
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onPreview)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassBadge(
                text = tool.shortTitle,
                accentColor = tool.accentColor,
                leadingIcon = tool.icon
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = ExportHelper.formatRelativeTime(project.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                IconButton(onClick = onTogglePin) {
                    Icon(
                        imageVector = if (project.isPinned) Icons.Rounded.PushPin else Icons.Rounded.BookmarkBorder,
                        contentDescription = "Pin",
                        tint = if (project.isPinned) NeonAmethyst else TextMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete",
                        tint = RoseAlert.copy(alpha = 0.85f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        Text(
            text = project.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = project.outputContent,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = project.inputSummary,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!tool.isChat) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Open in Tool →",
                    style = MaterialTheme.typography.labelMedium,
                    color = tool.accentColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenInTool)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
    }
}
