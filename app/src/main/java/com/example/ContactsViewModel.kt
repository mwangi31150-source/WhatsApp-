package com.example

import android.app.Application
import android.net.Uri
import android.provider.ContactsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.contacts.CsvContactParser
import com.example.contacts.RawImportedContact
import com.example.contacts.WhatsAppChatExportParser
import com.example.data.WhatsAppTarget
import com.example.data.AppDatabase
import com.example.data.ContactEntity
import com.example.data.ContactRepository
import com.example.data.CorrectionOutcome
import com.example.data.GroupEntity
import com.example.data.GroupRepository
import com.example.data.ImportSourceType
import com.example.data.ImportSummaryEntity
import android.content.ContentResolver
import android.provider.OpenableColumns
import com.example.data.ExportActionType
import com.example.data.ExportHistoryEntity
import com.example.export.ContactsAccountOption
import com.example.export.DeviceContactsSaver
import com.example.export.VcfExporter
import com.example.export.VcfShareHelper
import com.example.export.VcfWriteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A shared chat export waiting for the user to approve the import. */
data class ChatImportPreview(
    val groupName: String,
    val numbers: List<String>,
    val namedOnly: Int
)

enum class ContactFilter(val label: String) {
    ALL("All"),
    VALID("Valid"),
    APPROVED("Approved"),
    INVALID("Invalid"),
    SELECTED("Selected")
}

enum class ExportScope(val label: String) {
    SELECTED_APPROVED("Selected Approved"),
    ALL_APPROVED("All Approved")
}

data class ExportSuccessSummary(
    val title: String,
    val totalApproved: Int,
    val exportedCount: Int,
    val skippedDuplicates: Int,
    val invalidExcluded: Int,
    val destinationLabel: String,
    val shareUri: Uri? = null,
    val shareFileName: String? = null,
    val wasInterrupted: Boolean = false,
    val note: String? = null
)

sealed class ContactsUiEvent {
    data object OpenSuccessScreen : ContactsUiEvent()
    data class LaunchShareSheet(val uri: Uri, val fileName: String) : ContactsUiEvent()
    data object RequestContactsPermissions : ContactsUiEvent()
    data class ShowMessage(val text: String) : ContactsUiEvent()
}

data class ContactsUiState(
    val displayedContacts: List<ContactEntity> = emptyList(),
    val availableGroups: List<GroupEntity> = emptyList(),
    val importSummaries: List<ImportSummaryEntity> = emptyList(),
    val exportHistory: List<ExportHistoryEntity> = emptyList(),
    val availableAccounts: List<ContactsAccountOption> = listOf(ContactsAccountOption.DEVICE_LOCAL),
    val activeFilter: ContactFilter = ContactFilter.ALL,
    val totalContactCount: Int = 0,
    val filteredTotalCount: Int = 0,
    val hasMoreContacts: Boolean = false,
    val loadedPageLimit: Int = ContactRepository.DEFAULT_PAGE_SIZE,
    val totalImportedRows: Int = 0,
    val totalDuplicatesRemoved: Int = 0,
    val uniqueValidCount: Int = 0,
    val approvedCount: Int = 0,
    val selectedApprovedCount: Int = 0,
    val invalidCount: Int = 0,
    val selectedCount: Int = 0,
    val isExporting: Boolean = false,
    val lastExportSuccess: ExportSuccessSummary? = null,
    val showContactsPermissionDialog: Boolean = false,
    val showAccountPickerDialog: Boolean = false,
    val pendingDeviceSaveScope: ExportScope = ExportScope.ALL_APPROVED,
    val generatedExportFiles: List<VcfShareHelper.GeneratedExportFile> = emptyList()
)

private data class TransientExportState(
    val availableAccounts: List<ContactsAccountOption> = listOf(ContactsAccountOption.DEVICE_LOCAL),
    val isExporting: Boolean = false,
    val lastExportSuccess: ExportSuccessSummary? = null,
    val showContactsPermissionDialog: Boolean = false,
    val showAccountPickerDialog: Boolean = false,
    val pendingDeviceSaveScope: ExportScope = ExportScope.ALL_APPROVED,
    val generatedExportFiles: List<VcfShareHelper.GeneratedExportFile> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class ContactsViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val contactRepository = ContactRepository(database)
    private val groupRepository = GroupRepository(database.groupDao())

    private val filterFlow = MutableStateFlow(ContactFilter.ALL)
    private val pageLimitFlow = MutableStateFlow(ContactRepository.DEFAULT_PAGE_SIZE)
    private val transientExportState = MutableStateFlow(TransientExportState())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _events = MutableSharedFlow<ContactsUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ContactsUiEvent> = _events.asSharedFlow()

    // Only the requested SQL page window is loaded into JVM heap & Compose state
    private val pagedContactsFlow = combine(filterFlow, pageLimitFlow) { filter, limit ->
        filter to limit
    }.flatMapLatest { (filter, limit) ->
        contactRepository.observeContactsPage(filter.name, limit)
    }

    private val coreDataFlow = combine(
        pagedContactsFlow,
        contactRepository.contactStats,
        contactRepository.importTotals,
        filterFlow,
        pageLimitFlow
    ) { pageItems, stats, totals, filter, limit ->
        val filteredTotal = when (filter) {
            ContactFilter.ALL -> stats.totalCount
            ContactFilter.VALID -> stats.validCount
            ContactFilter.APPROVED -> stats.approvedCount
            ContactFilter.INVALID -> stats.invalidCount
            ContactFilter.SELECTED -> stats.selectedCount
        }
        ContactsUiState(
            displayedContacts = pageItems,
            activeFilter = filter,
            totalContactCount = stats.totalCount,
            filteredTotalCount = filteredTotal,
            hasMoreContacts = pageItems.size < filteredTotal,
            loadedPageLimit = limit,
            totalImportedRows = totals.totalImportedRows,
            totalDuplicatesRemoved = totals.totalDuplicatesRemoved,
            uniqueValidCount = stats.validCount,
            approvedCount = stats.approvedCount,
            selectedApprovedCount = stats.selectedApprovedCount,
            invalidCount = stats.invalidCount,
            selectedCount = stats.selectedCount
        )
    }

    private val supplementaryFlow = combine(
        groupRepository.allGroups,
        contactRepository.importSummaries,
        contactRepository.exportHistory,
        transientExportState
    ) { groups, summaries, history, exportState ->
        Triple(groups, summaries to history, exportState)
    }

    val uiState: StateFlow<ContactsUiState> = combine(
        coreDataFlow,
        supplementaryFlow
    ) { core, (groups, summariesAndHistory, exportState) ->
        core.copy(
            availableGroups = groups,
            importSummaries = summariesAndHistory.first,
            exportHistory = summariesAndHistory.second,
            availableAccounts = exportState.availableAccounts,
            isExporting = exportState.isExporting,
            lastExportSuccess = exportState.lastExportSuccess,
            showContactsPermissionDialog = exportState.showContactsPermissionDialog,
            showAccountPickerDialog = exportState.showAccountPickerDialog,
            pendingDeviceSaveScope = exportState.pendingDeviceSaveScope,
            generatedExportFiles = exportState.generatedExportFiles
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ContactsUiState()
    )

    private val _chatImport = MutableStateFlow<ChatImportPreview?>(null)
    val chatImport: StateFlow<ChatImportPreview?> = _chatImport

    /** Reads a shared or picked chat export. Nothing is saved until [confirmChatImport]. */
    fun previewChatExport(uri: Uri) {
        val app = getApplication<Application>()
        // Only other apps' documents: never file:// paths or this app's own private files.
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority == "${app.packageName}.fileprovider") {
            _messages.tryEmit("That file can't be imported.")
            return
        }
        viewModelScope.launch {
            val preview = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = queryDisplayName(app.contentResolver, uri).orEmpty()
                    app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        WhatsAppChatExportParser.parse(reader)?.let {
                            ChatImportPreview(
                                groupName = WhatsAppChatExportParser.groupNameFromFileName(fileName)
                                    .ifEmpty { "WhatsApp group" },
                                numbers = it.numbers,
                                namedOnly = it.namedOnly
                            )
                        }
                    }
                }.getOrNull()
            }
            if (preview == null) {
                _messages.tryEmit("Not a WhatsApp chat export. Export the chat without media and try again.")
            } else {
                _chatImport.value = preview
            }
        }
    }

    fun dismissChatImport() {
        _chatImport.value = null
    }

    fun confirmChatImport() {
        val preview = _chatImport.value ?: return
        _chatImport.value = null
        viewModelScope.launch {
            if (!groupRepository.hasGroup(preview.groupName)) {
                groupRepository.addGroup(preview.groupName, WhatsAppTarget.WHATSAPP)
            }
            val outcome = contactRepository.importContacts(
                incoming = preview.numbers.map {
                    RawImportedContact(name = "", rawPhone = it, sourceGroup = preview.groupName)
                },
                sourceType = ImportSourceType.CHAT_EXPORT,
                fallbackSourceGroup = preview.groupName
            )
            _messages.tryEmit(formatOutcomeMessage(outcome.uniqueAdded, outcome.duplicatesRemoved, outcome.invalidCount))
        }
    }

    private val _pendingGroupName = MutableStateFlow<String?>(null)
    /** A group name read from WhatsApp, waiting for the user to approve it. */
    val pendingGroupName: StateFlow<String?> = _pendingGroupName

    fun proposeGroup(name: String) {
        _pendingGroupName.value = name.replace("|", " ").trim().take(100).ifEmpty { null }
    }

    fun dismissPendingGroup() {
        _pendingGroupName.value = null
    }

    fun confirmPendingGroup() {
        val name = _pendingGroupName.value ?: return
        _pendingGroupName.value = null
        viewModelScope.launch {
            if (groupRepository.hasGroup(name)) {
                _messages.tryEmit("$name is already in My Groups.")
            } else {
                groupRepository.addGroup(name, WhatsAppTarget.WHATSAPP)
                _messages.tryEmit("Added $name.")
            }
        }
    }

    fun setFilter(filter: ContactFilter) {
        if (filterFlow.value != filter) {
            filterFlow.value = filter
            pageLimitFlow.value = ContactRepository.DEFAULT_PAGE_SIZE
        }
    }

    fun loadMoreContacts() {
        val current = uiState.value
        if (current.hasMoreContacts) {
            pageLimitFlow.value = current.loadedPageLimit + ContactRepository.DEFAULT_PAGE_SIZE
        }
    }

    fun addManualContact(
        name: String,
        rawPhone: String,
        sourceGroup: String,
        notes: String
    ) {
        viewModelScope.launch {
            val outcome = contactRepository.importContacts(
                incoming = listOf(
                    RawImportedContact(
                        name = name,
                        rawPhone = rawPhone,
                        sourceGroup = sourceGroup,
                        notes = notes
                    )
                ),
                sourceType = ImportSourceType.MANUAL,
                fallbackSourceGroup = sourceGroup
            )
            _messages.tryEmit(formatOutcomeMessage(outcome.uniqueAdded, outcome.duplicatesRemoved, outcome.invalidCount))
        }
    }

    fun importBulkText(text: String, sourceGroup: String) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.Default) { CsvContactParser.parseBulkText(text) }
            if (parsed.isEmpty()) {
                _messages.tryEmit("No contact entries found in the pasted text.")
                return@launch
            }
            val outcome = contactRepository.importContacts(
                incoming = parsed,
                sourceType = ImportSourceType.BULK_PASTE,
                fallbackSourceGroup = sourceGroup
            )
            _messages.tryEmit(formatOutcomeMessage(outcome.uniqueAdded, outcome.duplicatesRemoved, outcome.invalidCount))
        }
    }

    /**
     * Imports contacts from a user-selected CSV document via Storage Access Framework (no storage permission needed).
     */
    fun importFromCsvUri(uri: Uri, fallbackSourceGroup: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        CsvContactParser.parseCsvReader(reader)
                    }
                }.getOrNull()
            }
            if (parsed == null) {
                _messages.tryEmit("Could not read the selected CSV file.")
                return@launch
            }
            if (parsed.isEmpty()) {
                _messages.tryEmit("No contact rows found in CSV file.")
                return@launch
            }
            val outcome = withContext(Dispatchers.IO) {
                contactRepository.importContacts(
                    incoming = parsed,
                    sourceType = ImportSourceType.CSV,
                    fallbackSourceGroup = fallbackSourceGroup
                )
            }
            _messages.tryEmit(
                "CSV imported: ${formatOutcomeMessage(outcome.uniqueAdded, outcome.duplicatesRemoved, outcome.invalidCount)}"
            )
        }
    }

    /**
     * Reads ONLY the single device contact explicitly chosen via Android's zero-permission Phone picker.
     */
    fun importFromPickedContactUri(uri: Uri, sourceGroup: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val picked = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.query(
                        uri,
                        arrayOf(
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                        ),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val name = cursor.getString(0).orEmpty()
                            val phone = cursor.getString(1).orEmpty()
                            RawImportedContact(name = name, rawPhone = phone, sourceGroup = sourceGroup)
                        } else {
                            null
                        }
                    }
                }.getOrNull()
            }
            if (picked == null || picked.rawPhone.isBlank()) {
                _messages.tryEmit("Could not read a phone number from the selected contact.")
                return@launch
            }
            val outcome = contactRepository.importContacts(
                incoming = listOf(picked),
                sourceType = ImportSourceType.CONTACT_PICKER,
                fallbackSourceGroup = sourceGroup
            )
            _messages.tryEmit(formatOutcomeMessage(outcome.uniqueAdded, outcome.duplicatesRemoved, outcome.invalidCount))
        }
    }

    fun correctContact(
        contact: ContactEntity,
        newName: String,
        newRawPhone: String,
        newSourceGroup: String,
        newNotes: String
    ) {
        viewModelScope.launch {
            when (val result = contactRepository.correctContact(contact, newName, newRawPhone, newSourceGroup, newNotes)) {
                is CorrectionOutcome.MergedIntoExisting -> {
                    _messages.tryEmit(
                        "Merged duplicate into ${result.mergedContact.displayName} (${result.mergedContact.normalizedPhone})."
                    )
                }
                is CorrectionOutcome.Updated -> {
                    val label = if (result.contact.isValid) "Contact updated." else "Updated (still invalid — check number format)."
                    _messages.tryEmit(label)
                }
            }
        }
    }

    fun toggleSelection(contact: ContactEntity) {
        viewModelScope.launch { contactRepository.toggleSelection(contact) }
    }

    fun selectAll() {
        viewModelScope.launch { contactRepository.selectAll() }
    }

    fun deselectAll() {
        viewModelScope.launch { contactRepository.deselectAll() }
    }

    fun deleteSelected() {
        viewModelScope.launch {
            val count = contactRepository.deleteSelected()
            if (count > 0) {
                _messages.tryEmit("Deleted $count selected contact(s).")
            }
        }
    }

    fun deleteContact(contact: ContactEntity) {
        viewModelScope.launch {
            contactRepository.deleteContact(contact)
            _messages.tryEmit("Contact removed.")
        }
    }

    fun toggleApproved(contact: ContactEntity) {
        if (!contact.isValid) {
            _messages.tryEmit("Invalid contacts cannot be approved. Please correct the phone number first.")
            return
        }
        viewModelScope.launch {
            contactRepository.toggleApproved(contact)
        }
    }

    fun approveSelected() {
        viewModelScope.launch {
            val count = contactRepository.approveSelected()
            if (count > 0) {
                _messages.tryEmit("Approved $count valid selected contact(s).")
            } else {
                _messages.tryEmit("No unapproved valid contacts in the current selection.")
            }
        }
    }

    fun approveAllValid() {
        viewModelScope.launch {
            val count = contactRepository.approveAllValid()
            if (count > 0) {
                _messages.tryEmit("Approved $count valid contact(s).")
            } else {
                _messages.tryEmit("All valid contacts are already approved.")
            }
        }
    }

    fun openContactsPermissionDialog(scope: ExportScope) {
        transientExportState.value = transientExportState.value.copy(
            pendingDeviceSaveScope = scope,
            showContactsPermissionDialog = true
        )
    }

    fun dismissContactsPermissionDialog() {
        transientExportState.value = transientExportState.value.copy(
            showContactsPermissionDialog = false
        )
    }

    fun confirmContactsPermissionDialog() {
        transientExportState.value = transientExportState.value.copy(
            showContactsPermissionDialog = false
        )
        _events.tryEmit(ContactsUiEvent.RequestContactsPermissions)
    }

    fun openAccountPickerForScope(scope: ExportScope) {
        transientExportState.value = transientExportState.value.copy(
            pendingDeviceSaveScope = scope
        )
        loadDeviceAccountsAndShowPicker()
    }

    fun dismissAccountPickerDialog() {
        transientExportState.value = transientExportState.value.copy(
            showAccountPickerDialog = false
        )
    }

    fun onContactsPermissionResult(granted: Boolean) {
        if (granted) {
            loadDeviceAccountsAndShowPicker()
        } else {
            _events.tryEmit(
                ContactsUiEvent.ShowMessage("Contacts permission denied. You can still export or share a VCF file.")
            )
        }
    }

    fun loadDeviceAccountsAndShowPicker() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val accounts = withContext(Dispatchers.IO) {
                DeviceContactsSaver.loadAvailableAccounts(app.contentResolver)
            }
            transientExportState.value = transientExportState.value.copy(
                availableAccounts = accounts,
                showAccountPickerDialog = true
            )
        }
    }

    fun saveApprovedToDeviceContacts(
        account: ContactsAccountOption,
        scope: ExportScope = transientExportState.value.pendingDeviceSaveScope
    ) {
        transientExportState.value = transientExportState.value.copy(
            showAccountPickerDialog = false,
            isExporting = true
        )

        viewModelScope.launch {
            val app = getApplication<Application>()
            val outcome = withContext(Dispatchers.IO) {
                val candidates = contactRepository.getApprovedValidSnapshot(
                    selectedOnly = (scope == ExportScope.SELECTED_APPROVED)
                )
                val totalInvalid = contactRepository.getInvalidCount()
                DeviceContactsSaver.saveApprovedContacts(
                    context = app,
                    candidates = candidates,
                    account = account,
                    totalInvalidInSource = totalInvalid
                )
            }

            if (outcome.savedCount > 0 || !outcome.interrupted) {
                contactRepository.recordExportHistory(
                    exportType = ExportActionType.DEVICE_CONTACTS,
                    exportedCount = outcome.savedCount,
                    skippedDuplicates = outcome.skippedDuplicates,
                    invalidExcluded = outcome.invalidExcluded,
                    destinationLabel = outcome.accountLabel
                )
            }

            val summary = ExportSuccessSummary(
                title = if (outcome.interrupted) {
                    "Save Interrupted"
                } else {
                    "Saved to Android Contacts"
                },
                totalApproved = outcome.totalApprovedInput,
                exportedCount = outcome.savedCount,
                skippedDuplicates = outcome.skippedDuplicates,
                invalidExcluded = outcome.invalidExcluded,
                destinationLabel = outcome.accountLabel,
                wasInterrupted = outcome.interrupted,
                note = outcome.errorMessage
                    ?: "Existing matching phone numbers were skipped and never overwritten."
            )

            transientExportState.value = transientExportState.value.copy(
                isExporting = false,
                lastExportSuccess = summary
            )
            _events.tryEmit(ContactsUiEvent.OpenSuccessScreen)
        }
    }

    fun exportVcfToUri(uri: Uri, fallbackFileName: String, scope: ExportScope) {
        transientExportState.value = transientExportState.value.copy(isExporting = true)

        viewModelScope.launch {
            val app = getApplication<Application>()
            val plan = withContext(Dispatchers.IO) {
                val candidates = contactRepository.getApprovedValidSnapshot(
                    selectedOnly = (scope == ExportScope.SELECTED_APPROVED)
                )
                val totalInvalid = contactRepository.getInvalidCount()
                VcfExporter.buildExportPlan(
                    candidates = candidates,
                    totalInvalidInSource = totalInvalid
                )
            }
            if (plan.contactsToExport.isEmpty()) {
                transientExportState.value = transientExportState.value.copy(isExporting = false)
                _events.tryEmit(ContactsUiEvent.ShowMessage("No approved valid contacts available to export."))
                return@launch
            }

            val resolvedName = withContext(Dispatchers.IO) {
                queryDisplayName(app.contentResolver, uri) ?: fallbackFileName
            }
            val result = withContext(Dispatchers.IO) {
                val stream = runCatching { app.contentResolver.openOutputStream(uri) }.getOrNull()
                if (stream == null) {
                    VcfWriteResult.Failure(
                        message = "Unable to open destination file for writing.",
                        interrupted = false
                    )
                } else {
                    stream.use { output ->
                        VcfExporter.writeVcfToStream(
                            plan = plan,
                            outputStream = output,
                            fileName = resolvedName
                        )
                    }
                }
            }

            when (result) {
                is VcfWriteResult.Success -> {
                    val destinationLabel = "VCF File • ${result.fileName}"
                    contactRepository.recordExportHistory(
                        exportType = ExportActionType.VCF_EXPORT,
                        exportedCount = result.plan.exportedCount,
                        skippedDuplicates = result.plan.skippedDuplicates,
                        invalidExcluded = result.plan.invalidExcluded,
                        destinationLabel = destinationLabel
                    )
                    transientExportState.value = transientExportState.value.copy(
                        isExporting = false,
                        lastExportSuccess = ExportSuccessSummary(
                            title = "VCF Export Complete",
                            totalApproved = result.plan.totalApprovedInput,
                            exportedCount = result.plan.exportedCount,
                            skippedDuplicates = result.plan.skippedDuplicates,
                            invalidExcluded = result.plan.invalidExcluded,
                            destinationLabel = destinationLabel,
                            shareUri = uri,
                            shareFileName = result.fileName,
                            note = "Combined vCard 3.0 (UTF-8) file written successfully."
                        )
                    )
                    _events.tryEmit(ContactsUiEvent.OpenSuccessScreen)
                }

                is VcfWriteResult.Failure -> {
                    // Do NOT write a misleading success record into export history on failure/interruption
                    transientExportState.value = transientExportState.value.copy(isExporting = false)
                    _events.tryEmit(ContactsUiEvent.ShowMessage(result.message))
                }
            }
        }
    }

    fun shareVcf(scope: ExportScope) {
        transientExportState.value = transientExportState.value.copy(isExporting = true)

        viewModelScope.launch {
            val app = getApplication<Application>()
            val plan = withContext(Dispatchers.IO) {
                val candidates = contactRepository.getApprovedValidSnapshot(
                    selectedOnly = (scope == ExportScope.SELECTED_APPROVED)
                )
                val totalInvalid = contactRepository.getInvalidCount()
                VcfExporter.buildExportPlan(
                    candidates = candidates,
                    totalInvalidInSource = totalInvalid
                )
            }
            if (plan.contactsToExport.isEmpty()) {
                transientExportState.value = transientExportState.value.copy(isExporting = false)
                _events.tryEmit(ContactsUiEvent.ShowMessage("No approved valid contacts available to share."))
                return@launch
            }

            val fileName = VcfExporter.buildDefaultFileName()
            val preparedResult = withContext(Dispatchers.IO) {
                VcfShareHelper.prepareShareFile(
                    context = app,
                    plan = plan,
                    fileName = fileName
                )
            }

            preparedResult.fold(
                onSuccess = { prepared ->
                    val destinationLabel = "Shared VCF • ${prepared.writeResult.fileName}"
                    contactRepository.recordExportHistory(
                        exportType = ExportActionType.VCF_SHARE,
                        exportedCount = prepared.writeResult.plan.exportedCount,
                        skippedDuplicates = prepared.writeResult.plan.skippedDuplicates,
                        invalidExcluded = prepared.writeResult.plan.invalidExcluded,
                        destinationLabel = destinationLabel
                    )
                    val files = withContext(Dispatchers.IO) { VcfShareHelper.listGeneratedExportFiles(app) }
                    transientExportState.value = transientExportState.value.copy(
                        isExporting = false,
                        generatedExportFiles = files,
                        lastExportSuccess = ExportSuccessSummary(
                            title = "VCF Ready to Share",
                            totalApproved = prepared.writeResult.plan.totalApprovedInput,
                            exportedCount = prepared.writeResult.plan.exportedCount,
                            skippedDuplicates = prepared.writeResult.plan.skippedDuplicates,
                            invalidExcluded = prepared.writeResult.plan.invalidExcluded,
                            destinationLabel = destinationLabel,
                            shareUri = prepared.contentUri,
                            shareFileName = prepared.writeResult.fileName,
                            note = "Temporary read-only link created safely via FileProvider. Delete anytime from Privacy Center."
                        )
                    )
                    _events.tryEmit(
                        ContactsUiEvent.LaunchShareSheet(
                            uri = prepared.contentUri,
                            fileName = prepared.writeResult.fileName
                        )
                    )
                    _events.tryEmit(ContactsUiEvent.OpenSuccessScreen)
                },
                onFailure = { error ->
                    transientExportState.value = transientExportState.value.copy(isExporting = false)
                    _events.tryEmit(
                        ContactsUiEvent.ShowMessage(error.message ?: "Failed to prepare VCF file for sharing.")
                    )
                }
            )
        }
    }

    fun clearLastExportSuccess() {
        transientExportState.value = transientExportState.value.copy(lastExportSuccess = null)
    }

    fun deleteExportHistoryEntry(entry: ExportHistoryEntity) {
        viewModelScope.launch {
            contactRepository.deleteExportHistoryEntry(entry)
            _messages.tryEmit("Export history entry removed.")
        }
    }

    fun refreshGeneratedExportFiles() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val files = withContext(Dispatchers.IO) { VcfShareHelper.listGeneratedExportFiles(app) }
            transientExportState.value = transientExportState.value.copy(generatedExportFiles = files)
        }
    }

    fun deleteGeneratedExportFile(fileName: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val deleted = withContext(Dispatchers.IO) { VcfShareHelper.deleteGeneratedExportFile(app, fileName) }
            val files = withContext(Dispatchers.IO) { VcfShareHelper.listGeneratedExportFiles(app) }
            transientExportState.value = transientExportState.value.copy(generatedExportFiles = files)
            _messages.tryEmit(if (deleted) "Deleted export file $fileName." else "Could not delete export file.")
        }
    }

    fun deleteAllGeneratedExportFiles() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val count = withContext(Dispatchers.IO) { VcfShareHelper.deleteAllGeneratedExportFiles(app) }
            transientExportState.value = transientExportState.value.copy(generatedExportFiles = emptyList())
            _messages.tryEmit(
                if (count > 0) "Deleted $count temporary export file(s)." else "No temporary export files to delete."
            )
        }
    }

    fun deleteAllContacts() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val count = withContext(Dispatchers.IO) {
                // Shared VCF files are copies of the contacts, so they are removed too.
                VcfShareHelper.deleteAllGeneratedExportFiles(app)
                contactRepository.deleteAllContacts()
            }
            val files = withContext(Dispatchers.IO) { VcfShareHelper.listGeneratedExportFiles(app) }
            transientExportState.value = transientExportState.value.copy(generatedExportFiles = files)
            pageLimitFlow.value = ContactRepository.DEFAULT_PAGE_SIZE
            _messages.tryEmit("Deleted $count stored contact(s).")
        }
    }

    fun clearImportHistory() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { contactRepository.clearImportHistory() }
            _messages.tryEmit("Cleared $count import history record(s).")
        }
    }

    fun clearExportHistory() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { contactRepository.clearExportHistory() }
            _messages.tryEmit("Cleared $count export history record(s).")
        }
    }

    fun deleteAllGroups() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { groupRepository.deleteAllGroups() }
            _messages.tryEmit("Deleted $count saved group record(s).")
        }
    }

    private fun queryDisplayName(contentResolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
    }

    private fun formatOutcomeMessage(uniqueAdded: Int, duplicatesRemoved: Int, invalidCount: Int): String {
        val parts = mutableListOf<String>()
        if (uniqueAdded > 0) parts.add("$uniqueAdded added")
        if (duplicatesRemoved > 0) parts.add("$duplicatesRemoved duplicate(s) merged")
        if (invalidCount > 0) parts.add("$invalidCount invalid")
        return if (parts.isEmpty()) "No changes made." else parts.joinToString(" • ")
    }
}
