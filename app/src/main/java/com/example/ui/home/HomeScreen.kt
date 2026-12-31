package com.example.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.AppShortcut
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.MainUiState
import com.example.R
import com.example.data.AssistantStatus
import com.example.data.WhatsAppTarget
import com.example.ui.components.BrandLogo
import com.example.ui.components.StatusPill
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun HomeScreen(
    state: MainUiState,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onOpenGroupsClick: () -> Unit,
    onOpenContactsClick: () -> Unit,
    onOpenWhatsAppTarget: (WhatsAppTarget) -> Unit,
    onExplainPermissionsClick: () -> Unit,
    onExplainUsageAccessClick: () -> Unit,
    onNotificationPermissionClick: () -> Unit,
    onOpenPrivacyCenterClick: () -> Unit = {},
    contactsSummaryText: String = "Import CSV, manual or pick contacts",
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(contentPadding)
    ) {
        val isExpanded = maxWidth >= 720.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = if (isExpanded) 960.dp else 600.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    HomeTopBar(onSettingsClick = onSettingsClick)

                    if (isExpanded) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                AssistantStatusHeroCard(state = state)
                                ActionButtonsPanel(
                                    status = state.runtime.status,
                                    onStartClick = onStartClick,
                                    onPauseClick = onPauseClick,
                                    onResumeClick = onResumeClick,
                                    onStopClick = onStopClick
                                )
                                WhatsAppTargetsQuickCard(
                                    state = state,
                                    onOpenWhatsAppTarget = onOpenWhatsAppTarget
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                DiscoveredGroupsEntryCard(
                                    pendingCount = state.pendingGroups.size,
                                    selectedCount = state.pendingGroups.count { it.isSelected },
                                    processedCount = state.processedGroups.size,
                                    onOpenGroupsClick = onOpenGroupsClick
                                )
                                ContactReviewEntryCard(
                                    summaryText = contactsSummaryText,
                                    onOpenContactsClick = onOpenContactsClick
                                )
                                PermissionsCard(
                                    state = state,
                                    onGrantOverlayClick = onExplainPermissionsClick,
                                    onGrantUsageClick = onExplainUsageAccessClick,
                                    onNotificationClick = onNotificationPermissionClick,
                                    onWhyClick = onExplainPermissionsClick
                                )
                                ModulesSummaryCard(
                                    onOpenGroupsClick = onOpenGroupsClick,
                                    onOpenContactsClick = onOpenContactsClick
                                )
                                PrivacyGuaranteeCard(onClick = onOpenPrivacyCenterClick)
                            }
                        }
                    } else {
                        AssistantStatusHeroCard(state = state)
                        ActionButtonsPanel(
                            status = state.runtime.status,
                            onStartClick = onStartClick,
                            onPauseClick = onPauseClick,
                            onResumeClick = onResumeClick,
                            onStopClick = onStopClick
                        )
                        DiscoveredGroupsEntryCard(
                            pendingCount = state.pendingGroups.size,
                            selectedCount = state.pendingGroups.count { it.isSelected },
                            processedCount = state.processedGroups.size,
                            onOpenGroupsClick = onOpenGroupsClick
                        )
                        ContactReviewEntryCard(
                            summaryText = contactsSummaryText,
                            onOpenContactsClick = onOpenContactsClick
                        )
                        WhatsAppTargetsQuickCard(
                            state = state,
                            onOpenWhatsAppTarget = onOpenWhatsAppTarget
                        )
                        PermissionsCard(
                            state = state,
                            onGrantOverlayClick = onExplainPermissionsClick,
                            onGrantUsageClick = onExplainUsageAccessClick,
                            onNotificationClick = onNotificationPermissionClick,
                            onWhyClick = onExplainPermissionsClick
                        )
                        ModulesSummaryCard(
                            onOpenGroupsClick = onOpenGroupsClick,
                            onOpenContactsClick = onOpenContactsClick
                        )
                        PrivacyGuaranteeCard(onClick = onOpenPrivacyCenterClick)
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun HomeTopBar(onSettingsClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BrandLogo(size = 46.dp)

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(id = R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(id = R.string.app_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 1.dp
        ) {
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.testTag("settings_icon_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(id = R.string.action_settings),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun AssistantStatusHeroCard(state: MainUiState) {
    val runtime = state.runtime
    val isRunning = runtime.status == AssistantStatus.RUNNING
    val isPaused = runtime.status == AssistantStatus.PAUSED
    val isStarting = runtime.status == AssistantStatus.STARTING
    val isError = runtime.status == AssistantStatus.ERROR
    val needsOverlay = !state.permissions.hasOverlayPermission && !isRunning && !isPaused
    val isWaitingForWhatsApp = isRunning &&
        state.settings.onlyShowInWhatsApp &&
        state.permissions.hasUsageStatsPermission &&
        !runtime.isBubbleVisible

    var elapsedSec by remember(runtime.startedAtMillis, isRunning) {
        mutableLongStateOf(0L)
    }

    LaunchedEffect(runtime.startedAtMillis, isRunning) {
        val startMs = runtime.startedAtMillis
        if (isRunning && startMs != null) {
            while (true) {
                elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        }
    }

    val statusLabel = when {
        isPaused -> stringResource(id = R.string.status_paused)
        isWaitingForWhatsApp -> stringResource(id = R.string.status_waiting_whatsapp)
        isRunning && runtime.isTargetWhatsAppActive -> stringResource(
            id = R.string.status_active_whatsapp,
            WhatsAppTarget.displayNameForPackage(runtime.activeForegroundPackage)
        )
        isRunning -> stringResource(id = R.string.status_running)
        isStarting -> stringResource(id = R.string.status_starting)
        isError -> stringResource(id = R.string.status_error)
        needsOverlay -> stringResource(id = R.string.status_permission_needed)
        else -> stringResource(id = R.string.status_stopped)
    }

    val statusDesc = when {
        isPaused -> stringResource(id = R.string.status_paused_desc)
        isWaitingForWhatsApp -> stringResource(id = R.string.status_waiting_whatsapp_desc)
        isRunning -> stringResource(id = R.string.status_running_desc)
        isStarting -> stringResource(id = R.string.status_starting_desc)
        isError -> runtime.errorMessage ?: stringResource(id = R.string.msg_start_failed)
        needsOverlay -> stringResource(id = R.string.status_permission_needed_desc)
        else -> stringResource(id = R.string.status_stopped_desc)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("assistant_status_card"),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(
            width = if (isRunning) 1.5.dp else 1.dp,
            color = when {
                isRunning -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                isPaused -> MaterialTheme.colorScheme.outline
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_backdrop),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(if (isRunning) 0.52f else 0.34f)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
                                0.64f to MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.80f),
                                1.0f to Color.Transparent
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(id = R.string.status_label).uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusPill(
                        label = when {
                            isPaused -> stringResource(id = R.string.status_paused)
                            isRunning -> stringResource(id = R.string.status_running)
                            isStarting -> stringResource(id = R.string.status_starting)
                            isError -> stringResource(id = R.string.status_error)
                            needsOverlay -> stringResource(id = R.string.status_permission_needed)
                            else -> stringResource(id = R.string.status_stopped)
                        },
                        isActive = isRunning || isStarting,
                        isWarning = isError || needsOverlay,
                        modifier = Modifier.testTag("assistant_status_indicator")
                    )
                }

                AnimatedContent(
                    targetState = statusLabel,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "status_headline_anim"
                ) { headline ->
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isRunning) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }

                Text(
                    text = statusDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(0.9f)
                )

                if (isRunning || isPaused) {
                    val mins = elapsedSec / 60L
                    val secs = elapsedSec % 60L
                    val formattedTime = String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
                    val bubbleNote = when {
                        isPaused -> "Bubble paused"
                        runtime.isBubbleVisible -> "Bubble visible • $formattedTime"
                        else -> "Bubble hidden outside WhatsApp • $formattedTime"
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = bubbleNote,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButtonsPanel(
    status: AssistantStatus,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopClick: () -> Unit
) {
    val isRunning = status == AssistantStatus.RUNNING
    val isPaused = status == AssistantStatus.PAUSED
    val isStarting = status == AssistantStatus.STARTING

    val startInteraction = remember { MutableInteractionSource() }
    val isStartPressed by startInteraction.collectIsPressedAsState()
    val startScale by animateFloatAsState(
        targetValue = if (isStartPressed) 0.97f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "start_btn_scale"
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Large primary START / RESUME button
        Button(
            onClick = if (isPaused) onResumeClick else onStartClick,
            enabled = !isRunning && !isStarting,
            interactionSource = startInteraction,
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 4.dp,
                pressedElevation = 1.dp,
                disabledElevation = 0.dp
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .scale(startScale)
                .testTag("start_assistant_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            if (isRunning) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            } else {
                                Color.White.copy(alpha = 0.2f)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Rounded.CheckCircle else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        text = when {
                            isPaused -> stringResource(id = R.string.btn_resume_assistant)
                            isRunning -> stringResource(id = R.string.status_running).uppercase(Locale.getDefault())
                            else -> stringResource(id = R.string.btn_start_assistant)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = stringResource(id = R.string.btn_start_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isRunning) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)
                        }
                    )
                }
            }
        }

        // Secondary Row: PAUSE + STOP
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onPauseClick,
                enabled = isRunning,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    width = 1.25.dp,
                    color = if (isRunning) {
                        MaterialTheme.colorScheme.outline
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 54.dp)
                    .testTag("pause_assistant_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Pause,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = stringResource(id = R.string.btn_pause_assistant),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = onStopClick,
                enabled = isRunning || isPaused || isStarting,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    width = 1.25.dp,
                    color = if (isRunning || isPaused || isStarting) {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (isRunning || isPaused || isStarting) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    },
                    contentColor = MaterialTheme.colorScheme.error,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 54.dp)
                    .testTag("stop_assistant_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = stringResource(id = R.string.btn_stop_assistant),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DiscoveredGroupsEntryCard(
    pendingCount: Int,
    selectedCount: Int,
    processedCount: Int,
    onOpenGroupsClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenGroupsClick)
            .testTag("open_discovered_groups_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Groups,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.groups_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$pendingCount active • $selectedCount selected • $processedCount processed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = stringResource(id = R.string.groups_open_button),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun ContactReviewEntryCard(
    summaryText: String,
    onOpenContactsClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenContactsClick)
            .testTag("open_contact_review_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.PeopleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.contacts_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = stringResource(id = R.string.contacts_open_button),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun WhatsAppTargetsQuickCard(
    state: MainUiState,
    onOpenWhatsAppTarget: (WhatsAppTarget) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(id = R.string.targets_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TargetQuickTile(
                    title = stringResource(id = R.string.target_whatsapp),
                    installed = state.permissions.isWhatsAppInstalled,
                    monitored = state.settings.monitorWhatsApp,
                    onClick = { onOpenWhatsAppTarget(WhatsAppTarget.WHATSAPP) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_open_whatsapp_tile")
                )
                TargetQuickTile(
                    title = stringResource(id = R.string.target_whatsapp_business),
                    installed = state.permissions.isWhatsAppBusinessInstalled,
                    monitored = state.settings.monitorWhatsAppBusiness,
                    onClick = { onOpenWhatsAppTarget(WhatsAppTarget.WHATSAPP_BUSINESS) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_open_business_tile")
                )
            }
        }
    }
}

@Composable
private fun TargetQuickTile(
    title: String,
    installed: Boolean,
    monitored: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (monitored) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (monitored) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier.heightIn(min = 64.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Launch,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = buildString {
                    append(if (monitored) "Monitored" else "Disabled")
                    append(" • ")
                    append(if (installed) "Installed" else "Not found")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PermissionsCard(
    state: MainUiState,
    onGrantOverlayClick: () -> Unit,
    onGrantUsageClick: () -> Unit,
    onNotificationClick: () -> Unit,
    onWhyClick: () -> Unit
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.permissions_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = onWhyClick,
                    modifier = Modifier.testTag("why_permissions_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(
                        text = stringResource(id = R.string.perm_why_link),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            PermissionRow(
                icon = Icons.Rounded.Layers,
                title = stringResource(id = R.string.perm_overlay_title),
                description = stringResource(id = R.string.perm_overlay_desc),
                granted = state.permissions.hasOverlayPermission,
                badgeLabel = if (state.permissions.hasOverlayPermission) {
                    stringResource(id = R.string.perm_granted)
                } else {
                    stringResource(id = R.string.perm_required)
                },
                actionLabel = if (state.permissions.hasOverlayPermission) null else stringResource(id = R.string.action_grant),
                onActionClick = onGrantOverlayClick,
                testTag = "overlay_permission_row"
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            )

            PermissionRow(
                icon = Icons.Rounded.AppShortcut,
                title = stringResource(id = R.string.perm_usage_title),
                description = stringResource(id = R.string.perm_usage_desc),
                granted = state.permissions.hasUsageStatsPermission,
                badgeLabel = if (state.permissions.hasUsageStatsPermission) {
                    stringResource(id = R.string.perm_granted)
                } else {
                    stringResource(id = R.string.perm_recommended)
                },
                actionLabel = if (state.permissions.hasUsageStatsPermission) null else stringResource(id = R.string.action_grant),
                onActionClick = onGrantUsageClick,
                testTag = "usage_permission_row"
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            )

            PermissionRow(
                icon = Icons.Outlined.Notifications,
                title = stringResource(id = R.string.perm_notifications_title),
                description = stringResource(id = R.string.perm_notifications_desc),
                granted = state.permissions.hasNotificationPermission,
                badgeLabel = if (state.permissions.hasNotificationPermission) {
                    stringResource(id = R.string.perm_granted)
                } else {
                    stringResource(id = R.string.perm_optional)
                },
                actionLabel = if (state.permissions.hasNotificationPermission) null else stringResource(id = R.string.action_allow),
                onActionClick = onNotificationClick,
                testTag = "notification_permission_row"
            )
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    badgeLabel: String,
    actionLabel: String?,
    onActionClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = actionLabel != null, onClick = onActionClick)
            .padding(vertical = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (granted) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (granted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (actionLabel != null) {
            Surface(
                onClick = onActionClick,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ModulesSummaryCard(
    onOpenGroupsClick: () -> Unit,
    onOpenContactsClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(id = R.string.modules_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            ModulePreviewRow(
                icon = Icons.Outlined.Groups,
                title = stringResource(id = R.string.module_groups_title),
                description = stringResource(id = R.string.module_groups_desc),
                badge = stringResource(id = R.string.badge_ready),
                highlightBadge = true,
                onClick = onOpenGroupsClick
            )
            ModulePreviewRow(
                icon = Icons.Outlined.PeopleOutline,
                title = stringResource(id = R.string.module_review_title),
                description = stringResource(id = R.string.module_review_desc),
                badge = stringResource(id = R.string.badge_ready),
                highlightBadge = true,
                onClick = onOpenContactsClick
            )
            ModulePreviewRow(
                icon = Icons.Outlined.Search,
                title = stringResource(id = R.string.module_scan_title),
                description = stringResource(id = R.string.module_scan_desc),
                badge = stringResource(id = R.string.badge_placeholder),
                highlightBadge = false,
                onClick = null
            )
        }
    }
}

@Composable
private fun ModulePreviewRow(
    icon: ImageVector,
    title: String,
    description: String,
    badge: String,
    highlightBadge: Boolean,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 12.dp, vertical = 12.dp),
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
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (highlightBadge) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            }
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (highlightBadge) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PrivacyGuaranteeCard(onClick: () -> Unit = {}) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_privacy_center_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(id = R.string.privacy_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = stringResource(id = R.string.privacy_card_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
        }
    }
}
