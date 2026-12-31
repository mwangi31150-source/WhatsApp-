package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.AppShortcut
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.MainUiState
import com.example.R
import com.example.data.AssistantSettings
import com.example.data.BubbleSize
import com.example.data.ThemeMode
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: MainUiState,
    onBackClick: () -> Unit,
    onBubbleSizeChange: (BubbleSize) -> Unit,
    onBubbleOpacityChange: (Float) -> Unit,
    onSnapToEdgeChange: (Boolean) -> Unit,
    onHapticFeedbackChange: (Boolean) -> Unit,
    onAutoStartChange: (Boolean) -> Unit,
    onDetailedNotificationChange: (Boolean) -> Unit,
    onMonitorWhatsAppChange: (Boolean) -> Unit,
    onMonitorWhatsAppBusinessChange: (Boolean) -> Unit,
    onOnlyShowInWhatsAppChange: (Boolean) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onResetPositionClick: () -> Unit,
    onOpenOverlaySettingsClick: () -> Unit,
    onOpenUsageAccessSettingsClick: () -> Unit,
    onOpenNotificationSettingsClick: () -> Unit,
    onOpenPrivacyCenterClick: () -> Unit = {},
    onOpenPrivacyPolicyClick: () -> Unit = {}
) {
    BackHandler(onBack = onBackClick)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(id = R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                BubblePreviewCard(settings = state.settings)

                // Stage 2: WhatsApp Detection Targets
                SettingsSectionCard(title = stringResource(id = R.string.settings_section_whatsapp)) {
                    SettingsSwitchRow(
                        title = stringResource(id = R.string.settings_only_in_whatsapp),
                        subtitle = stringResource(id = R.string.settings_only_in_whatsapp_desc),
                        checked = state.settings.onlyShowInWhatsApp,
                        onCheckedChange = onOnlyShowInWhatsAppChange,
                        testTag = "only_show_in_whatsapp_switch"
                    )

                    SectionDivider()

                    SettingsSwitchRow(
                        title = stringResource(id = R.string.settings_monitor_wa),
                        subtitle = buildString {
                            append(stringResource(id = R.string.settings_monitor_wa_desc))
                            append(" • ")
                            append(
                                if (state.permissions.isWhatsAppInstalled) {
                                    stringResource(id = R.string.target_installed)
                                } else {
                                    stringResource(id = R.string.target_not_installed)
                                }
                            )
                        },
                        checked = state.settings.monitorWhatsApp,
                        onCheckedChange = onMonitorWhatsAppChange,
                        testTag = "monitor_whatsapp_switch"
                    )

                    SectionDivider()

                    SettingsSwitchRow(
                        title = stringResource(id = R.string.settings_monitor_wab),
                        subtitle = buildString {
                            append(stringResource(id = R.string.settings_monitor_wab_desc))
                            append(" • ")
                            append(
                                if (state.permissions.isWhatsAppBusinessInstalled) {
                                    stringResource(id = R.string.target_installed)
                                } else {
                                    stringResource(id = R.string.target_not_installed)
                                }
                            )
                        },
                        checked = state.settings.monitorWhatsAppBusiness,
                        onCheckedChange = onMonitorWhatsAppBusinessChange,
                        testTag = "monitor_whatsapp_business_switch"
                    )
                }

                // Floating Bubble settings
                SettingsSectionCard(title = stringResource(id = R.string.settings_section_bubble)) {
                    Text(
                        text = stringResource(id = R.string.settings_bubble_size),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bubble_size_selector")
                    ) {
                        val sizes = BubbleSize.entries
                        sizes.forEachIndexed { index, size ->
                            val label = when (size) {
                                BubbleSize.COMPACT -> stringResource(id = R.string.settings_size_compact)
                                BubbleSize.STANDARD -> stringResource(id = R.string.settings_size_standard)
                                BubbleSize.LARGE -> stringResource(id = R.string.settings_size_large)
                            }
                            SegmentedButton(
                                selected = state.settings.bubbleSize == size,
                                onClick = { onBubbleSizeChange(size) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = sizes.size),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(text = label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.settings_bubble_opacity),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${(state.settings.bubbleOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = state.settings.bubbleOpacity,
                        onValueChange = onBubbleOpacityChange,
                        valueRange = AssistantSettings.MIN_OPACITY..AssistantSettings.MAX_OPACITY,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("bubble_opacity_slider")
                    )

                    SectionDivider()

                    SettingsSwitchRow(
                        title = stringResource(id = R.string.settings_snap_to_edge),
                        subtitle = stringResource(id = R.string.settings_snap_to_edge_desc),
                        checked = state.settings.snapToEdge,
                        onCheckedChange = onSnapToEdgeChange,
                        testTag = "snap_to_edge_switch"
                    )

                    SectionDivider()

                    SettingsSwitchRow(
                        title = stringResource(id = R.string.settings_haptics),
                        subtitle = stringResource(id = R.string.settings_haptics_desc),
                        checked = state.settings.hapticFeedback,
                        onCheckedChange = onHapticFeedbackChange,
                        testTag = "haptic_feedback_switch"
                    )

                    SectionDivider()

                    SettingsActionRow(
                        icon = Icons.Outlined.Refresh,
                        title = stringResource(id = R.string.settings_reset_position),
                        subtitle = stringResource(id = R.string.settings_reset_position_desc),
                        onClick = onResetPositionClick,
                        testTag = "reset_position_row"
                    )
                }

                // Behavior settings
                SettingsSectionCard(title = stringResource(id = R.string.settings_section_behavior)) {
                    SettingsSwitchRow(
                        title = stringResource(id = R.string.settings_auto_start),
                        subtitle = stringResource(id = R.string.settings_auto_start_desc),
                        checked = state.settings.autoStartOnOpen,
                        onCheckedChange = onAutoStartChange,
                        testTag = "auto_start_switch"
                    )

                    SectionDivider()

                    SettingsSwitchRow(
                        title = stringResource(id = R.string.settings_notif_details),
                        subtitle = stringResource(id = R.string.settings_notif_details_desc),
                        checked = state.settings.showDetailedNotification,
                        onCheckedChange = onDetailedNotificationChange,
                        testTag = "detailed_notification_switch"
                    )
                }

                // Appearance settings
                SettingsSectionCard(title = stringResource(id = R.string.settings_section_appearance)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(id = R.string.settings_theme_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("theme_mode_selector")
                    ) {
                        val modes = ThemeMode.entries
                        modes.forEachIndexed { index, mode ->
                            val label = when (mode) {
                                ThemeMode.LIGHT -> stringResource(id = R.string.settings_theme_light)
                                ThemeMode.SYSTEM -> stringResource(id = R.string.settings_theme_system)
                                ThemeMode.DARK -> stringResource(id = R.string.settings_theme_dark)
                            }
                            SegmentedButton(
                                selected = state.settings.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // System Permissions shortcuts
                SettingsSectionCard(title = stringResource(id = R.string.permissions_section_title)) {
                    SettingsActionRow(
                        icon = Icons.Rounded.Layers,
                        title = stringResource(id = R.string.perm_overlay_title),
                        subtitle = if (state.permissions.hasOverlayPermission) {
                            stringResource(id = R.string.perm_granted)
                        } else {
                            stringResource(id = R.string.perm_required)
                        },
                        onClick = onOpenOverlaySettingsClick,
                        testTag = "settings_overlay_perm_row"
                    )

                    SectionDivider()

                    SettingsActionRow(
                        icon = Icons.Rounded.AppShortcut,
                        title = stringResource(id = R.string.perm_usage_title),
                        subtitle = if (state.permissions.hasUsageStatsPermission) {
                            stringResource(id = R.string.perm_granted)
                        } else {
                            stringResource(id = R.string.perm_recommended)
                        },
                        onClick = onOpenUsageAccessSettingsClick,
                        testTag = "settings_usage_perm_row"
                    )

                    SectionDivider()

                    SettingsActionRow(
                        icon = Icons.Outlined.Notifications,
                        title = stringResource(id = R.string.perm_notifications_title),
                        subtitle = if (state.permissions.hasNotificationPermission) {
                            stringResource(id = R.string.perm_granted)
                        } else {
                            stringResource(id = R.string.perm_optional)
                        },
                        onClick = onOpenNotificationSettingsClick,
                        testTag = "settings_notif_perm_row"
                    )
                }

                // Privacy & About
                SettingsSectionCard(title = stringResource(id = R.string.settings_section_about)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(id = R.string.settings_about_version),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(id = R.string.settings_about_offline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingsActionRow(
                        icon = Icons.Outlined.Shield,
                        title = stringResource(id = R.string.privacy_center_title),
                        subtitle = stringResource(id = R.string.privacy_center_subtitle),
                        onClick = onOpenPrivacyCenterClick,
                        testTag = "settings_privacy_center_row"
                    )
                    SectionDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.Info,
                        title = stringResource(id = R.string.privacy_policy_title),
                        subtitle = stringResource(id = R.string.privacy_open_policy_desc),
                        onClick = onOpenPrivacyPolicyClick,
                        testTag = "settings_privacy_policy_row"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(id = R.string.settings_about_disclaimer),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun BubblePreviewCard(settings: AssistantSettings) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Live Bubble Preview",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "${settings.bubbleSize.sizeDp} dp • ${(settings.bubbleOpacity * 100).roundToInt()}% opacity",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }

            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(settings.bubbleSize.sizeDp.dp)
                        .alpha(settings.bubbleOpacity)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                                        MaterialTheme.colorScheme.primary
                                    )
                                )
                            )
                            .border(2.dp, MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_bubble_logo),
                            contentDescription = stringResource(id = R.string.overlay_bubble_desc),
                            tint = Color.Unspecified,
                            modifier = Modifier.size((settings.bubbleSize.sizeDp * 0.48f).dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(19.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 10.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    )
}
