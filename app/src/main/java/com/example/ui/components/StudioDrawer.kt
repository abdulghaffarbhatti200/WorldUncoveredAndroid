package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.StudioTool
import com.example.model.ToolCategory
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel

@Composable
fun StudioSidebarContent(
    currentRoute: String,
    activeToolId: String?,
    savedCount: Int,
    videoJobsCount: Int,
    onNavigateDashboard: () -> Unit,
    onNavigateVideoStudio: () -> Unit,
    onNavigateNiftyVid: () -> Unit,
    onNavigateHistory: () -> Unit,
    onNavigateSettings: () -> Unit,
    onSelectTool: (StudioTool) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(296.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ObsidianDark.copy(alpha = 0.96f),
                        ObsidianSurface.copy(alpha = 0.96f)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 16.dp)
    ) {
        // Brand Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_app_icon_fg_1796826719626),
                contentDescription = "AI Studio logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "AI Studio",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Gemini Live Suite",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonAmethyst
                )
            }
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = NeonAmethyst,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(Modifier.height(16.dp))

        // Core Navigation
        SidebarItem(
            icon = Icons.Rounded.SpaceDashboard,
            label = "Dashboard",
            selected = currentRoute == "dashboard",
            accentColor = ElectricViolet,
            onClick = onNavigateDashboard,
            testTag = "sidebar_dashboard"
        )
        Spacer(Modifier.height(6.dp))
        SidebarItem(
            icon = Icons.Rounded.MovieCreation,
            label = "Video Studio (5-Min)",
            badgeText = if (videoJobsCount > 0) videoJobsCount.toString() else "NEW",
            selected = currentRoute == "video_studio",
            accentColor = com.example.ui.theme.CyanPulse,
            onClick = onNavigateVideoStudio,
            testTag = "sidebar_video_studio"
        )
        Spacer(Modifier.height(6.dp))
        SidebarItem(
            icon = Icons.Rounded.Videocam,
            label = "NiftyVid AI Video Generator",
            badgeText = "I2V",
            selected = currentRoute == "niftyvid",
            accentColor = com.example.ui.theme.CyberFuchsia,
            onClick = onNavigateNiftyVid,
            testTag = "sidebar_niftyvid"
        )
        Spacer(Modifier.height(6.dp))
        SidebarItem(
            icon = Icons.Rounded.FolderSpecial,
            label = "Saved Projects",
            badgeText = if (savedCount > 0) savedCount.toString() else null,
            selected = currentRoute == "history",
            accentColor = NeonAmethyst,
            onClick = onNavigateHistory,
            testTag = "sidebar_history"
        )
        Spacer(Modifier.height(6.dp))
        SidebarItem(
            icon = Icons.Rounded.Settings,
            label = "API & Backend Settings",
            selected = currentRoute == "settings",
            accentColor = com.example.ui.theme.EmeraldGlow,
            onClick = onNavigateSettings,
            testTag = "sidebar_settings"
        )

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = GlassBorderSubtle)
        Spacer(Modifier.height(14.dp))

        // Grouped 9 Tools
        val groups = listOf(
            "Creative & Writing" to StudioTool.entries.filter { it.category == ToolCategory.WRITING },
            "Video & Visuals" to StudioTool.entries.filter { it.category == ToolCategory.VISUAL },
            "Assistant, Language & Dev" to StudioTool.entries.filter { it.category == ToolCategory.PRODUCTIVITY }
        )

        groups.forEach { (groupTitle, tools) ->
            Text(
                text = groupTitle.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
            tools.forEach { tool ->
                SidebarItem(
                    icon = tool.icon,
                    label = tool.title,
                    selected = currentRoute == "tool" && activeToolId == tool.id,
                    accentColor = tool.accentColor,
                    onClick = { onSelectTool(tool) },
                    testTag = "sidebar_tool_${tool.id}"
                )
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SidebarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    badgeText: String? = null,
    testTag: String = ""
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (selected) {
                    Modifier.glassPanel(
                        shape = RoundedCornerShape(14.dp),
                        containerColor = accentColor.copy(alpha = 0.22f),
                        borderAccent = accentColor.copy(alpha = 0.55f)
                    )
                } else {
                    Modifier.background(Color.Transparent)
                }
            )
            .clickable(onClick = onClick)
            .let { if (testTag.isNotEmpty()) it.testTag(testTag) else it }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (selected) accentColor.copy(alpha = 0.26f) else GlassSurfaceStrong.copy(alpha = 0.55f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accentColor else TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) TextPrimary else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeText != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accentColor.copy(alpha = 0.22f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor
                )
            }
        }
    }
}
