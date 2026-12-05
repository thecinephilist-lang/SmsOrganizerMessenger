package app.smsorganizer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import app.smsorganizer.data.DeviceContact
import app.smsorganizer.data.Look
import app.smsorganizer.data.PersonEntity
import app.smsorganizer.data.toDomain
import app.smsorganizer.domain.NotifyMode
import app.smsorganizer.domain.Person

private val GROUPS = listOf("Family", "Friends", "Work", "VIP")

/**
 * People you know. Their numbers (or sender IDs) are approved senders under Strict Sender Control, are never junked,
 * and can each have their own list, notification behavior and PIN lock.
 */
@Composable
fun PeopleScreen(vm: MainViewModel, actions: Actions) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Person?>(null) }
    var picking by remember { mutableStateOf(false) }
    var addAll by remember { mutableStateOf(false) }
    val shown = people.map { it to it.toDomain() }.filter { (_, p) -> q.isBlank() || p.name.contains(q, true) || p.numbers.any { it.contains(q) } }
        .groupBy { it.second.group }.toSortedMap()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)) {
            item {
                Text("People", fontSize = if (s.look == Look.IOS) 28.sp else 22.sp, fontWeight = if (s.look == Look.IOS) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(bottom = 4.dp))
                Text("People you know are approved senders, never junked, and can have their own list, notification style and PIN lock.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(q, { q = it }, label = { Text("Search people or numbers") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { if (access.contacts) picking = true else actions.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS)) }) {
                        Text(if (access.contacts) "Pick contacts" else "Allow contacts")
                    }
                    if (access.contacts) Button(onClick = { addAll = true }) { Text("Add all contacts") }
                }
            }
            shown.forEach { (group, list) ->
                item(key = "h_$group") { Text(group, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)) }
                items(list, key = { it.first.id }) { (e, p) ->
                    val hide = p.locked && vm.pinSet && !unlocked
                    SectionCard {
                        Row(Modifier.clickable(enabled = !hide) { editing = p }, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (hide) "Locked person" else p.name, fontWeight = FontWeight.Medium)
                                Text(if (hide) "Unlock with your PIN to view" else p.numbers.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    if (p.notify != NotifyMode.NORMAL) Tag(p.notify.name.lowercase())
                                    if (p.locked) Tag("PIN")
                                    p.categoryId?.let { id -> vm.catMap.value[id]?.let { Tag("→ ${it.name}") } }
                                }
                            }
                        }
                    }
                }
            }
            if (people.isEmpty()) item { Text("No one yet. Add people manually or import from your contacts.", modifier = Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        ExtendedFloatingActionButton(onClick = { editing = Person(name = "", numbers = emptyList()) }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Add person") }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }
    editing?.let { p -> PersonEditor(p, vm, people.firstOrNull { it.id == p.id }) { editing = null } }
    if (picking) ContactPicker(vm) { picking = false }
    if (addAll) AlertDialog(onDismissRequest = { addAll = false }, title = { Text("Add all contacts?") },
        text = { Text("Every contact with a phone number becomes a person: an approved sender that is never junked. Numbers you already have are skipped. You can edit or delete any of them afterwards.") },
        confirmButton = { TextButton(onClick = { addAll = false; vm.importAllContacts() }) { Text("Add all") } },
        dismissButton = { TextButton(onClick = { addAll = false }) { Text("Cancel") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonEditor(initial: Person, vm: MainViewModel, entity: PersonEntity?, onDismiss: () -> Unit) {
    val cats by vm.categories.collectAsStateWithLifecycle()
    var p by remember { mutableStateOf(initial) }
    var numbers by remember { mutableStateOf(initial.numbers.joinToString("\n")) }
    val parsed = numbers.split('\n', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(if (initial.id == 0L) "Add person" else "Edit person") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(p.name, { p = p.copy(name = it) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(numbers, { numbers = it }, label = { Text("Numbers or sender IDs (one per line)") }, minLines = 2)
                Text("Group", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (GROUPS + p.group).distinct().forEach { g -> FilterChip(p.group == g, { p = p.copy(group = g) }, { Text(g) }) }
                }
                OutlinedTextField(p.group, { p = p.copy(group = it.take(20)) }, label = { Text("Or type your own group") }, singleLine = true)
                Text("File their messages in", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(p.categoryId == null, { p = p.copy(categoryId = null) }, { Text("Automatic") })
                    cats.filter { !it.isLogged }.forEach { c -> FilterChip(p.categoryId == c.id, { p = p.copy(categoryId = c.id) }, { Text(c.name) }) }
                }
                Text("Notifications", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NotifyMode.entries.forEach { n -> FilterChip(p.notify == n, { p = p.copy(notify = n) }, { Text(n.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
                }
                ToggleRow("Lock with PIN", if (vm.pinSet) "Their name and messages are masked until you unlock" else "Set a PIN in Settings first", p.locked, enabled = vm.pinSet || p.locked) { p = p.copy(locked = it) }
                OutlinedTextField(p.note, { p = p.copy(note = it.take(200)) }, label = { Text("Note (optional)") })
                if (entity != null) TextButton(onClick = { vm.deletePerson(entity); onDismiss() }) { Text("Delete person", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = p.name.isNotBlank() && parsed.isNotEmpty(), onClick = { vm.savePerson(p.copy(numbers = parsed)); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ContactPicker(vm: MainViewModel, onDismiss: () -> Unit) {
    val all by vm.deviceContacts.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<DeviceContact>() }
    LaunchedEffect(Unit) { vm.reloadContacts() }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Import contacts") },
        text = {
            Column {
                OutlinedTextField(filter, { filter = it }, label = { Text("Filter") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val list = all.filter { filter.isBlank() || it.name.contains(filter, true) || it.number.contains(filter) }
                if (list.isNotEmpty()) TextButton(onClick = { val every = list.all { it in picked }; if (every) picked.removeAll(list.toSet()) else list.filter { it !in picked }.forEach { picked.add(it) } }) {
                    Text(if (list.all { it in picked }) "Clear all shown" else "Select all shown (${list.size})")
                }
                when {
                    list.isEmpty() -> Text("No contacts found.", modifier = Modifier.padding(16.dp))
                    else -> LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(list.take(300)) { c ->
                            Row(Modifier.fillMaxWidth().clickable { if (c in picked) picked.remove(c) else picked.add(c) }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(c in picked, { if (it) picked.add(c) else picked.remove(c) })
                                Column { Text(c.name.ifBlank { c.number }); Text(c.number, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = picked.isNotEmpty(), onClick = { vm.importPeople(picked.toList()); onDismiss() }) { Text("Add ${picked.size}") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
