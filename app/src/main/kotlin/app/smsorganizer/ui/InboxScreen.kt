package app.smsorganizer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.data.Look
import app.smsorganizer.data.MessageEntity
import app.smsorganizer.domain.Section
import app.smsorganizer.domain.SwipeAction
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun InboxScreen(vm: MainViewModel, actions: Actions) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val perf by vm.perf.collectAsStateWithLifecycle()
    val tabs by vm.tabKeys.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val newCount by vm.newCount.collectAsStateWithLifecycle()
    val pendingCount by vm.pendingCount.collectAsStateWithLifecycle()
    val note by vm.note.collectAsStateWithLifecycle()
    val cats by vm.catMap.collectAsStateWithLifecycle()
    val names by vm.contactNames.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val selecting by vm.selecting.collectAsStateWithLifecycle()
    val picked by vm.selectedIds.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val ios = s.look == Look.IOS
    val sel = if (selected in tabs) selected else TabKey.New
    var pinFor by remember { mutableStateOf<MessageEntity?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<List<Long>?>(null) }

    BackHandler(enabled = selecting) { vm.clearSelection() }
    // A status line disappears by itself after a few seconds.
    LaunchedEffect(note) { if (note != null) { delay(5_000); if (vm.note.value == note) vm.note.value = null } }

    fun label(k: TabKey) = when (k) {
        TabKey.New -> if (newCount > 0) "New $newCount" else "New"
        TabKey.Pending -> if (pendingCount > 0) "Pending $pendingCount" else "Pending"
        else -> k.label()
    }
    val gate = when (sel) { TabKey.Junk, TabKey.Archive, TabKey.Trash -> Section.JUNK_LOG; TabKey.Pending -> Section.PENDING; else -> null }
    val inTrash = sel == TabKey.Trash
    val inArchive = sel == TabKey.Archive
    val previewLines = if (s.previewLines > 0) s.previewLines else perf.previewLines

    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            // ---- selection bar: select all + the actions for the picked messages ----
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.clearSelection() }) { Icon(Icons.Outlined.Close, "Cancel") }
                Text("${picked.size} selected", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.selectAll() }) { Icon(Icons.Outlined.SelectAll, "Select all") }
                if (inTrash || inArchive) IconButton(onClick = { vm.bulkRestore() }) { Icon(Icons.Outlined.Restore, "Restore") }
                else {
                    IconButton(onClick = { vm.bulkMarkRead(true) }) { Icon(Icons.Outlined.MarkEmailRead, "Mark read") }
                    IconButton(onClick = { vm.bulkMarkRead(false) }) { Icon(Icons.Outlined.MarkEmailUnread, "Mark unread") }
                    IconButton(onClick = { vm.bulkPin() }) { Icon(Icons.Outlined.PushPin, "Pin / unpin") }
                }
                if (inTrash) IconButton(onClick = { if (s.confirmDelete) confirmDelete = picked.toList() else { vm.deleteForever(picked.toList()); vm.clearSelection() } }) { Icon(Icons.Outlined.DeleteForever, "Delete for good") }
                else IconButton(onClick = { vm.bulkTrash() }) { Icon(Icons.Outlined.Delete, "Delete (to Trash)") }
                Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Outlined.MoreVert, "More") }
                    DropdownMenu(more, { more = false }) {
                        DropdownMenuItem(text = { Text("Move to a list…") }, onClick = { more = false; showMove = true })
                        DropdownMenuItem(text = { Text("Add to OTPs") }, onClick = { more = false; vm.bulkToOtp() })
                        DropdownMenuItem(text = { Text("Send to Junk") }, onClick = { more = false; vm.bulkToJunk() })
                        if (!inArchive && !inTrash) DropdownMenuItem(text = { Text("Archive") }, onClick = { more = false; vm.bulkArchive() })
                        DropdownMenuItem(text = { Text("Add senders to People") }, onClick = { more = false; vm.bulkAddPeople() })
                        DropdownMenuItem(text = { Text("Approve senders") }, onClick = { more = false; vm.bulkApproveSenders() })
                        if (inArchive || inTrash) DropdownMenuItem(text = { Text("Mark read") }, onClick = { more = false; vm.bulkMarkRead(true) })
                        if (inArchive) DropdownMenuItem(text = { Text("Delete for good") }, onClick = { more = false; confirmDelete = picked.toList() })
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (ios) "Messages" else "Inbox", fontSize = if (ios) 28.sp else 22.sp, fontWeight = if (ios) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.showOtpList() }) { Icon(Icons.Outlined.Key, "Recent codes") }
                IconButton(onClick = { vm.enterSelectMode() }) { Icon(Icons.Outlined.SelectAll, "Select") }
                IconButton(onClick = { vm.composeOpen.value = true }) { Icon(Icons.Outlined.Edit, "New message") }
            }
        }

        if (!access.hasSmsAccess) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), shape = RoundedCornerShape(12.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("This app isn't your default SMS app, so it can't receive or send messages.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    TextButton(onClick = actions.requestRole) { Text("Fix") }
                }
            }
        }

        TextField(
            value = query, onValueChange = { vm.query.value = it }, singleLine = true,
            placeholder = { Text("Search on this device") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            shape = RoundedCornerShape(if (ios) 10.dp else 28.dp),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(tabs) { t ->
                    val on = t == sel
                    val shape = RoundedCornerShape(if (ios) 16.dp else 20.dp)
                    // Tap = open the tab. Long-press = open it and select everything in it.
                    Surface(shape = shape, color = if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        border = if (on) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.clip(shape).combinedClickable(onClick = { vm.select(t) }, onLongClick = { vm.selectAllIn(t) })) {
                        Text(label(t), maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            IconButton(onClick = { showAdd = true }) { Icon(Icons.Outlined.Add, "Add list") }
        }

        val body: @Composable () -> Unit = {
            Column(Modifier.fillMaxSize()) {
                if (s.pipeline.aiEnabled && perf.keywordAiOnArrival) {
                    val n = messages.count { it.suggestedCategoryId != null && !vm.isMasked(it) }
                    if (n > 0) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("AI has $n suggestion${if (n == 1) "" else "s"}. Tap a chip to accept.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val hint = when (sel) {
                    TabKey.New -> "All unread messages. Long-press a tab to select everything in it."
                    TabKey.Junk -> "Junk: handled automatically. Swipe or select to rescue or delete."
                    TabKey.Archive -> "Archived messages. Swipe right to restore."
                    TabKey.Trash -> if (s.trashDays > 0) "Trash is emptied after ${s.trashDays} days. Swipe right to restore." else "Trash is kept until you empty it. Swipe right to restore."
                    TabKey.Pending -> "Strict Sender Control is on. Unknown senders wait here until you approve them."
                    else -> null
                }
                (note ?: hint)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                if (inTrash && messages.isNotEmpty()) TextButton(onClick = { vm.emptyTrash() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Empty Trash") }
                if (messages.isEmpty()) {
                    Text(if (query.isBlank()) "Nothing here." else "No matches.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
                } else {
                    LazyColumn(Modifier.weight(1f)) {
                        items(messages, key = { it.id }) { m ->
                            val masked = m.locked && vm.pinSet && !unlocked
                            // Swipe actions: Archive / Trash tabs have fixed restore/delete swipes; everywhere else they come from Settings.
                            val right = when { inTrash || inArchive -> null; else -> s.swipeRight }
                            val left = when { inTrash || inArchive -> null; else -> s.swipeLeft }
                            val swipeOn = !masked && !selecting
                            SwipeRow(
                                enabledRight = swipeOn && (inTrash || inArchive || right != SwipeAction.NONE),
                                enabledLeft = swipeOn && (inTrash || inArchive || left != SwipeAction.NONE),
                                rightIcon = if (inTrash || inArchive) Icons.Outlined.Restore else swipeIcon(s.swipeRight),
                                leftIcon = when { inTrash -> Icons.Outlined.DeleteForever; inArchive -> Icons.Outlined.Delete; else -> swipeIcon(s.swipeLeft) },
                                onRight = { if (inTrash || inArchive) vm.restore(m) else vm.swipe(s.swipeRight, m, s.swipeRightList) },
                                onLeft = {
                                    when {
                                        inTrash -> if (s.confirmDelete) confirmDelete = listOf(m.id) else vm.deleteForever(listOf(m.id))
                                        inArchive -> vm.trash(m)
                                        else -> vm.swipe(s.swipeLeft, m, s.swipeLeftList)
                                    }
                                },
                            ) {
                                MessageRow(
                                    m, cats[m.categoryId], sel, masked,
                                    title = if (s.showContactNames && perf.contactNames) names[m.senderCore] ?: m.sender else m.sender,
                                    suggestedName = m.suggestedCategoryId?.let { cats[it]?.name },
                                    previewLines = previewLines, compact = s.compactRows, use24h = s.use24Hour,
                                    selected = m.id in picked, selecting = selecting,
                                    onOpen = { if (selecting) vm.toggleSelect(m.id) else if (masked) pinFor = m else vm.tap(m, sel) },
                                    onLongPress = { if (masked) pinFor = m else if (selecting) vm.toggleSelect(m.id) else vm.startSelection(m.id) },
                                    onCopy = { copySensitive(ctx, it, s.clipboardClearSec); vm.note.value = if (s.clipboardClearSec > 0) "Code copied. It clears from the clipboard in ${s.clipboardClearSec} seconds." else "Code copied." },
                                    onAllow = { vm.approve(m) }, onAcceptSuggestion = { vm.acceptSuggestion(m) },
                                )
                            }
                            if (ios) HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
        if (gate != null) PinGate(vm, gate, body) else body()
    }

    pinFor?.let { PinDialog(vm, onDismiss = { pinFor = null }, onOk = { pinFor = null }) }
    if (showAdd) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { showAdd = false }, title = { Text("New list") },
            text = { Column { OutlinedTextField(name, { name = it }, label = { Text("List name") }, singleLine = true); Text("Fine-tune its behavior and keywords under Sorting.", style = MaterialTheme.typography.bodySmall) } },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.quickAddList(name); showAdd = false }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } })
    }
    if (showMove) MoveDialog(vm, defaultOnlyThis = !s.moveWholeSender) { showMove = false }
    confirmDelete?.let { ids ->
        AlertDialog(onDismissRequest = { confirmDelete = null }, title = { Text("Delete for good?") },
            text = { Text("${ids.size} message${if (ids.size == 1) "" else "s"} will be erased from this app and, when this is your default SMS app, from the phone. This can't be undone.") },
            confirmButton = { TextButton(onClick = { vm.deleteForever(ids); vm.clearSelection(); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } })
    }
}

private fun swipeIcon(a: SwipeAction): ImageVector = when (a) {
    SwipeAction.ARCHIVE -> Icons.Outlined.Archive
    SwipeAction.DELETE -> Icons.Outlined.Delete
    SwipeAction.TOGGLE_READ -> Icons.Outlined.MarkEmailRead
    SwipeAction.PIN -> Icons.Outlined.PushPin
    SwipeAction.JUNK -> Icons.Outlined.Block
    SwipeAction.OTP -> Icons.Outlined.Key
    SwipeAction.MOVE_TO_LIST -> Icons.Outlined.Folder
    SwipeAction.NONE -> Icons.Outlined.Close
}

/** A row you can swipe either way. The row always springs back; the action itself changes the data. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeRow(
    enabledRight: Boolean, enabledLeft: Boolean, rightIcon: ImageVector, leftIcon: ImageVector,
    onRight: () -> Unit, onLeft: () -> Unit, content: @Composable () -> Unit,
) {
    val right by rememberUpdatedState(onRight)
    val left by rememberUpdatedState(onLeft)
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) { SwipeToDismissBoxValue.StartToEnd -> right(); SwipeToDismissBoxValue.EndToStart -> left(); else -> {} }
        false
    })
    SwipeToDismissBox(
        state = state, enableDismissFromStartToEnd = enabledRight, enableDismissFromEndToStart = enabledLeft,
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val active = state.dismissDirection != SwipeToDismissBoxValue.Settled
            Box(Modifier.fillMaxSize().background(if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).padding(horizontal = 20.dp),
                contentAlignment = if (toRight) Alignment.CenterStart else Alignment.CenterEnd) {
                if (active) Icon(if (toRight) rightIcon else leftIcon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        },
        content = { Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() } },
    )
}

/** Move the picked messages to a list. By default everything from the same sender moves along with them. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MoveDialog(vm: MainViewModel, defaultOnlyThis: Boolean, onDismiss: () -> Unit) {
    val cats by vm.categories.collectAsStateWithLifecycle()
    var only by remember { mutableStateOf(defaultOnlyThis) }
    var always by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Move to") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cats.forEach { c -> AssistChip(onClick = { vm.bulkMoveTo(c.id, only, always); onDismiss() }, label = { Text(c.name) }) }
                }
                ToggleRow("Only these messages", "Off: everything from the same sender moves too", only) { only = it }
                ToggleRow("Always for these senders", "Creates a rule you can edit under Sorting", always) { always = it }
            }
        },
    )
}
