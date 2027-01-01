package com.example.ui.groups

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ChatImportPreview

@Composable
fun ChatImportDialog(
    preview: ChatImportPreview,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(preview.groupName) },
        text = {
            Column {
                Text("${preview.numbers.size} number(s) found.")
                if (preview.namedOnly > 0) {
                    Text("${preview.namedOnly} sender(s) appear by name only, so they have no number here.")
                }
                Text("Only message people who have agreed to hear from you.")
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(preview.numbers) { Text(it) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = preview.numbers.isNotEmpty()) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
