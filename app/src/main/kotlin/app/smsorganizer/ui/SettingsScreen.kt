package app.smsorganizer.ui

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.BuildConfig
import app.smsorganizer.data.*
import app.smsorganizer.domain.Section
import app.smsorganizer.domain.SwipeAction
import app.smsorganizer.ui.theme.PersianPalette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class Actions(val requestRole: () -> Unit, val requestPermissions: (Array<String>) -> Unit, val pickModel: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Seg(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (v, l) ->
            SegmentedButton(selected = v == selected, onClick = { onSelect(v) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) { Text(l) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel, actions: Actions) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showThemeDialog by remember { mutableStateOf(false) }
    var showSetPin by remember { mutableStateOf<Boolean?>(null) }   // null = hidden, false = create, true = change
    var showRemovePin by remember { mutableStateOf(false) }
    val p = s.pipeline
    val cats by vm.categories.collectAsStateWithLifecycle()
    val note by vm.note.collectAsStateWithLifecycle()
    var confirmResort by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text("Settings", fontSize = if (s.look == Look.IOS) 28.sp else 22.sp, fontWeight = if (s.look == Look.IOS) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(bottom = 8.dp))

            SectionCard("Appearance") {
                Seg(listOf(ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark", ThemeMode.AUTO to "Auto"), s.themeMode) { m -> vm.update { copy(themeMode = m) } }
                Spacer(Modifier.height(8.dp))
                Seg(listOf(Look.ANDROID to "Android", Look.IOS to "iOS"), s.look) { l -> vm.update { copy(look = l) } }
                Spacer(Modifier.height(12.dp))
                Text("Text size: ${(s.fontScale * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                Slider(value = s.fontScale, onValueChange = { v -> vm.update { copy(fontScale = (v * 20).roundToInt() / 20f) } }, valueRange = 0.8f..1.4f, steps = 11)
                ToggleRow("Compact rows", "Smaller rows, more messages on screen", s.compactRows) { on -> vm.update { copy(compactRows = on) } }
                ToggleRow("Show contact names", "Needs the Contacts permission", s.showContactNames) { on -> vm.update { copy(showContactNames = on) } }
                ToggleRow("24-hour clock", null, s.use24Hour) { on -> vm.update { copy(use24Hour = on) } }
                Text("Preview lines per message", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
                Seg(listOf(0 to "Auto", 1 to "1", 2 to "2", 3 to "3"), s.previewLines) { n -> vm.update { copy(previewLines = n) } }
                Spacer(Modifier.height(12.dp))
                val active = s.customThemes.getOrNull(s.activeCustomTheme)
                Text("Persian color: ${active?.name ?: PersianPalette[s.persianIdx.coerceIn(0, 7)].name}", style = MaterialTheme.typography.labelLarge)
                Slider(value = s.persianIdx.toFloat(), onValueChange = { v -> vm.update { copy(persianIdx = v.roundToInt(), activeCustomTheme = -1) } }, valueRange = 0f..7f, steps = 6)
                Swatches(s.persianIdx) { i -> vm.update { copy(persianIdx = i, activeCustomTheme = -1) } }
                Spacer(Modifier.height(12.dp))
                Text("My themes", style = MaterialTheme.typography.labelLarge)
                s.customThemes.forEachIndexed { i, t ->
                    Row(Modifier.fillMaxWidth().clickable { vm.update { copy(activeCustomTheme = i) } }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = s.activeCustomTheme == i, onClick = { vm.update { copy(activeCustomTheme = i) } })
                        Box(Modifier.size(16.dp).clip(CircleShape).background(PersianPalette[t.primaryIdx].color))
                        Spacer(Modifier.width(4.dp))
                        Box(Modifier.size(16.dp).clip(CircleShape).background(PersianPalette[t.accentIdx].color))
                        Text(t.name, Modifier.weight(1f).padding(start = 8.dp))
                        IconButton(onClick = { vm.update { copy(customThemes = customThemes - t, activeCustomTheme = -1) } }) { Icon(Icons.Outlined.Delete, "Delete theme") }
                    }
                }
                OutlinedButton(onClick = { showThemeDialog = true }) { Text("Create theme") }
            }

            PerfModeCard(vm)

            SectionCard("Messages & swipe") {
                Text("Swipe a message to the left", style = MaterialTheme.typography.labelLarge)
                SwipePicker(s.swipeLeft, s.swipeLeftList, cats, { a -> vm.update { copy(swipeLeft = a) } }, { id -> vm.update { copy(swipeLeftList = id) } })
                Text("Swipe a message to the right", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                SwipePicker(s.swipeRight, s.swipeRightList, cats, { a -> vm.update { copy(swipeRight = a) } }, { id -> vm.update { copy(swipeRightList = id) } })
                Spacer(Modifier.height(6.dp))
                ToggleRow("Tap opens the conversation", "Off: a tap on a code opens the code popup, otherwise nothing opens", s.tapOpensConversation) { on -> vm.update { copy(tapOpensConversation = on) } }
                ToggleRow("Opening marks as read", null, s.markReadOnOpen) { on -> vm.update { copy(markReadOnOpen = on) } }
                ToggleRow("Moving a message moves its whole sender", "Sending one contact to a list files every message from that sender there", s.moveWholeSender) { on -> vm.update { copy(moveWholeSender = on) } }
                ToggleRow("Remember where I put each sender", "Next messages from a sender you sorted go straight to that list, no AI needed", s.senderMemory) { on -> vm.update(reclassify = true) { copy(senderMemory = on) } }
                ToggleRow("Confirm before deleting for good", null, s.confirmDelete) { on -> vm.update { copy(confirmDelete = on) } }
                Text("Empty Trash automatically after", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                Seg(listOf(0 to "Never", 7 to "7 days", 30 to "30 days", 90 to "90 days"), s.trashDays) { d -> vm.update { copy(trashDays = d) } }
            }

            SectionCard("Notifications & codes") {
                ToggleRow("Show notifications", null, s.notifyEnabled) { on -> vm.update { copy(notifyEnabled = on) } }
                ToggleRow("Show message text in notifications", "Locked messages never show their text", s.notifyShowText, enabled = s.notifyEnabled) { on -> vm.update { copy(notifyShowText = on) } }
                ToggleRow("Code popup", "A big popup with a Copy button when a one-time code arrives", s.otpPopup) { on -> vm.update { copy(otpPopup = on) } }
                ToggleRow("Show the code in the notification", "Hidden on the lock screen until you unlock", s.otpInNotification, enabled = s.notifyEnabled) { on -> vm.update { copy(otpInNotification = on) } }
                ToggleRow("Copy new codes automatically", null, s.otpAutoCopy) { on -> vm.update { copy(otpAutoCopy = on) } }
                Text("Clear copied codes from the clipboard after", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                Seg(listOf(0 to "Never", 15 to "15 s", 30 to "30 s", 60 to "60 s"), s.clipboardClearSec) { n -> vm.update { copy(clipboardClearSec = n) } }
            }

            SectionCard("Strict Sender Control") {
                ToggleRow("Only approved senders in the main inbox", "People, contacts, allow-rules and approved senders surface normally; others wait in Pending. Lists marked \"Pass Strict\" (OTPs by default) always get through.", p.strict) { on ->
                    vm.update(reclassify = true) { copy(pipeline = pipeline.copy(strict = on)) }
                }
                if (p.strict) ToggleRow("Silence Pending notifications", null, p.strictSilencePending) { on -> vm.update(reclassify = true) { copy(pipeline = pipeline.copy(strictSilencePending = on)) } }
            }

            SectionCard("Security (PIN)") {
                if (s.pinRecord == null) {
                    Text("Add a PIN to lock the app, individual screens, lists and people. The PIN is stored only as a salted hash on this phone.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { showSetPin = false }, modifier = Modifier.padding(top = 8.dp)) { Text("Set PIN") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showSetPin = true }) { Text("Change") }
                        OutlinedButton(onClick = { showRemovePin = true }) { Text("Remove") }
                        OutlinedButton(onClick = { vm.lockNow() }) { Text("Lock now") }
                    }
                    Text("Lock these parts", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                    Section.entries.forEach { sec ->
                        ToggleRow(sec.label, if (sec == Section.SETTINGS) "You'll need the PIN to get back to this screen" else null, sec.name in s.lockedSections) { on ->
                            vm.update { copy(lockedSections = if (on) lockedSections + sec.name else lockedSections - sec.name) }
                        }
                    }
                    Text("Individual lists and people have their own lock switch in their editors.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Relock", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                    Seg(listOf(0 to "On leave", 1 to "1 min", 5 to "5 min", 15 to "15 min"), s.relockMinutes) { m -> vm.update { copy(relockMinutes = m) } }
                    ToggleRow("Hide in recent apps and block screenshots", null, s.secureWindow) { on -> vm.update { copy(secureWindow = on) } }
                }
            }

            SectionCard("Data") {
                Text("Re-sorts every message with the current lists, rules and people. In the lighter modes only the newest messages are re-sorted automatically, so use this after big changes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OutlinedButton(onClick = { confirmResort = true }) { Text("Re-sort everything") }
                    OutlinedButton(onClick = { vm.emptyTrash() }) { Text("Empty Trash") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.importAgain() }) { Text("Import messages again") }
                    OutlinedButton(onClick = { vm.clearLearning() }) { Text("Reset AI memory") }
                }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            }

            SectionCard("Permissions & privacy") {
                Text(if (BuildConfig.REMOTE_AI) "This build has internet access only for AI providers you configure and switch on. Messages are never sent anywhere else." else "This build has no internet permission. Messages, rules and AI memory never leave your device.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ToggleRow("Default SMS app", if (access.isDefault) "Active" else "Required to read and receive messages", access.isDefault) { if (!access.isDefault) actions.requestRole() }
                ToggleRow("Notifications", "Android 13+ asks at runtime", access.notifications) { if (!access.notifications) actions.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
                ToggleRow("Contacts (optional)", "Saved contacts count as approved senders; also lets you import people", access.contacts) { if (!access.contacts) actions.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS)) }
                if (BuildConfig.READ_ONLY_MODE) Text("This build can also run read-only (no default role); sideload/F-Droid only.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (showThemeDialog) ThemeDialog(onDismiss = { showThemeDialog = false }) { t ->
        vm.update { copy(customThemes = customThemes + t, activeCustomTheme = customThemes.size) }
        showThemeDialog = false
    }
    if (confirmResort) AlertDialog(onDismissRequest = { confirmResort = false }, title = { Text("Re-sort everything?") },
        text = { Text("Messages you moved by hand, pinned, archived or deleted keep their place. It runs in the background and can take a while on a big inbox.") },
        confirmButton = { TextButton(onClick = { confirmResort = false; vm.resortEverything() }) { Text("Re-sort") } },
        dismissButton = { TextButton(onClick = { confirmResort = false }) { Text("Cancel") } })
    showSetPin?.let { changing -> SetPinDialog(vm, changing) { showSetPin = null } }
    if (showRemovePin) PinDialog(vm, onDismiss = { showRemovePin = false }, onOk = { scope.launch { vm.removePin() }; showRemovePin = false })
}

@Composable
private fun ThemeDialog(onDismiss: () -> Unit, onSave: (UserTheme) -> Unit) {
    var name by remember { mutableStateOf("") }
    var primary by remember { mutableIntStateOf(3) }
    var accent by remember { mutableIntStateOf(2) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Create theme") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                Text("Primary", style = MaterialTheme.typography.labelLarge); Swatches(primary) { primary = it }
                Text("Accent", style = MaterialTheme.typography.labelLarge); Swatches(accent) { accent = it }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(UserTheme(name.trim(), primary, accent)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

/** Chooses what a swipe does; "Move to a list" also asks which list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwipePicker(action: SwipeAction, listId: String, cats: List<app.smsorganizer.domain.Category>, onAction: (SwipeAction) -> Unit, onList: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SwipeAction.entries.forEach { a -> FilterChip(selected = a == action, onClick = { onAction(a) }, label = { Text(a.label) }) }
    }
    if (action == SwipeAction.MOVE_TO_LIST) {
        Text("Which list?", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            cats.forEach { c -> FilterChip(selected = c.id == listId, onClick = { onList(c.id) }, label = { Text(c.name) }) }
        }
    }
}
