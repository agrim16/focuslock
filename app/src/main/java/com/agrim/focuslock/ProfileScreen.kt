package com.agrim.focuslock

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfileScreen() {
    val context = LocalContext.current
    val user = FirebaseAuth.getInstance().currentUser
    val scope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }
    var syncMessage by remember { mutableStateOf("Statistics sync has not been checked yet.") }

    Column(
        modifier = Modifier.fillMaxSize().padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text("My Profile", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("GOOGLE ACCOUNT", style = MaterialTheme.typography.labelMedium)
                Text(user?.displayName ?: "FocusLock user",
                    style = MaterialTheme.typography.titleLarge)
                Text(user?.email ?: "No email available")
                HorizontalDivider()
                Text("Account UID", fontWeight = FontWeight.Bold)
                Text(user?.uid ?: "Not signed in", style = MaterialTheme.typography.bodySmall)
                Text(if (user != null) "Status: Signed in" else "Status: Signed out")
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("STATISTICS SYNC", style = MaterialTheme.typography.titleMedium)
                Text(syncMessage)
                Button(
                    enabled = user != null && !syncing,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            syncing = true
                            syncMessage = "Syncing statistics..."
                            val success = withContext(Dispatchers.IO) {
                                PersonalStats.syncSelf(context)
                            }
                            syncMessage = if (success) {
                                "Successfully synced at " +
                                    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                            } else {
                                "Sync failed. Check your internet connection and sign-in."
                            }
                            syncing = false
                        }
                    }
                ) { Text(if (syncing) "Syncing..." else "Sync Now") }
            }
        }

        Spacer(Modifier.weight(1f))
        OutlinedButton(
            enabled = user != null,
            modifier = Modifier.fillMaxWidth(),
            onClick = { FirebaseAuth.getInstance().signOut() }
        ) { Text("Sign Out") }
    }
}
