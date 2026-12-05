package app.smsorganizer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.data.Look
import app.smsorganizer.domain.Section
import app.smsorganizer.domain.Senders

private enum class Dest(val label: String, val icon: ImageVector, val section: Section?) {
    Inbox("Inbox", Icons.Outlined.Inbox, null),
    People("People", Icons.Outlined.People, Section.PEOPLE),
    Sorting("Sorting", Icons.Outlined.Tune, Section.SORTING),
    Ai("AI", Icons.Outlined.AutoAwesome, Section.AI),
    Settings("Settings", Icons.Outlined.Settings, Section.SETTINGS),
}

@Composable
fun AppRoot(vm: MainViewModel, actions: Actions) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val loaded by vm.settingsLoaded.collectAsStateWithLifecycle()
    val thread by vm.thread.collectAsStateWithLifecycle()
    val compose by vm.composeOpen.collectAsStateWithLifecycle()
    val otp by vm.otpCurrent.collectAsStateWithLifecycle()
    val otpList by vm.otpList.collectAsStateWithLifecycle()
    var dest by rememberSaveable { mutableStateOf(Dest.Inbox) }

    Surface(color = MaterialTheme.colorScheme.background) {
        // Until the saved settings are read, show nothing. Showing the first-steps page here was the "it goes back to first steps" bug.
        if (!loaded) { Box(Modifier.fillMaxSize()); return@Surface }
        // First steps only on the very first run. Losing SMS access later shows a banner in the Inbox instead of throwing you out.
        if (!s.onboarded) { Onboarding(vm, actions); return@Surface }
        PinGate(vm, Section.APP) {
            val t = thread
            if (t != null) ThreadScreen(vm, t) else Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    NavigationBar(containerColor = if (s.look == Look.IOS) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.primaryContainer) {
                        Dest.entries.forEach { d ->
                            NavigationBarItem(selected = dest == d, onClick = { dest = d }, icon = { Icon(d.icon, d.label) }, label = { Text(d.label) },
                                colors = if (s.look == Look.IOS) NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent) else NavigationBarItemDefaults.colors())
                        }
                    }
                },
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    val screen: @Composable () -> Unit = {
                        when (dest) {
                            Dest.Inbox -> InboxScreen(vm, actions)
                            Dest.People -> PeopleScreen(vm, actions)
                            Dest.Sorting -> SortingScreen(vm)
                            Dest.Ai -> AiScreen(vm, actions)
                            Dest.Settings -> SettingsScreen(vm, actions)
                        }
                    }
                    dest.section?.let { PinGate(vm, it, screen) } ?: screen()
                }
            }
            if (compose) ComposeDialog(vm, actions) { vm.composeOpen.value = false }
            otp?.let { OtpPopup(vm, it) { vm.otpCurrent.value = null } }
            otpList?.let { OtpListDialog(vm, it) { vm.otpList.value = null } }
        }
    }
}

/** New message: type a number, or search your contacts by name or number. */
@Composable
private fun ComposeDialog(vm: MainViewModel, actions: Actions, onDismiss: () -> Unit) {
    val access by vm.access.collectAsStateWithLifecycle()
    val contacts by vm.deviceContacts.collectAsStateWithLifecycle()
    var to by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    val suggestions = remember(to, contacts) { if (to.isBlank()) emptyList() else vm.searchContacts(to).take(5) }
    LaunchedEffect(access.contacts) { if (access.contacts && contacts.isEmpty()) vm.reloadContacts() }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("New message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(to, { to = it }, label = { Text("To (number or contact name)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (!access.contacts) TextButton(onClick = { actions.requestPermissions(arrayOf(android.Manifest.permission.READ_CONTACTS)) }) { Text("Allow contacts to search by name") }
                if (suggestions.isNotEmpty()) LazyColumn(Modifier.heightIn(max = 180.dp)) {
                    items(suggestions) { c ->
                        Column(Modifier.fillMaxWidth().clickable { to = c.number }.padding(vertical = 6.dp)) {
                            Text(c.name.ifBlank { c.number }, maxLines = 1)
                            Text(c.number, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                OutlinedTextField(body, { body = it }, label = { Text("Message") }, modifier = Modifier.fillMaxWidth(), maxLines = 5)
            }
        },
        confirmButton = {
            // A typed name sends to the best matching contact.
            val dest = if (to.any { it.isDigit() }) to.trim() else suggestions.firstOrNull()?.number.orEmpty()
            TextButton(enabled = dest.isNotBlank() && body.isNotBlank(), onClick = {
                if (vm.send(dest, body)) { vm.openThread(Senders.core(dest), dest); onDismiss() }
            }) { Text("Send") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
