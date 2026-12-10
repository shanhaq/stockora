@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zyvo.stockora.data.*
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import kotlinx.coroutines.launch

private val PERM_LABELS = mapOf(
    PERM_PRODUCTS to "Products",
    PERM_STOCK to "Stock",
    PERM_PURCHASES to "Purchases",
    PERM_SUPPLIERS to "Suppliers",
    PERM_RETURNS to "Returns",
    PERM_REPORTS to "Reports",
    PERM_USERS to "Users"
)

@Composable
fun UsersScreen(vm: AppViewModel, onMenu: () -> Unit, onNavigate: (String) -> Unit) {
    val users by vm.users.collectAsState()
    val devices by vm.devices.collectAsState()
    val me by vm.currentUser.collectAsState()
    val prefs by vm.prefsState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isOwner = me?.role == ROLE_OWNER
    var adding by remember { mutableStateOf(false) }
    var signOutDevice by remember { mutableStateOf<Device?>(null) }

    ScreenScaffold(
        title = "Team & devices",
        subtitle = "${users.count { it.active }} active members · ${devices.count { it.isActive }} devices",
        onMenu = onMenu,
        floatingActionButton = {
            if (isOwner) {
                FloatingActionButton(onClick = { adding = true }) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = "Add member")
                }
            }
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {

            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Info, null,
                            tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Owner has full access. Managers and staff see only the permissions you tick. Adding a member creates a cloud login so they can sign in on their own device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { SectionTitle("Members", "${users.size}") }
            items(users, key = { it.id }) { u ->
                val isSelf = u.id == prefs.userId
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarCircle(u.name, color = roleColor(u.role))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(u.name + if (isSelf) " (you)" else "",
                                style = MaterialTheme.typography.titleMedium)
                            Text(u.email, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(5.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusChip(u.role, roleColor(u.role))
                                if (!u.active) StatusChip("DISABLED", MaterialTheme.colorScheme.error)
                            }
                            if (u.role != ROLE_OWNER && u.permissionSet().isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    permsText(u),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                    maxLines = 1
                                )
                            }
                        }
                        if (isOwner && !isSelf && u.role != ROLE_OWNER) {
                            Switch(
                                checked = u.active,
                                onCheckedChange = { checked ->
                                    scope.launch {
                                        vm.setUserActive(u, checked)
                                            .onSuccess {
                                                toast(context, if (checked) "Member enabled" else "Member disabled")
                                            }
                                            .onFailure { toast(context, it.message ?: "Could not update") }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            item { SectionTitle("Devices", "${devices.size}") }
            if (devices.isEmpty()) {
                item {
                    AppCard { Text("No devices registered yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            } else {
                items(devices, key = { it.id }) { d ->
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Smartphone, null,
                                tint = if (d.isActive) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    d.name + if (d.id == prefs.deviceId) " (this device)" else "",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    "Last seen ${formatDateTime(d.lastSeenAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!d.isActive) StatusChip("SIGNED OUT", MaterialTheme.colorScheme.error)
                            }
                            if (d.isActive && d.id != prefs.deviceId && isOwner) {
                                TextButton(onClick = { signOutDevice = d }) {
                                    Text("Sign out", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { onNavigate("settings") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp)); Text("Cloud & sync settings")
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    if (adding) {
        AddMemberDialog(vm, onDismiss = { adding = false })
    }

    signOutDevice?.let { d ->
        ConfirmDialog(
            title = "Sign out device?",
            text = "‘${d.name}’ will be signed out on its next sync. Its local data stays until the next sync removes it.",
            confirmLabel = "Sign out", danger = true,
            onConfirm = {
                scope.launch {
                    vm.removeDevice(d.id)
                        .onSuccess { toast(context, "Device signed out") }
                        .onFailure { toast(context, it.message ?: "Could not sign out") }
                }
            },
            onDismiss = { signOutDevice = null }
        )
    }
}

@Composable
private fun AddMemberDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val prefs by vm.prefsState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(ROLE_STAFF) }
    val perms = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Add member") },
        text = {
            Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                if (!prefs.supabaseConfigured) {
                    Text("Cloud sync is not set up — members can still sign in on this device, but not on their own until you add your Supabase URL and key in Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarnColor)
                    Spacer(Modifier.height(8.dp))
                }
                Field(name, { name = it }, "Full name")
                Spacer(Modifier.height(8.dp))
                Field(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
                Spacer(Modifier.height(8.dp))
                PasswordField(password, { password = it }, "Temporary password")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ROLE_MANAGER to "Manager", ROLE_STAFF to "Staff").forEach { (r, label) ->
                        FilterChip(selected = role == r, onClick = { role = r },
                            label = { Text(label) }, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Permissions", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                ALL_PERMISSIONS.forEach { perm ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = perms.contains(perm),
                            onCheckedChange = { checked ->
                                if (checked) perms.add(perm) else perms.remove(perm)
                            }
                        )
                        Text(PERM_LABELS[perm] ?: perm, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && name.isNotBlank() && email.contains("@") && password.length >= 8,
                onClick = {
                    busy = true; error = ""
                    scope.launch {
                        vm.addMember(name, email, password, role, perms.toSet())
                            .onSuccess {
                                busy = false
                                toast(context, "Member added")
                                onDismiss()
                            }
                            .onFailure {
                                busy = false
                                error = it.message ?: "Could not add member"
                            }
                    }
                }
            ) { Text(if (busy) "Adding…" else "Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}

private fun roleColor(role: String) = when (role) {
    ROLE_OWNER -> androidx.compose.ui.graphics.Color(0xFF0E7C66)
    ROLE_MANAGER -> androidx.compose.ui.graphics.Color(0xFF3E5C9A)
    else -> androidx.compose.ui.graphics.Color(0xFF7A5C1E)
}

private fun permsText(u: User): String =
    u.permissionSet().mapNotNull { PERM_LABELS[it] }.joinToString(", ").ifBlank { "No extra permissions" }
