package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AppShortcut
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

@Composable
fun PermissionExplanationDialog(
    onConfirmOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    BasePermissionDialog(
        icon = Icons.Rounded.Layers,
        title = stringResource(id = R.string.perm_dialog_title),
        body = stringResource(id = R.string.perm_dialog_body),
        points = listOf(
            stringResource(id = R.string.perm_dialog_point_1),
            stringResource(id = R.string.perm_dialog_point_2),
            stringResource(id = R.string.perm_dialog_point_3)
        ),
        confirmText = stringResource(id = R.string.perm_dialog_cta),
        confirmTag = "permission_dialog_confirm_button",
        dismissTag = "permission_dialog_dismiss_button",
        onConfirm = onConfirmOpenSettings,
        onDismiss = onDismiss
    )
}

@Composable
fun UsageAccessExplanationDialog(
    onConfirmOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    BasePermissionDialog(
        icon = Icons.Rounded.AppShortcut,
        title = stringResource(id = R.string.usage_dialog_title),
        body = stringResource(id = R.string.usage_dialog_body),
        points = listOf(
            stringResource(id = R.string.usage_dialog_point_1),
            stringResource(id = R.string.usage_dialog_point_2),
            stringResource(id = R.string.usage_dialog_point_3)
        ),
        confirmText = stringResource(id = R.string.usage_dialog_cta),
        confirmTag = "usage_dialog_confirm_button",
        dismissTag = "usage_dialog_dismiss_button",
        onConfirm = onConfirmOpenSettings,
        onDismiss = onDismiss
    )
}

@Composable
fun ContactsPermissionExplanationDialog(
    onConfirmRequest: () -> Unit,
    onDismiss: () -> Unit
) {
    BasePermissionDialog(
        icon = Icons.Rounded.Layers,
        title = stringResource(id = R.string.contacts_perm_dialog_title),
        body = stringResource(id = R.string.contacts_perm_dialog_body),
        points = listOf(
            stringResource(id = R.string.contacts_perm_dialog_point_1),
            stringResource(id = R.string.contacts_perm_dialog_point_2),
            stringResource(id = R.string.contacts_perm_dialog_point_3)
        ),
        confirmText = stringResource(id = R.string.contacts_perm_dialog_cta),
        confirmTag = "contacts_perm_dialog_confirm_button",
        dismissTag = "contacts_perm_dialog_dismiss_button",
        onConfirm = onConfirmRequest,
        onDismiss = onDismiss
    )
}

@Composable
private fun BasePermissionDialog(
    icon: ImageVector,
    title: String,
    body: String,
    points: List<String>,
    confirmText: String,
    confirmTag: String,
    dismissTag: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        icon = {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                points.forEach { point ->
                    PermissionPoint(point)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(confirmTag),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(text = confirmText)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(dismissTag)
            ) {
                Text(text = stringResource(id = R.string.action_not_now))
            }
        }
    )
}

@Composable
private fun PermissionPoint(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
