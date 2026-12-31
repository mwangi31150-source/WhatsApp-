package com.example.ui.privacy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EnhancedEncryption
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ContactsUiState
import com.example.MainUiState
import com.example.R
import com.example.export.VcfShareHelper
import com.example.security.AppLockStatus
import com.example.security.BiometricAvailability
import com.example.security.PinSecurityManager

private enum class PrivacyConfirmAction {
    DELETE_SELECTED_CONTACTS,
    DELETE_ALL_CONTACTS,
    CLEAR_IMPORT_HISTORY,
    CLEAR_EXPORT_HISTORY,
    DELETE_ALL_GROUPS,
    DELETE_ALL_EXPORT_FILES
}

private enum class PinDialogMode {
    SET_NEW,
    CHANGE,
    DISABLE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyManagementScreen(
    mainState: MainUiState,
    contactsState: ContactsUiState,
    encryptionDetail: String,
    isDatabaseEncrypted: Boolean,
    appLockStatus: AppLockStatus,
    biometricAvailability: BiometricAvailability,
    hasContactsPermission: Boolean,
    onBackClick: () -> Unit,
    onViewContactsClick: () -> Unit,
    onDeleteSelectedContacts: () -> Unit,
    onDeleteAllContacts: () -> Unit,
    onClearImportHistory: () -> Unit,
    onClearExportHistory: () -> Unit,
    onDeleteAllGroups: () -> Unit,
    onDeleteExportFile: (String) -> Unit,
    onDeleteAllExportFiles: () -> Unit,
    onSetPin: (String) -> String?,
    onChangePin: (currentPin: String, newPin: String) -> String?,
    onDisableLock: (currentPin: String) -> String?,
    onToggleBiometric: (Boolean) -> Unit,
    onLockNowClick: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit
) {
    BackHandler(onBack = onBackClick)

    var confirmAction by remember { mutableStateOf<PrivacyConfirmAction?>(null) }
    var pinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(id = R.string.privacy_center_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(id = R.string.privacy_center_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag("privacy_back_button")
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
                // Local encryption & zero-cloud status banner
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("privacy_encryption_card"),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = if (isDatabaseEncrypted) {
                                Icons.Outlined.EnhancedEncryption
                            } else {
                                Icons.Outlined.Shield
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(id = R.string.privacy_storage_status_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = encryptionDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = stringResource(id = R.string.privacy_backup_disabled_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                // App Lock (PIN + BiometricPrompt)
                PrivacySectionCard(title = stringResource(id = R.string.privacy_section_app_lock)) {
                    PrivacyActionRow(
                        icon = if (appLockStatus.isLockEnabled) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                        title = if (appLockStatus.isLockEnabled) {
                            stringResource(id = R.string.privacy_pin_enabled)
                        } else {
                            stringResource(id = R.string.privacy_pin_enable)
                        },
                        subtitle = if (appLockStatus.isLockEnabled) {
                            stringResource(id = R.string.privacy_pin_enabled_desc)
                        } else {
                            stringResource(id = R.string.privacy_pin_disabled_desc)
                        },
                        onClick = {
                            pinDialogMode = if (appLockStatus.isLockEnabled) {
                                PinDialogMode.CHANGE
                            } else {
                                PinDialogMode.SET_NEW
                            }
                        },
                        testTag = "privacy_pin_action_row"
                    )

                    if (appLockStatus.isLockEnabled) {
                        SectionDivider()

                        val bioSupported = biometricAvailability == BiometricAvailability.AVAILABLE
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fingerprint,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(id = R.string.privacy_biometric_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = when (biometricAvailability) {
                                        BiometricAvailability.AVAILABLE -> stringResource(id = R.string.privacy_biometric_available)
                                        BiometricAvailability.NONE_ENROLLED -> stringResource(id = R.string.privacy_biometric_none_enrolled)
                                        BiometricAvailability.UNAVAILABLE -> stringResource(id = R.string.privacy_biometric_unavailable)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = appLockStatus.isBiometricEnabled && bioSupported,
                                enabled = bioSupported,
                                onCheckedChange = onToggleBiometric,
                                modifier = Modifier.testTag("privacy_biometric_switch")
                            )
                        }

                        SectionDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onLockNowClick,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("privacy_lock_now_button")
                            ) {
                                Text(text = stringResource(id = R.string.privacy_lock_now))
                            }
                            OutlinedButton(
                                onClick = { pinDialogMode = PinDialogMode.DISABLE },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("privacy_disable_lock_button")
                            ) {
                                Text(text = stringResource(id = R.string.privacy_disable_lock))
                            }
                        }
                    }
                }

                // Stored Data Management
                PrivacySectionCard(title = stringResource(id = R.string.privacy_section_data_management)) {
                    PrivacyActionRow(
                        icon = Icons.Outlined.Contacts,
                        title = stringResource(id = R.string.privacy_view_contacts),
                        subtitle = stringResource(id = R.string.privacy_view_contacts_desc, contactsState.totalContactCount),
                        onClick = onViewContactsClick,
                        testTag = "privacy_view_contacts_row"
                    )

                    SectionDivider()

                    PrivacyActionRow(
                        icon = Icons.Outlined.DeleteOutline,
                        title = stringResource(id = R.string.privacy_delete_selected),
                        subtitle = stringResource(id = R.string.privacy_delete_selected_desc, contactsState.selectedCount),
                        onClick = {
                            if (contactsState.selectedCount > 0) {
                                confirmAction = PrivacyConfirmAction.DELETE_SELECTED_CONTACTS
                            }
                        },
                        enabled = contactsState.selectedCount > 0,
                        isDestructive = contactsState.selectedCount > 0,
                        testTag = "privacy_delete_selected_row"
                    )

                    SectionDivider()

                    PrivacyActionRow(
                        icon = Icons.Outlined.DeleteForever,
                        title = stringResource(id = R.string.privacy_delete_all_contacts),
                        subtitle = stringResource(id = R.string.privacy_delete_all_contacts_desc, contactsState.totalContactCount),
                        onClick = { confirmAction = PrivacyConfirmAction.DELETE_ALL_CONTACTS },
                        enabled = contactsState.totalContactCount > 0,
                        isDestructive = contactsState.totalContactCount > 0,
                        testTag = "privacy_delete_all_contacts_row"
                    )

                    SectionDivider()

                    PrivacyActionRow(
                        icon = Icons.Outlined.History,
                        title = stringResource(id = R.string.privacy_clear_import_history),
                        subtitle = stringResource(id = R.string.privacy_clear_import_history_desc, contactsState.importSummaries.size),
                        onClick = { confirmAction = PrivacyConfirmAction.CLEAR_IMPORT_HISTORY },
                        enabled = contactsState.importSummaries.isNotEmpty() || contactsState.totalImportedRows > 0,
                        testTag = "privacy_clear_import_history_row"
                    )

                    SectionDivider()

                    PrivacyActionRow(
                        icon = Icons.Outlined.Description,
                        title = stringResource(id = R.string.privacy_clear_export_history),
                        subtitle = stringResource(id = R.string.privacy_clear_export_history_desc, contactsState.exportHistory.size),
                        onClick = { confirmAction = PrivacyConfirmAction.CLEAR_EXPORT_HISTORY },
                        enabled = contactsState.exportHistory.isNotEmpty(),
                        testTag = "privacy_clear_export_history_row"
                    )

                    val totalGroups = mainState.pendingGroups.size + mainState.processedGroups.size
                    if (totalGroups > 0) {
                        SectionDivider()
                        PrivacyActionRow(
                            icon = Icons.Outlined.DeleteOutline,
                            title = stringResource(id = R.string.privacy_delete_all_groups),
                            subtitle = stringResource(id = R.string.privacy_delete_all_groups_desc, totalGroups),
                            onClick = { confirmAction = PrivacyConfirmAction.DELETE_ALL_GROUPS },
                            isDestructive = true,
                            testTag = "privacy_delete_all_groups_row"
                        )
                    }
                }

                // Generated Temporary VCF Export Files Cleanup
                PrivacySectionCard(title = stringResource(id = R.string.privacy_section_export_files)) {
                    val files = contactsState.generatedExportFiles
                    if (files.isEmpty()) {
                        Text(
                            text = stringResource(id = R.string.privacy_no_export_files),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        files.forEachIndexed { index, file ->
                            ExportFileRow(
                                file = file,
                                onDeleteClick = { onDeleteExportFile(file.fileName) }
                            )
                            if (index < files.lastIndex) {
                                SectionDivider()
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { confirmAction = PrivacyConfirmAction.DELETE_ALL_EXPORT_FILES },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("privacy_delete_all_export_files_button")
                        ) {
                            Text(text = stringResource(id = R.string.privacy_delete_all_export_files))
                        }
                    }
                }

                // Permission Review
                PrivacySectionCard(title = stringResource(id = R.string.privacy_section_permissions)) {
                    PrivacyActionRow(
                        icon = Icons.Outlined.Shield,
                        title = stringResource(id = R.string.perm_overlay_title),
                        subtitle = if (mainState.permissions.hasOverlayPermission) {
                            stringResource(id = R.string.perm_granted)
                        } else {
                            stringResource(id = R.string.perm_not_granted)
                        },
                        onClick = onOpenOverlaySettings,
                        testTag = "privacy_perm_overlay_row"
                    )
                    SectionDivider()
                    PrivacyActionRow(
                        icon = Icons.Outlined.Shield,
                        title = stringResource(id = R.string.perm_usage_title),
                        subtitle = if (mainState.permissions.hasUsageStatsPermission) {
                            stringResource(id = R.string.perm_granted)
                        } else {
                            stringResource(id = R.string.perm_not_granted)
                        },
                        onClick = onOpenUsageAccessSettings,
                        testTag = "privacy_perm_usage_row"
                    )
                    SectionDivider()
                    PrivacyActionRow(
                        icon = Icons.Outlined.Shield,
                        title = stringResource(id = R.string.perm_notifications_title),
                        subtitle = if (mainState.permissions.hasNotificationPermission) {
                            stringResource(id = R.string.perm_granted)
                        } else {
                            stringResource(id = R.string.perm_not_granted)
                        },
                        onClick = onOpenNotificationSettings,
                        testTag = "privacy_perm_notif_row"
                    )
                    SectionDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(id = R.string.privacy_contacts_perm_status),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (hasContactsPermission) {
                                    stringResource(id = R.string.privacy_contacts_perm_granted_note)
                                } else {
                                    stringResource(id = R.string.privacy_contacts_perm_denied_note)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(id = R.string.privacy_unused_permissions_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // In-app Privacy Policy
                PrivacySectionCard(title = stringResource(id = R.string.privacy_policy_title)) {
                    PrivacyActionRow(
                        icon = Icons.Outlined.Policy,
                        title = stringResource(id = R.string.privacy_open_policy),
                        subtitle = stringResource(id = R.string.privacy_open_policy_desc),
                        onClick = onOpenPrivacyPolicy,
                        testTag = "privacy_open_policy_row"
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    confirmAction?.let { action ->
        val (title, body, confirmLabel) = when (action) {
            PrivacyConfirmAction.DELETE_SELECTED_CONTACTS -> Triple(
                stringResource(id = R.string.contacts_delete_selected_title),
                stringResource(id = R.string.contacts_delete_selected_body, contactsState.selectedCount),
                stringResource(id = R.string.action_delete)
            )
            PrivacyConfirmAction.DELETE_ALL_CONTACTS -> Triple(
                stringResource(id = R.string.privacy_confirm_delete_all_title),
                stringResource(id = R.string.privacy_confirm_delete_all_body, contactsState.totalContactCount),
                stringResource(id = R.string.privacy_delete_all_cta)
            )
            PrivacyConfirmAction.CLEAR_IMPORT_HISTORY -> Triple(
                stringResource(id = R.string.privacy_clear_import_history),
                stringResource(id = R.string.privacy_confirm_clear_imports_body),
                stringResource(id = R.string.action_delete)
            )
            PrivacyConfirmAction.CLEAR_EXPORT_HISTORY -> Triple(
                stringResource(id = R.string.privacy_clear_export_history),
                stringResource(id = R.string.privacy_confirm_clear_exports_body),
                stringResource(id = R.string.action_delete)
            )
            PrivacyConfirmAction.DELETE_ALL_GROUPS -> Triple(
                stringResource(id = R.string.privacy_delete_all_groups),
                stringResource(id = R.string.privacy_confirm_delete_groups_body),
                stringResource(id = R.string.action_delete)
            )
            PrivacyConfirmAction.DELETE_ALL_EXPORT_FILES -> Triple(
                stringResource(id = R.string.privacy_delete_all_export_files),
                stringResource(id = R.string.privacy_confirm_delete_files_body),
                stringResource(id = R.string.action_delete)
            )
        }

        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text(text = title) },
            text = { Text(text = body) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmAction = null
                        when (action) {
                            PrivacyConfirmAction.DELETE_SELECTED_CONTACTS -> onDeleteSelectedContacts()
                            PrivacyConfirmAction.DELETE_ALL_CONTACTS -> onDeleteAllContacts()
                            PrivacyConfirmAction.CLEAR_IMPORT_HISTORY -> onClearImportHistory()
                            PrivacyConfirmAction.CLEAR_EXPORT_HISTORY -> onClearExportHistory()
                            PrivacyConfirmAction.DELETE_ALL_GROUPS -> onDeleteAllGroups()
                            PrivacyConfirmAction.DELETE_ALL_EXPORT_FILES -> onDeleteAllExportFiles()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("privacy_confirm_destructive_button")
                ) {
                    Text(text = confirmLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) {
                    Text(text = stringResource(id = R.string.action_cancel))
                }
            }
        )
    }

    pinDialogMode?.let { mode ->
        PinConfigDialog(
            mode = mode,
            onDismiss = { pinDialogMode = null },
            onSubmit = { currentPin, newPin ->
                val error = when (mode) {
                    PinDialogMode.SET_NEW -> onSetPin(newPin)
                    PinDialogMode.CHANGE -> onChangePin(currentPin, newPin)
                    PinDialogMode.DISABLE -> onDisableLock(currentPin)
                }
                if (error == null) {
                    pinDialogMode = null
                }
                error
            }
        )
    }
}

@Composable
private fun PinConfigDialog(
    mode: PinDialogMode,
    onDismiss: () -> Unit,
    onSubmit: (currentPin: String, newPin: String) -> String?
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val title = when (mode) {
        PinDialogMode.SET_NEW -> stringResource(id = R.string.privacy_pin_dialog_set_title)
        PinDialogMode.CHANGE -> stringResource(id = R.string.privacy_pin_dialog_change_title)
        PinDialogMode.DISABLE -> stringResource(id = R.string.privacy_pin_dialog_disable_title)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (mode != PinDialogMode.SET_NEW) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = {
                            if (it.length <= PinSecurityManager.MAX_PIN_LENGTH && it.all(Char::isDigit)) {
                                currentPin = it
                                errorText = null
                            }
                        },
                        label = { Text(stringResource(id = R.string.privacy_pin_current_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pin_dialog_current_input")
                    )
                }

                if (mode != PinDialogMode.DISABLE) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = {
                            if (it.length <= PinSecurityManager.MAX_PIN_LENGTH && it.all(Char::isDigit)) {
                                newPin = it
                                errorText = null
                            }
                        },
                        label = { Text(stringResource(id = R.string.privacy_pin_new_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pin_dialog_new_input")
                    )

                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = {
                            if (it.length <= PinSecurityManager.MAX_PIN_LENGTH && it.all(Char::isDigit)) {
                                confirmPin = it
                                errorText = null
                            }
                        },
                        label = { Text(stringResource(id = R.string.privacy_pin_confirm_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pin_dialog_confirm_input")
                    )
                }

                Text(
                    text = stringResource(id = R.string.privacy_pin_storage_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                errorText?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (mode != PinDialogMode.DISABLE && newPin != confirmPin) {
                        errorText = "PIN entries do not match."
                        return@Button
                    }
                    errorText = onSubmit(currentPin, newPin)
                },
                modifier = Modifier.testTag("pin_dialog_save_button")
            ) {
                Text(
                    text = if (mode == PinDialogMode.DISABLE) {
                        stringResource(id = R.string.privacy_disable_lock)
                    } else {
                        stringResource(id = R.string.action_save)
                    }
                )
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
private fun ExportFileRow(
    file: VcfShareHelper.GeneratedExportFile,
    onDeleteClick: () -> Unit
) {
    val sizeKb = ((file.sizeBytes + 1023L) / 1024L).coerceAtLeast(1L)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.fileName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "$sizeKb KB • Temporary cache file",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(
            onClick = onDeleteClick,
            modifier = Modifier.testTag("delete_export_file_${file.fileName}")
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(id = R.string.action_delete),
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun PrivacySectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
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
private fun PrivacyActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    isDestructive: Boolean = false
) {
    val iconTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val containerColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerLow
        isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(19.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    isDestructive -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }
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
