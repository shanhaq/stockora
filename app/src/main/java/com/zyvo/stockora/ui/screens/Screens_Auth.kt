@file:OptIn(ExperimentalMaterial3Api::class)

package com.zyvo.stockora.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyvo.stockora.ui.AppViewModel
import com.zyvo.stockora.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(vm: AppViewModel) {
    val prefs by vm.prefsState.collectAsState()
    var hasLocalShop by remember { mutableStateOf<Boolean?>(null) }
    var createMode by remember { mutableStateOf(true) }
    var showSupabase by remember { mutableStateOf(false) }

    var shopName by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("PKR") }
    var supabaseUrl by remember { mutableStateOf(prefs.supabaseUrl) }
    var supabaseKey by remember { mutableStateOf(prefs.anonKey) }

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        hasLocalShop = runCatching { vm.db.shopDao().first() != null }.getOrDefault(false)
        if (hasLocalShop == true) createMode = false
    }
    LaunchedEffect(prefs.supabaseConfigured) {
        supabaseUrl = prefs.supabaseUrl
        supabaseKey = prefs.anonKey
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 12.dp)
        ) {
            Spacer(Modifier.height(24.dp))
            Icon(
                Icons.Rounded.Inventory2, contentDescription = null,
                modifier = Modifier.size(52.dp), tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(14.dp))
            Text("STOCKORA", style = MaterialTheme.typography.displaySmall, letterSpacing = 1.5.sp)
            Text(
                if (createMode) "Set up your shop in one minute" else "Sign in to your shop",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            if (createMode) {
                AppCard {
                    OutlinedTextField(
                        value = shopName, onValueChange = { shopName = it },
                        label = { Text("Shop name") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = ownerName, onValueChange = { ownerName = it },
                        label = { Text("Your name (Owner)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = currency, onValueChange = { currency = it.uppercase().take(4) },
                        label = { Text("Currency code (PKR, USD, INR…)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            AppCard {
                OutlinedTextField(
                    value = email, onValueChange = { email = it },
                    label = { Text("Email") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(10.dp))
                PasswordField(password, { password = it }, "Password (min 8 characters)")
            }

            if (error.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = if (createMode) "Create shop" else "Sign in",
                onClick = {
                    busy = true; error = ""
                    scope.launch {
                        val result = if (createMode) {
                            vm.setupShop(shopName, ownerName, email, password, currency.ifBlank { "PKR" })
                        } else vm.login(email, password)
                        result.onFailure { error = it.message ?: "Something went wrong" }
                        busy = false
                    }
                },
                loading = busy,
                enabled = email.isNotBlank() && password.isNotBlank() &&
                    (!createMode || (shopName.isNotBlank() && ownerName.isNotBlank()))
            )

            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = { createMode = !createMode; error = "" },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(
                    if (createMode) "Already have a shop? Sign in"
                    else if (hasLocalShop == false) "New here? Create your shop"
                    else "Create another shop on this device"
                )
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            Spacer(Modifier.height(8.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Supabase sync", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (prefs.supabaseConfigured) "Connected · ${prefs.supabaseUrl.substringAfter("//").take(28)}"
                        else "Optional — enables multi-device sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { showSupabase = !showSupabase }) {
                    Text(if (showSupabase) "Hide" else "Configure")
                }
            }

            if (showSupabase) {
                AppCard {
                    Field(supabaseUrl, { supabaseUrl = it }, "Project URL (https://xxx.supabase.co)")
                    Spacer(Modifier.height(10.dp))
                    Field(supabaseKey, { supabaseKey = it }, "Anon public key")
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton("Save Supabase settings", onClick = {
                        scope.launch {
                            vm.saveSupabase(supabaseUrl, supabaseKey)
                                .onSuccess { error = "" }
                                .onFailure { error = it.message ?: "Invalid settings" }
                        }
                    })
                    Text(
                        "Run supabase/schema.sql in your project first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                "Offline-first · your data stays on this device until you connect Supabase",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
