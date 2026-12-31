package com.example.ui.contacts

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContactPhone
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ContactFilter
import com.example.ContactsUiState
import com.example.ExportScope
import com.example.R
import com.example.contacts.KenyanPhoneNormalizer
import com.example.data.ContactEntity
import com.example.data.GroupEntity
import com.example.data.ImportSummaryEntity
import com.example.export.ContactsAccountOption
import com.example.export.VcfExporter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactReviewScreen(
    state: ContactsUiState,
    onBackClick: () -> Unit,
    onFilterChange: (ContactFilter) -> Unit,
    onAddManualContact: (name: String, rawPhone: String, sourceGroup: String, notes: String) -> Unit,
    onImportBulkText: (text: String, sourceGroup: String) -> Unit,
    onImportCsvUri: (uri: Uri, fallbackGroup: String) -> Unit,
    onImportPickedContactUri: (uri: Uri, sourceGroup: String) -> Unit,
    onCorrectContact: (ContactEntity, name: String, rawPhone: String, sourceGroup: String, notes: String) -> Unit,
    onToggleSelect: (ContactEntity) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onDeleteSelected: () -> Unit,
    onDeleteContact: (ContactEntity) -> Unit,
    onToggleApprove: (ContactEntity) -> Unit,
    onApproveSelected: () -> Unit,
    onApproveAllValid: () -> Unit,
    onOpenExportHistory: () -> Unit,
    onRequestSaveToContacts: (ExportScope) -> Unit,
    onExportVcfToUri: (Uri, String, ExportScope) -> Unit,
    onShareVcf: (ExportScope) -> Unit,
    onConfirmSaveToAccount: (ContactsAccountOption) -> Unit,
    onDismissAccountPicker: () -> Unit,
    onLoadMoreContacts: () -> Unit = {}
) {
    BackHandler(onBack = onBackClick)

    var showManualDialog by remember { mutableStateOf(false) }
    var showBulkDialog by remember { mutableStateOf(false) }
    var showDeleteSelectedConfirm by remember { mutableStateOf(false) }
    var showExportVcfConfirm by remember { mutableStateOf(false) }
    var showShareVcfConfirm by remember { mutableStateOf(false) }
    var contactToEdit by remember { mutableStateOf<ContactEntity?>(null) }
    var contactToDelete by remember { mutableStateOf<ContactEntity?>(null) }
    var activeImportGroup by remember { mutableStateOf("") }
    var selectedExportScope by remember { mutableStateOf(ExportScope.ALL_APPROVED) }
    var pendingVcfFileName by remember { mutableStateOf(VcfExporter.buildDefaultFileName()) }

    // Zero-permission Storage Access Framework CSV picker
    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportCsvUri(uri, activeImportGroup)
        }
    }

    // Zero-permission Storage Access Framework VCF destination creator
    val vcfCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/x-vcard")
    ) { uri ->
        if (uri != null) {
            onExportVcfToUri(uri, pendingVcfFileName, selectedExportScope)
        }
    }

    // Zero-permission Android single-contact phone picker (no READ_CONTACTS needed)
    val deviceContactLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            onImportPickedContactUri(uri, activeImportGroup)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(id = R.string.contacts_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${state.uniqueValidCount} unique • ${state.approvedCount} approved • ${state.invalidCount} invalid",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("contacts_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(id = R.string.action_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenExportHistory,
                        modifier = Modifier.testTag("open_export_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = stringResource(id = R.string.export_history_title),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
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
                    .widthIn(max = 700.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Totals / Stats Card
                item {
                    ImportStatsCard(
                        imported = state.totalImportedRows,
                        unique = state.uniqueValidCount,
                        duplicates = state.totalDuplicatesRemoved,
                        invalid = state.invalidCount
                    )
                }

                // Local Import Actions Grid
                item {
                    ImportActionsCard(
                        availableGroups = state.availableGroups,
                        selectedGroup = activeImportGroup,
                        onSelectGroup = { activeImportGroup = it },
                        onManualClick = { showManualDialog = true },
                        onCsvClick = {
                            csvPickerLauncher.launch(
                                arrayOf("text/csv", "text/comma-separated-values", "text/plain")
                            )
                        },
                        onBulkPasteClick = { showBulkDialog = true },
                        onPickDeviceContactClick = {
                            val intent = Intent(
                                Intent.ACTION_PICK,
                                ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                            )
                            deviceContactLauncher.launch(intent)
                        }
                    )
                }

                // Stage 4: Save & Export (Approved Contacts Only)
                if (state.totalContactCount > 0) {
                    item {
                        ExportActionsCard(
                            approvedCount = state.approvedCount,
                            selectedApprovedCount = state.selectedApprovedCount,
                            selectedScope = selectedExportScope,
                            isExporting = state.isExporting,
                            onScopeChange = { selectedExportScope = it },
                            onSaveToContactsClick = { onRequestSaveToContacts(selectedExportScope) },
                            onExportVcfClick = {
                                pendingVcfFileName = VcfExporter.buildDefaultFileName()
                                showExportVcfConfirm = true
                            },
                            onShareVcfClick = { showShareVcfConfirm = true }
                        )
                    }
                }

                // Filter Chips + Selection Toolbar
                if (state.totalContactCount > 0) {
                    item {
                        ContactFilterRow(
                            activeFilter = state.activeFilter,
                            allCount = state.totalContactCount,
                            validCount = state.uniqueValidCount,
                            approvedCount = state.approvedCount,
                            invalidCount = state.invalidCount,
                            selectedCount = state.selectedCount,
                            onFilterSelected = onFilterChange
                        )
                    }
                    item {
                        ContactSelectionToolbar(
                            selectedCount = state.selectedCount,
                            totalCount = state.totalContactCount,
                            validCount = state.uniqueValidCount,
                            approvedCount = state.approvedCount,
                            onSelectAll = onSelectAll,
                            onDeselectAll = onDeselectAll,
                            onApproveSelected = onApproveSelected,
                            onApproveAllValid = onApproveAllValid,
                            onDeleteSelected = { showDeleteSelectedConfirm = true }
                        )
                    }
                }

                // Contact List or Empty State
                if (state.displayedContacts.isEmpty()) {
                    item {
                        EmptyContactsCard(
                            hasAnyContacts = state.totalContactCount > 0,
                            onAddManualClick = { showManualDialog = true }
                        )
                    }
                } else {
                    items(items = state.displayedContacts, key = { it.id }) { contact ->
                        ContactItemCard(
                            contact = contact,
                            onToggleSelect = { onToggleSelect(contact) },
                            onToggleApprove = { onToggleApprove(contact) },
                            onEditClick = { contactToEdit = contact },
                            onDeleteClick = { contactToDelete = contact }
                        )
                    }

                    // Pagination footer keeping memory bounded on 10,000+ contact lists
                    if (state.filteredTotalCount > state.displayedContacts.size || state.filteredTotalCount > 100) {
                        item(key = "contacts_pagination_footer") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        id = R.string.contacts_showing_count,
                                        state.displayedContacts.size,
                                        state.filteredTotalCount
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("contacts_pagination_label")
                                )
                                if (state.hasMoreContacts) {
                                    val remaining = (state.filteredTotalCount - state.displayedContacts.size).coerceAtLeast(0)
                                    OutlinedButton(
                                        onClick = onLoadMoreContacts,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("contacts_load_more_button")
                                    ) {
                                        Text(text = stringResource(id = R.string.contacts_load_more, remaining))
                                    }
                                }
                            }
                        }
                    }
                }

                // Recent Import History
                if (state.importSummaries.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        ImportHistoryCard(summaries = state.importSummaries.take(8))
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        ContactEditorDialog(
            title = stringResource(id = R.string.contacts_add_dialog_title),
            initialName = "",
            initialPhone = "",
            initialSourceGroup = activeImportGroup,
            initialNotes = "",
            availableGroups = state.availableGroups,
            onDismiss = { showManualDialog = false },
            onSave = { name, phone, group, notes ->
                showManualDialog = false
                onAddManualContact(name, phone, group, notes)
            }
        )
    }

    contactToEdit?.let { contact ->
        ContactEditorDialog(
            title = stringResource(id = R.string.contacts_edit_dialog_title),
            initialName = contact.name,
            initialPhone = contact.rawPhone,
            initialSourceGroup = contact.sourceGroups,
            initialNotes = contact.notes,
            availableGroups = state.availableGroups,
            onDismiss = { contactToEdit = null },
            onSave = { name, phone, group, notes ->
                val target = contact
                contactToEdit = null
                onCorrectContact(target, name, phone, group, notes)
            }
        )
    }

    if (showBulkDialog) {
        BulkPasteDialog(
            initialSourceGroup = activeImportGroup,
            availableGroups = state.availableGroups,
            onDismiss = { showBulkDialog = false },
            onImport = { text, group ->
                showBulkDialog = false
                onImportBulkText(text, group)
            }
        )
    }

    if (showDeleteSelectedConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectedConfirm = false },
            title = { Text(text = stringResource(id = R.string.contacts_delete_selected_title)) },
            text = {
                Text(
                    text = stringResource(id = R.string.contacts_delete_selected_body, state.selectedCount)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteSelectedConfirm = false
                        onDeleteSelected()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_selected_contacts")
                ) {
                    Text(text = stringResource(id = R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectedConfirm = false }) {
                    Text(text = stringResource(id = R.string.action_cancel))
                }
            }
        )
    }

    if (showExportVcfConfirm) {
        val count = if (selectedExportScope == ExportScope.SELECTED_APPROVED) {
            state.selectedApprovedCount
        } else {
            state.approvedCount
        }
        AlertDialog(
            onDismissRequest = { showExportVcfConfirm = false },
            title = { Text(text = stringResource(id = R.string.export_confirm_vcf_title)) },
            text = {
                Text(
                    text = stringResource(id = R.string.export_confirm_vcf_body, count, pendingVcfFileName)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExportVcfConfirm = false
                        vcfCreateLauncher.launch(pendingVcfFileName)
                    },
                    modifier = Modifier.testTag("confirm_export_vcf_button")
                ) {
                    Text(text = stringResource(id = R.string.export_confirm_cta))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportVcfConfirm = false }) {
                    Text(text = stringResource(id = R.string.action_cancel))
                }
            }
        )
    }

    if (showShareVcfConfirm) {
        val count = if (selectedExportScope == ExportScope.SELECTED_APPROVED) {
            state.selectedApprovedCount
        } else {
            state.approvedCount
        }
        AlertDialog(
            onDismissRequest = { showShareVcfConfirm = false },
            title = { Text(text = stringResource(id = R.string.export_confirm_share_title)) },
            text = {
                Text(
                    text = stringResource(id = R.string.export_confirm_share_body, count)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showShareVcfConfirm = false
                        onShareVcf(selectedExportScope)
                    },
                    modifier = Modifier.testTag("confirm_share_vcf_button")
                ) {
                    Text(text = stringResource(id = R.string.export_share_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { showShareVcfConfirm = false }) {
                    Text(text = stringResource(id = R.string.action_cancel))
                }
            }
        )
    }

    contactToDelete?.let { contact ->
        AlertDialog(
            onDismissRequest = { contactToDelete = null },
            title = { Text(text = "Delete contact?") },
            text = { Text(text = "Remove ${contact.displayName} (${contact.displayPhone}) locally?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteContact(contact)
                        contactToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(text = stringResource(id = R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { contactToDelete = null }) {
                    Text(text = stringResource(id = R.string.action_cancel))
                }
            }
        )
    }

    if (state.showAccountPickerDialog) {
        val targetCount = when (state.pendingDeviceSaveScope) {
            ExportScope.SELECTED_APPROVED -> state.selectedApprovedCount
            ExportScope.ALL_APPROVED -> state.approvedCount
        }
        SaveContactsAccountDialog(
            targetCount = targetCount,
            accounts = state.availableAccounts,
            onConfirmSave = onConfirmSaveToAccount,
            onDismiss = onDismissAccountPicker
        )
    }
}

@Composable
private fun ImportStatsCard(
    imported: Int,
    unique: Int,
    duplicates: Int,
    invalid: Int
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contact_stats_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatTile(
                label = stringResource(id = R.string.contacts_stat_imported),
                value = imported,
                highlighted = false,
                isError = false,
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = stringResource(id = R.string.contacts_stat_unique),
                value = unique,
                highlighted = true,
                isError = false,
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = stringResource(id = R.string.contacts_stat_duplicates),
                value = duplicates,
                highlighted = false,
                isError = false,
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = stringResource(id = R.string.contacts_stat_invalid),
                value = invalid,
                highlighted = false,
                isError = invalid > 0,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: Int,
    highlighted: Boolean,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        highlighted -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val fgColor = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = fgColor
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fgColor.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ImportActionsCard(
    availableGroups: List<GroupEntity>,
    selectedGroup: String,
    onSelectGroup: (String) -> Unit,
    onManualClick: () -> Unit,
    onCsvClick: () -> Unit,
    onBulkPasteClick: () -> Unit,
    onPickDeviceContactClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Import Contacts (Local Only)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            if (availableGroups.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedGroup.isEmpty(),
                        onClick = { onSelectGroup("") },
                        label = { Text(text = "No Group", style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    availableGroups.forEach { group ->
                        FilterChip(
                            selected = selectedGroup == group.name,
                            onClick = { onSelectGroup(group.name) },
                            label = {
                                Text(
                                    text = group.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ImportSourceButton(
                    icon = Icons.Outlined.PersonAdd,
                    label = stringResource(id = R.string.contacts_add_manual),
                    onClick = onManualClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_manual_button")
                )
                ImportSourceButton(
                    icon = Icons.Outlined.UploadFile,
                    label = stringResource(id = R.string.contacts_import_csv),
                    onClick = onCsvClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_csv_button")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ImportSourceButton(
                    icon = Icons.Outlined.ContentPaste,
                    label = stringResource(id = R.string.contacts_bulk_paste),
                    onClick = onBulkPasteClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_bulk_button")
                )
                ImportSourceButton(
                    icon = Icons.Outlined.ContactPhone,
                    label = stringResource(id = R.string.contacts_pick_device),
                    onClick = onPickDeviceContactClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_picker_button")
                )
            }
        }
    }
}

@Composable
private fun ImportSourceButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = modifier.heightIn(min = 50.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ContactFilterRow(
    activeFilter: ContactFilter,
    allCount: Int,
    validCount: Int,
    approvedCount: Int,
    invalidCount: Int,
    selectedCount: Int,
    onFilterSelected: (ContactFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ContactFilter.entries.forEach { filter ->
            val count = when (filter) {
                ContactFilter.ALL -> allCount
                ContactFilter.VALID -> validCount
                ContactFilter.APPROVED -> approvedCount
                ContactFilter.INVALID -> invalidCount
                ContactFilter.SELECTED -> selectedCount
            }
            FilterChip(
                selected = activeFilter == filter,
                onClick = { onFilterSelected(filter) },
                label = { Text(text = "${filter.label} ($count)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("filter_${filter.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun ContactSelectionToolbar(
    selectedCount: Int,
    totalCount: Int,
    validCount: Int,
    approvedCount: Int,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onApproveSelected: () -> Unit,
    onApproveAllValid: () -> Unit,
    onDeleteSelected: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$selectedCount selected • $approvedCount approved",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        onClick = onSelectAll,
                        enabled = selectedCount < totalCount,
                        modifier = Modifier.testTag("contacts_select_all_button")
                    ) {
                        Icon(Icons.Rounded.CheckBox, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(text = stringResource(id = R.string.groups_select_all), style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = onDeselectAll,
                        enabled = selectedCount > 0,
                        modifier = Modifier.testTag("contacts_deselect_all_button")
                    ) {
                        Icon(Icons.Rounded.CheckBoxOutlineBlank, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(text = stringResource(id = R.string.groups_deselect_all), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onApproveAllValid,
                    enabled = approvedCount < validCount,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("approve_all_valid_button")
                ) {
                    Icon(Icons.Rounded.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(
                        text = stringResource(id = R.string.contacts_approve_all_valid),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedCount > 0) {
                    OutlinedButton(
                        onClick = onApproveSelected,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("approve_selected_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(
                            text = stringResource(id = R.string.contacts_approve_selected),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (selectedCount > 0) {
                OutlinedButton(
                    onClick = onDeleteSelected,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("delete_selected_contacts_button")
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(text = "${stringResource(id = R.string.contacts_delete_selected)} ($selectedCount)")
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactItemCard(
    contact: ContactEntity,
    onToggleSelect: () -> Unit,
    onToggleApprove: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleSelect)
            .testTag("contact_card_${contact.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                !contact.isValid -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.32f)
                contact.isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
                else -> MaterialTheme.colorScheme.surfaceContainerLowest
            }
        ),
        border = BorderStroke(
            width = if (contact.isSelected || !contact.isValid) 1.25.dp else 1.dp,
            color = when {
                !contact.isValid -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                contact.isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Checkbox(
                checked = contact.isSelected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.testTag("contact_checkbox_${contact.id}")
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = contact.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = if (contact.isValid) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = if (contact.isValid) "Valid" else "Invalid",
                        tint = if (contact.isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Text(
                    text = contact.displayPhone,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (contact.isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )

                if (contact.isValid && contact.rawPhone.trim() != contact.normalizedPhone) {
                    Text(
                        text = "Original: ${contact.rawPhone}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!contact.isValid && contact.validationMessage.isNotBlank()) {
                    Text(
                        text = contact.validationMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (contact.sourceGroupList.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        contact.sourceGroupList.forEach { groupName ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = groupName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                if (contact.isValid) {
                    FilterChip(
                        selected = contact.isApproved,
                        onClick = onToggleApprove,
                        leadingIcon = {
                            Icon(
                                imageVector = if (contact.isApproved) Icons.Rounded.Verified else Icons.Outlined.Verified,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(
                                    id = if (contact.isApproved) {
                                        R.string.contacts_approved_badge
                                    } else {
                                        R.string.contacts_not_approved_badge
                                    }
                                ),
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("approve_contact_${contact.id}")
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.testTag("edit_contact_${contact.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(id = R.string.action_edit),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("delete_contact_${contact.id}")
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
}

@Composable
private fun EmptyContactsCard(
    hasAnyContacts: Boolean,
    onAddManualClick: () -> Unit
) {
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
                    imageVector = Icons.Outlined.PeopleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = if (hasAnyContacts) "No matching contacts" else stringResource(id = R.string.contacts_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (hasAnyContacts) {
                    "Try switching the filter chip above to view all saved contacts."
                } else {
                    stringResource(id = R.string.contacts_empty_body)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!hasAnyContacts) {
                OutlinedButton(
                    onClick = onAddManualClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(text = stringResource(id = R.string.contacts_add_dialog_title))
                }
            }
        }
    }
}

@Composable
private fun ImportHistoryCard(summaries: List<ImportSummaryEntity>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(id = R.string.contacts_history_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            summaries.forEach { summary ->
                val dateLabel = remember(summary.createdAtMillis) {
                    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(summary.createdAtMillis))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append(summary.sourceLabel)
                                if (summary.sourceGroup.isNotBlank()) append(" • ${summary.sourceGroup}")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${summary.uniqueAdded} added • ${summary.duplicatesRemoved} dup • ${summary.invalidCount} invalid",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactEditorDialog(
    title: String,
    initialName: String,
    initialPhone: String,
    initialSourceGroup: String,
    initialNotes: String,
    availableGroups: List<GroupEntity>,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, sourceGroup: String, notes: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }
    var sourceGroup by remember { mutableStateOf(initialSourceGroup.replace("||", ", ")) }
    var notes by remember { mutableStateOf(initialNotes) }

    val preview = remember(phone) { KenyanPhoneNormalizer.normalize(phone) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(text = title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(text = "Contact name (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_editor_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(text = "Phone number (+254 / 07 / 01)") },
                    isError = phone.isNotBlank() && !preview.isValid,
                    supportingText = if (phone.isNotBlank()) {
                        {
                            Text(
                                text = if (preview.isValid) {
                                    "Normalized: ${preview.normalizedNumber}"
                                } else {
                                    preview.validationMessage
                                }
                            )
                        }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_editor_phone_input")
                )
                OutlinedTextField(
                    value = sourceGroup,
                    onValueChange = { sourceGroup = it },
                    label = { Text(text = stringResource(id = R.string.contacts_source_group_label)) },
                    placeholder = { Text(text = stringResource(id = R.string.contacts_source_group_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (availableGroups.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableGroups.forEach { group ->
                            FilterChip(
                                selected = sourceGroup.equals(group.name, ignoreCase = true),
                                onClick = { sourceGroup = group.name },
                                label = { Text(text = group.name, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(text = "Notes (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val encodedGroups = sourceGroup
                        .split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString("||")
                    onSave(name, phone, encodedGroups, notes)
                },
                enabled = phone.isNotBlank(),
                modifier = Modifier.testTag("contact_editor_save_button")
            ) {
                Text(text = stringResource(id = R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun BulkPasteDialog(
    initialSourceGroup: String,
    availableGroups: List<GroupEntity>,
    onDismiss: () -> Unit,
    onImport: (text: String, sourceGroup: String) -> Unit
) {
    var bulkText by remember { mutableStateOf("") }
    var sourceGroup by remember { mutableStateOf(initialSourceGroup) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = {
            Text(
                text = stringResource(id = R.string.contacts_bulk_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = bulkText,
                    onValueChange = { bulkText = it },
                    label = { Text(text = "Paste contacts or CSV lines") },
                    placeholder = { Text(text = stringResource(id = R.string.contacts_bulk_hint)) },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_paste_input")
                )
                OutlinedTextField(
                    value = sourceGroup,
                    onValueChange = { sourceGroup = it },
                    label = { Text(text = stringResource(id = R.string.contacts_source_group_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (availableGroups.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableGroups.forEach { group ->
                            FilterChip(
                                selected = sourceGroup == group.name,
                                onClick = { sourceGroup = group.name },
                                label = { Text(text = group.name, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(bulkText, sourceGroup) },
                enabled = bulkText.isNotBlank(),
                modifier = Modifier.testTag("bulk_paste_import_button")
            ) {
                Text(text = "Import & Normalize")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.action_cancel))
            }
        }
    )
}
