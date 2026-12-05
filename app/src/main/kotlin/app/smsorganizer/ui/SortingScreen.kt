package app.smsorganizer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.data.Look
import app.smsorganizer.data.RuleEntity
import app.smsorganizer.data.toDomain
import app.smsorganizer.domain.*

@Composable
fun SortingScreen(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    var page by remember { mutableStateOf("lists") }
    Column(Modifier.fillMaxSize()) {
        Text("Sorting", fontSize = if (s.look == Look.IOS) 28.sp else 22.sp, fontWeight = if (s.look == Look.IOS) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(16.dp, 8.dp))
        Box(Modifier.padding(horizontal = 16.dp)) { Seg(listOf("lists" to "Lists", "rules" to "Rules"), page) { page = it } }
        if (page == "lists") ListsPage(vm) else RulesPage(vm)
    }
}

// ============================ Lists ============================
@Composable
private fun ListsPage(vm: MainViewModel) {
    val cats by vm.categories.collectAsStateWithLifecycle()
    val pinSet = vm.pinSet
    var editing by remember { mutableStateOf<Category?>(null) }
    var deleting by remember { mutableStateOf<Category?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)) {
            item { Text("Your lists. Add, rename, reorder or delete any of them, including the defaults.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(cats, key = { it.id }) { c ->
                val idx = cats.indexOf(c)
                SectionCard {
                    Row(Modifier.clickable { editing = c }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(iconFor(c.iconKey), null, tint = colorFor(c.colorIdx))
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(c.name + if (c.locked) "  🔒" else "")
                            Text(describe(c), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(enabled = idx > 0, onClick = { vm.moveCategory(c.id, -1) }) { Icon(Icons.Outlined.KeyboardArrowUp, "Move up") }
                        IconButton(enabled = idx < cats.lastIndex, onClick = { vm.moveCategory(c.id, 1) }) { Icon(Icons.Outlined.KeyboardArrowDown, "Move down") }
                        IconButton(onClick = { deleting = c }) { Icon(Icons.Outlined.Delete, "Delete list") }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.restoreDefaultCategories() }) { Text("Restore default lists") }
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { editing = Category("", "") }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("New list") }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }
    editing?.let { CategoryEditor(it, pinSet, vm) { editing = null } }
    deleting?.let { c -> DeleteListDialog(c, vm) { deleting = null } }
}

private fun describe(c: Category): String = buildList {
    if (CatAction.ARCHIVE in c.actions) add("archive") else if (CatAction.LOG in c.actions) add("Junk log")
    if (CatAction.MARK_READ in c.actions) add("mark read"); if (CatAction.SILENCE in c.actions) add("silent")
    if (!c.showInNew) add("not in New"); if (c.exemptStrict) add("passes Strict")
}.joinToString(" · ").ifEmpty { "normal tab" }

@Composable
private fun DeleteListDialog(c: Category, vm: MainViewModel, onDismiss: () -> Unit) {
    var count by remember { mutableIntStateOf(-1) }
    LaunchedEffect(c.id) { count = vm.messageCount(c.id) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Delete \"${c.name}\"?") },
        text = { Text("${if (count >= 0) "$count message(s)" else "Its messages"} will move to Personal. Rules that file into this list are removed. Messages themselves are never deleted.") },
        confirmButton = { TextButton(onClick = { vm.deleteCategory(c.id); onDismiss() }) { Text("Delete list") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryEditor(initial: Category, pinSet: Boolean, vm: MainViewModel, onDismiss: () -> Unit) {
    var c by remember { mutableStateOf(initial) }
    var keywords by remember { mutableStateOf("") }
    val isNew = initial.id.isBlank()
    fun toggle(a: CatAction, on: Boolean) { c = c.copy(actions = if (on) c.actions + a else c.actions - a) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(if (isNew) "New list" else "Edit list") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(c.name, { c = c.copy(name = it.take(24)) }, label = { Text("Name") }, singleLine = true)
                Text("Icon", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ListIcons.forEach { (k, v) -> FilterChip(c.iconKey == k, { c = c.copy(iconKey = k) }, { Icon(v, k, Modifier.size(18.dp)) }) }
                }
                Text("Color (Persian range)", style = MaterialTheme.typography.labelLarge)
                Swatches(c.colorIdx) { c = c.copy(colorIdx = it) }
                if (isNew) OutlinedTextField(keywords, { keywords = it }, label = { Text("Quick keywords, comma separated (optional)") }, supportingText = { Text("Creates one editable rule") })
                HorizontalDivider()
                ToggleRow("Send to Junk log", "Hidden from main tabs, always inspectable", CatAction.LOG in c.actions) { toggle(CatAction.LOG, it) }
                ToggleRow("Archive instead", "Same log, lower prominence", CatAction.ARCHIVE in c.actions) { toggle(CatAction.ARCHIVE, it) }
                ToggleRow("Mark as read", null, CatAction.MARK_READ in c.actions) { toggle(CatAction.MARK_READ, it) }
                ToggleRow("Silence notifications", null, CatAction.SILENCE in c.actions) { toggle(CatAction.SILENCE, it) }
                ToggleRow("Show unseen in the New tab", null, c.showInNew) { c = c.copy(showInNew = it) }
                ToggleRow("Pass Strict Sender Control", "Unknown senders still reach the main inbox", c.exemptStrict) { c = c.copy(exemptStrict = it) }
                ToggleRow("Lock with PIN", if (pinSet) "Messages are masked until you unlock" else "Set a PIN in Settings first", c.locked, enabled = pinSet || c.locked) { c = c.copy(locked = it) }
            }
        },
        confirmButton = { TextButton(enabled = c.name.isNotBlank(), onClick = { vm.saveCategory(c, keywords.split(',')); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ============================ Rules ============================
@Composable
private fun RulesPage(vm: MainViewModel) {
    val rules by vm.rules.collectAsStateWithLifecycle()
    val cats by vm.catMap.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Rule?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)) {
            item { Text("Highest priority wins. Yours start at 50; built-ins use 60 to 100, so raise yours to override them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(rules, key = { it.id }) { r ->
                SectionCard {
                    Row(Modifier.clickable { editing = r.toDomain() }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name + if (r.builtIn) " (built-in)" else "")
                            Text(summary(r, cats), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(r.enabled, { vm.toggleRule(r, it) })
                        IconButton(onClick = { vm.deleteRule(r) }) { Icon(Icons.Outlined.Delete, "Delete rule") }
                    }
                }
            }
            item { OutlinedButton(onClick = { vm.restoreDefaultRules() }) { Text("Restore default rules") } }
        }
        ExtendedFloatingActionButton(onClick = { editing = Rule(name = "", field = MatchField.BODY, type = MatchType.KEYWORDS, pattern = "") },
            icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("New rule") }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }
    editing?.let { RuleEditor(it, vm) { editing = null } }
}

private fun summary(r: RuleEntity, cats: Map<String, Category>): String {
    val action = buildList {
        r.categoryId?.let { add("→ ${cats[it]?.name ?: "(deleted list)"}") }
        if (r.forceKeep) add("never junk"); if (r.allowSender) add("allow sender")
    }.joinToString(" · ").ifEmpty { "no action" }
    return "${r.field.lowercase()} ${r.type.lowercase().replace('_', ' ')} \"${r.pattern}\" · $action · p${r.priority}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditor(initial: Rule, vm: MainViewModel, onDismiss: () -> Unit) {
    val cats by vm.categories.collectAsStateWithLifecycle()
    var r by remember { mutableStateOf(initial) }
    var sample by remember { mutableStateOf("") }
    val regexError = if (r.type == MatchType.REGEX && r.pattern.isNotEmpty()) RuleEngine.validateRegex(r.pattern) else null
    val canSave = r.name.isNotBlank() && r.pattern.isNotBlank() && regexError == null
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(if (initial.id == 0L) "New rule" else "Edit rule") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(r.name, { r = r.copy(name = it) }, label = { Text("Name") }, singleLine = true)
                Text("Match on", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { MatchField.entries.forEach { f -> FilterChip(r.field == f, { r = r.copy(field = f) }, { Text(if (f == MatchField.SENDER) "Sender" else "Message") }) } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { MatchType.entries.forEach { t -> FilterChip(r.type == t, { r = r.copy(type = t) }, { Text(t.name.lowercase().replace('_', ' ')) }) } }
                OutlinedTextField(r.pattern, { r = r.copy(pattern = it) }, label = { Text(if (r.type == MatchType.KEYWORDS) "Keywords, separated by commas" else "Keyword, sender ID or regex") }, singleLine = r.type != MatchType.KEYWORDS, isError = regexError != null, supportingText = { regexError?.let { Text(it) } })
                OutlinedTextField(sample, { sample = it }, label = { Text("Test text (optional)") }, singleLine = true,
                    supportingText = { if (sample.isNotEmpty() && canSave) Text(if (RuleEngine(emptyList()).matches(r, sample, sample)) "Matches" else "Doesn't match") })
                Text("Put matches in", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(r.categoryId == null, { r = r.copy(categoryId = null) }, { Text("No change") })
                    cats.forEach { c -> FilterChip(r.categoryId == c.id, { r = r.copy(categoryId = c.id) }, { Text(c.name) }) }
                }
                OutlinedTextField(r.priority.toString(), { r = r.copy(priority = it.filter(Char::isDigit).take(4).toIntOrNull() ?: 0) }, label = { Text("Priority (higher wins)") }, singleLine = true)
                ToggleRow("Never treat as junk", "Priority override", r.forceKeep) { r = r.copy(forceKeep = it) }
                ToggleRow("Allow sender", "Counts as approved in Strict Sender Control", r.allowSender) { r = r.copy(allowSender = it) }
            }
        },
        confirmButton = { TextButton(enabled = canSave, onClick = { vm.saveRule(r); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
