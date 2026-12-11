package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.StudioProjectEntity
import com.example.model.StudioTool
import com.example.model.ToolCategory
import com.example.ui.components.GlassBadge
import com.example.ui.components.SelectableGlassChip
import com.example.ui.components.StudioGradientButton
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.glassPanel
import com.example.util.ExportHelper

@Composable
fun DashboardScreen(
    recentProjects: List<StudioProjectEntity>,
    totalSavedCount: Int,
    videoProjectsCount: Int,
    onOpenVideoStudio: () -> Unit,
    onOpenNiftyVid: () -> Unit,
    onSelectTool: (StudioTool) -> Unit,
    onOpenProject: (StudioProjectEntity) -> Unit,
    onTogglePin: (StudioProjectEntity) -> Unit,
    onDeleteProject: (Long) -> Unit,
    onViewAllHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf(ToolCategory.ALL) }

    val visibleTools = remember(selectedCategory) {
        if (selectedCategory == ToolCategory.ALL) {
            StudioTool.entries
        } else {
            StudioTool.entries.filter { it.category == selectedCategory }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columns = when {
            maxWidth >= 960.dp -> 3
            maxWidth >= 600.dp -> 2
            else -> 1
        }
        val toolRows = remember(visibleTools, columns) {
            visibleTools.chunked(columns)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Glass Banner
            item {
                DashboardHeroCard(
                    totalSavedCount = totalSavedCount,
                    onStartChat = { onSelectTool(StudioTool.CHAT) }
                )
            }

            // 5-Minute Text-to-Video Studio Banner
            item {
                VideoProductionFeatureCard(
                    videoProjectsCount = videoProjectsCount,
                    onOpenVideoStudio = onOpenVideoStudio
                )
            }

            // NiftyVid AI Video Generator (Wan 2.2 Image-to-Video) Card
            item {
                NiftyVidFeatureCard(onOpenNiftyVid = onOpenNiftyVid)
            }

            // Section Header + Category Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Creative & AI Suite",
                                style = MaterialTheme.typography.headlineSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "9 specialized tools powered by live Gemini AI",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        GlassBadge(
                            text = "9 Tools",
                            accentColor = NeonAmethyst
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ToolCategory.entries.forEach { category ->
                            SelectableGlassChip(
                                label = category.label,
                                selected = selectedCategory == category,
                                onClick = { selectedCategory = category },
                                modifier = Modifier.testTag("category_chip_${category.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Responsive 9-Tool Grid
            items(toolRows) { rowTools ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowTools.forEach { tool ->
                        ToolGridCard(
                            tool = tool,
                            onClick = { onSelectTool(tool) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(columns - rowTools.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            // Recent Projects Section
            item {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = NeonAmethyst,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Recent Projects",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                    }
                    if (recentProjects.isNotEmpty()) {
                        Text(
                            text = "View All",
                            style = MaterialTheme.typography.labelLarge,
                            color = NeonAmethyst,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onViewAllHistory)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("view_all_history_button")
                        )
                    }
                }
            }

            if (recentProjects.isEmpty()) {
                item {
                    EmptyProjectsCard(onQuickStart = { onSelectTool(StudioTool.STORY) })
                }
            } else {
                items(recentProjects.take(6), key = { it.id }) { project ->
                    RecentProjectCard(
                        project = project,
                        onOpen = { onOpenProject(project) },
                        onTogglePin = { onTogglePin(project) },
                        onDelete = { onDeleteProject(project.id) }
                    )
                }
            }

            item {
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun DashboardHeroCard(
    totalSavedCount: Int,
    onStartChat: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(26.dp),
                borderAccent = ElectricViolet.copy(alpha = 0.5f)
            )
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_studio_hero_1796826724999),
            contentDescription = "AI Studio glassmorphism backdrop",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(26.dp))
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            VoidBlack.copy(alpha = 0.90f),
                            VoidBlack.copy(alpha = 0.72f),
                            ElectricViolet.copy(alpha = 0.28f)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassBadge(
                    text = "Gemini 4 Hydrogen • Live",
                    accentColor = EmeraldGlow,
                    leadingIcon = Icons.Rounded.AutoAwesome
                )
                GlassBadge(
                    text = "$totalSavedCount Saved",
                    accentColor = NeonAmethyst
                )
            }

            Text(
                text = "Your All-in-One\nAI Creative Studio",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Text(
                text = "Write stories & documentary scripts, engineer image & thumbnail prompts, optimize YouTube SEO, translate, and code—saved locally on your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            StudioGradientButton(
                text = "Open AI Chat Assistant",
                onClick = onStartChat,
                testTag = "hero_open_chat_button"
            )
        }
    }
}

@Composable
private fun ToolGridCard(
    tool: StudioTool,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                containerColor = GlassSurface,
                borderAccent = tool.accentColor.copy(alpha = 0.34f)
            )
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("tool_card_${tool.id}")
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tool.accentColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = tool.title,
                    tint = tool.accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            GlassBadge(
                text = tool.badge,
                accentColor = tool.accentColor
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Launch Studio",
                style = MaterialTheme.typography.labelMedium,
                color = tool.accentColor
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = tool.accentColor,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun RecentProjectCard(
    project: StudioProjectEntity,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val tool = remember(project.toolId) { StudioTool.fromId(project.toolId) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(18.dp),
                containerColor = GlassSurfaceStrong.copy(alpha = 0.65f),
                borderAccent = GlassBorderSubtle
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .testTag("recent_project_${project.id}")
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tool.accentColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = tool.icon,
                contentDescription = tool.shortTitle,
                tint = tool.accentColor,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = tool.shortTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = tool.accentColor
                )
                Text(
                    text = "• ${ExportHelper.formatRelativeTime(project.updatedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = project.title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = project.outputContent.replace("\n", " "),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onTogglePin) {
            Icon(
                imageVector = if (project.isPinned) Icons.Rounded.PushPin else Icons.Rounded.BookmarkBorder,
                contentDescription = if (project.isPinned) "Unpin project" else "Pin project",
                tint = if (project.isPinned) NeonAmethyst else TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete project",
                tint = RoseAlert.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun EmptyProjectsCard(onQuickStart: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                containerColor = GlassSurface,
                borderAccent = GlassBorder
            )
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(ObsidianElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = NeonAmethyst,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = "No saved projects yet",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Text(
            text = "Every generation from any AI Studio tool is automatically saved locally to your device so you can revisit, copy, or export anytime.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Text(
            text = "Try AI Story Writer →",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = NeonAmethyst,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onQuickStart)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun VideoProductionFeatureCard(
    videoProjectsCount: Int,
    onOpenVideoStudio: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(22.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = com.example.ui.theme.CyanPulse.copy(alpha = 0.48f)
            )
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenVideoStudio)
            .testTag("dashboard_video_studio_card")
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassBadge(
                text = "Wan 2.2 • LTX-Video • MP4",
                accentColor = com.example.ui.theme.CyanPulse,
                leadingIcon = Icons.Rounded.MovieCreation
            )
            GlassBadge(
                text = if (videoProjectsCount > 0) "$videoProjectsCount Jobs" else "FREE Suite",
                accentColor = EmeraldGlow
            )
        }
        Text(
            text = "5-Minute Text-to-Video Studio",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
        Text(
            text = "Generate 5-minute scripts in 6 visual styles, split into 30 timestamped scenes, connect open-weight Wan 2.2 or LTX-Video backends, add TTS voiceover & subtitles, and export MP4.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Open Video Production Dashboard",
                style = MaterialTheme.typography.labelLarge,
                color = com.example.ui.theme.CyanPulse
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = com.example.ui.theme.CyanPulse,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun NiftyVidFeatureCard(onOpenNiftyVid: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(22.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = com.example.ui.theme.CyberFuchsia.copy(alpha = 0.48f)
            )
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenNiftyVid)
            .testTag("dashboard_niftyvid_card")
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassBadge(
                text = "Wan 2.2 I2V • Camera Motion",
                accentColor = com.example.ui.theme.CyberFuchsia,
                leadingIcon = Icons.Rounded.MovieCreation
            )
            GlassBadge(
                text = "NiftyVid • MIT",
                accentColor = EmeraldGlow
            )
        }
        Text(
            text = "NiftyVid AI Video Generator",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
        Text(
            text = "Upload any still image, enter a motion prompt, pick Zoom In, Zoom Out, Pan, Tracking Shot or 360 Orbit, and animate with Wan 2.2 via Cloudflare Worker SSE or direct ZeroGPU Space.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Open NiftyVid Image-to-Video",
                style = MaterialTheme.typography.labelLarge,
                color = com.example.ui.theme.CyberFuchsia
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = com.example.ui.theme.CyberFuchsia,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
