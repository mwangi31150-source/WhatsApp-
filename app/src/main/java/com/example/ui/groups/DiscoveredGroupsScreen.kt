package com.example.ui.groups

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.MainUiState
import com.example.R
import com.example.data.GroupDiscoveryStatus
import com.example.data.GroupEntity
import com.example.data.WhatsAppTarget
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveredGroupsScreen(
    state: MainUiState,
    onBackClick: () -> Unit,
    onAddGroup: (name: String, target: WhatsAppTarget, notes: String, confirmed: Boolean, openAfterSave: Boolean) -> Unit,
    onToggleSelect: (GroupEntity) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onMarkSelectedProcessed: () -> Unit,
    onRestoreProcessed: (GroupEntity) -> Unit,
    onToggleConfirmed: (GroupEntity) -> Unit,
    onDeleteGroup: (GroupEntity) -> Unit,
    onOpenWhatsApp: (WhatsAppTarget) -> Unit,
    onImportChat: () -> Unit = {}
) {
    BackHandler(onBack = onBackClick)

    var showAddDialog by remember { mutableStateOf(false) }
    var groupPendingDelete by remember { mutableStateOf<GroupEntity?>(null) }

    val pendingGroups = state.pendingGroups
    val processedGroups = state.processedGroups
    val selectedCount = pendingGroups.count { it.isSelected }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(id = R.string.groups_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${pendingGroups.size} active • ${processedGroups.size} processed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("groups_back_button")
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
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null
                    )
                },
                text = { Text(text = stringResource(id = R.string.groups_add_button)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_group_fab")
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Honest Android / WhatsApp limitation banner
                item {
                    LimitationNoticeCard()
                }

                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onImportChat,
                            modifier = Modifier.fillMaxWidth().testTag("import_chat_button")
                        ) {
                            Text("Import contacts from a group chat")
                        }
                        Text(
                            text = "In WhatsApp: open the group, then ⋮ → More → Export chat → " +
                                "Without media, and choose this app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // User-directed WhatsApp navigation shortcuts
                item {
                    WhatsAppLaunchStrip(
                        isWhatsAppInstalled = state.permissions.isWhatsAppInstalled,
                        isBusinessInstalled = state.permissions.isWhatsAppBusinessInstalled,
                        onOpenWhatsApp = onOpenWhatsApp
                    )
                }

                // Selection Toolbar
                if (pendingGroups.isNotEmpty()) {
                    item {
                        SelectionToolbar(
                            selectedCount = selectedCount,
                            totalCount = pendingGroups.size,
                            onSelectAll = onSelectAll,
                            onDeselectAll = onDeselectAll,
                            onMarkProcessed = onMarkSelectedProcessed
                        )
                    }
                }

                // Active / Pending Groups Section Header
                item {
                    SectionHeaderRow(
                        icon = Icons.Outlined.Groups,
                        title = stringResource(id = R.string.groups_section_active),
                        count = pendingGroups.size
                    )
                }

                if (pendingGroups.isEmpty()) {
                    item {
                        EmptyGroupsCard(onAddClick = { showAddDialog = true })
                    }
                } else {
                    items(items = pendingGroups, key = { it.id }) { group ->
                        PendingGroupCard(
                            group = group,
                            onToggleSelect = { onToggleSelect(group) },
                            onToggleConfirmed = { onToggleConfirmed(group) },
                            onOpenTarget = { onOpenWhatsApp(group.targetEnum) },
                            onDeleteClick = { groupPendingDelete = group }
                        )
                    }
                }

                // Previously Processed Groups Section (kept clearly separate)
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    SectionHeaderRow(
                        icon = Icons.Outlined.History,
                        title = stringResource(id = R.string.groups_section_processed),
                        count = processedGroups.size
                    )
                }

                if (processedGroups.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = stringResource(id = R.string.groups_processed_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(items = processedGroups, key = { it.id }) { group ->
                        ProcessedGroupCard(
                            group = group,
                            onRestoreClick = { onRestoreProcessed(group) },
                            onDeleteClick = { groupPendingDelete = group }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddGroupDialog(
            defaultTarget = if (state.settings.monitorWhatsApp || !state.settings.monitorWhatsAppBusiness) {
                WhatsAppTarget.WHATSAPP
            } else {
                WhatsAppTarget.WHATSAPP_BUSINESS
            },
            onDismiss = { showAddDialog = false },
            onSave = { name, target, notes, confirmed, openAfter ->
                showAddDialog = false
                onAddGroup(name, target, notes, confirmed, openAfter)
            }
        )
    }

    groupPendingDelete?.let { group ->
        AlertDialog(
            onDismissRequest = { groupPendingDelete = null },
            title = { Text(text = stringResource(id = R.string.groups_delete_confirm_title)) },
            text = {
                Text(
                    text = stringResource(id = R.string.groups_delete_confirm_body, group.name),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteGroup(group)
                        groupPendingDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_group_button")
                ) {
                    Text(text = stringResource(id = R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { groupPendingDelete = null }) {
                    Text(text = stringResource(id = R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun LimitationNoticeCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = stringResource(id = R.string.groups_limitation_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = stringResource(id = R.string.groups_limitation_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f)
                )
            }
        }
    }
}

@Composable
private fun WhatsAppLaunchStrip(
    isWhatsAppInstalled: Boolean,
    isBusinessInstalled: Boolean,
    onOpenWhatsApp: (WhatsAppTarget) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = { onOpenWhatsApp(WhatsAppTarget.WHATSAPP) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("groups_open_whatsapp_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Launch,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = if (isWhatsAppInstalled) {
                    stringResource(id = R.string.action_open_whatsapp)
                } else {
                    "WhatsApp (missing)"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium
            )
        }

        OutlinedButton(
            onClick = { onOpenWhatsApp(WhatsAppTarget.WHATSAPP_BUSINESS) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("groups_open_business_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Launch,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = if (isBusinessInstalled) {
                    stringResource(id = R.string.action_open_whatsapp_business)
                } else {
                    "Business (missing)"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

@Composable
private fun SelectionToolbar(
    selectedCount: Int,
    totalCount: Int,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onMarkProcessed: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(id = R.string.groups_selected_count, selectedCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onSelectAll,
                        enabled = selectedCount < totalCount,
                        modifier = Modifier.testTag("select_all_groups_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckBox,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(
                            text = stringResource(id = R.string.groups_select_all),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    TextButton(
                        onClick = onDeselectAll,
                        enabled = selectedCount > 0,
                        modifier = Modifier.testTag("deselect_all_groups_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckBoxOutlineBlank,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(
                            text = stringResource(id = R.string.groups_deselect_all),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (selectedCount > 0) {
                Button(
                    onClick = onMarkProcessed,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("mark_processed_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DoneAll,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "${stringResource(id = R.string.groups_mark_processed)} ($selectedCount)"
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun EmptyGroupsCard(onAddClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Groups,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = stringResource(id = R.string.groups_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(id = R.string.groups_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = onAddClick,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(text = stringResource(id = R.string.groups_add_button))
            }
        }
    }
}

@Composable
private fun PendingGroupCard(
    group: GroupEntity,
    onToggleSelect: () -> Unit,
    onToggleConfirmed: () -> Unit,
    onOpenTarget: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val isConfirmed = group.statusEnum == GroupDiscoveryStatus.USER_CONFIRMED

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleSelect)
            .testTag("group_card_${group.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (group.isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }
        ),
        border = BorderStroke(
            width = if (group.isSelected) 1.5.dp else 1.dp,
            color = if (group.isSelected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Checkbox(
                    checked = group.isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.testTag("group_checkbox_${group.id}")
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusChip(
                            label = group.targetEnum.displayName,
                            highlighted = false
                        )
                        StatusChip(
                            label = group.statusEnum.label,
                            highlighted = isConfirmed
                        )
                    }
                    if (group.notes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = group.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("delete_group_${group.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(id = R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onToggleConfirmed) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(
                        text = if (isConfirmed) "Confirmed" else "Mark Confirmed",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                TextButton(onClick = onOpenTarget) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Launch,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(
                        text = "Open App",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun ProcessedGroupCard(
    group: GroupEntity,
    onRestoreClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val formattedDate = remember(group.processedAtMillis) {
        group.processedAtMillis?.let { millis ->
            SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(millis))
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("processed_group_card_${group.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusChip(label = group.targetEnum.displayName, highlighted = false)
                    StatusChip(
                        label = formattedDate?.let { "Processed $it" } ?: "Processed",
                        highlighted = true
                    )
                }
            }

            IconButton(
                onClick = onRestoreClick,
                modifier = Modifier.testTag("restore_group_${group.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Restore,
                    contentDescription = stringResource(id = R.string.action_restore),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.testTag("delete_processed_group_${group.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(id = R.string.action_delete),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusChip(label: String, highlighted: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (highlighted) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
            )
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddGroupDialog(
    defaultTarget: WhatsAppTarget,
    onDismiss: () -> Unit,
    onSave: (name: String, target: WhatsAppTarget, notes: String, confirmed: Boolean, openAfter: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedTarget by remember { mutableStateOf(defaultTarget) }
    var confirmed by remember { mutableStateOf(false) }
    var showError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = {
            Text(
                text = stringResource(id = R.string.groups_add_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (showError && it.isNotBlank()) showError = false
                    },
                    label = { Text(text = stringResource(id = R.string.groups_name_label)) },
                    placeholder = { Text(text = stringResource(id = R.string.groups_name_hint)) },
                    isError = showError,
                    supportingText = if (showError) {
                        { Text(text = stringResource(id = R.string.groups_name_error)) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_group_name_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(id = R.string.groups_target_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        WhatsAppTarget.entries.forEachIndexed { index, target ->
                            SegmentedButton(
                                selected = selectedTarget == target,
                                onClick = { selectedTarget = target },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = WhatsAppTarget.entries.size
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = if (target == WhatsAppTarget.WHATSAPP) "WhatsApp" else "Business",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(text = stringResource(id = R.string.groups_notes_label)) },
                    placeholder = { Text(text = stringResource(id = R.string.groups_notes_hint)) },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_group_notes_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { confirmed = !confirmed }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = confirmed,
                        onCheckedChange = { confirmed = it }
                    )
                    Text(
                        text = stringResource(id = R.string.groups_confirmed_checkbox),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = {
                        if (name.isBlank()) {
                            showError = true
                        } else {
                            onSave(name.trim(), selectedTarget, notes.trim(), confirmed, false)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("save_group_button")
                ) {
                    Text(text = stringResource(id = R.string.action_save))
                }
                OutlinedButton(
                    onClick = {
                        if (name.isBlank()) {
                            showError = true
                        } else {
                            onSave(name.trim(), selectedTarget, notes.trim(), confirmed, true)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("save_and_open_group_button")
                ) {
                    Text(text = stringResource(id = R.string.groups_save_and_open))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(id = R.string.action_cancel))
                }
            }
        }
    )
}
