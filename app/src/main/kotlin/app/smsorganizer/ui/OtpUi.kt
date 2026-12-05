package app.smsorganizer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.data.MessageEntity

/** Groups a code for easy reading: 123456 -> 123 456. */
private fun pretty(code: String) = if (code.length in 6..8) code.chunked(code.length / 2).joinToString(" ") else code

/** The special OTP popup: the code, big, with one-tap copy. Appears when a code arrives and when you tap a message in the OTPs list. */
@Composable
fun OtpPopup(vm: MainViewModel, m: MessageEntity, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val names by vm.contactNames.collectAsStateWithLifecycle()
    val code = m.otp
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verification code") },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(names[m.senderCore] ?: m.sender, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (code != null) {
                    Text(pretty(code), fontSize = 40.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                } else {
                    Text("No code found in this message.", style = MaterialTheme.typography.bodyMedium)
                }
                Text(m.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(formatTime(m.timestamp, s.use24Hour), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            if (code != null) Button(onClick = { copySensitive(ctx, code, s.clipboardClearSec); vm.note.value = "Code copied."; onDismiss() }) {
                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Copy code")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.openThread(m); onDismiss() }) { Text("Open chat") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

/** The latest codes in one place. */
@Composable
fun OtpListDialog(vm: MainViewModel, list: List<MessageEntity>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val names by vm.contactNames.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recent codes") },
        text = {
            if (list.isEmpty()) Text("No codes yet.")
            else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(list, key = { it.id }) { m ->
                    val masked = vm.isMasked(m)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (masked) "Locked" else pretty(m.otp.orEmpty()), fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text("${names[m.senderCore] ?: m.sender} · ${formatTime(m.timestamp, s.use24Hour)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!masked) m.otp?.let { code -> FilledTonalButton(onClick = { copySensitive(ctx, code, s.clipboardClearSec); vm.note.value = "Code copied." }) { Text("Copy") } }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
