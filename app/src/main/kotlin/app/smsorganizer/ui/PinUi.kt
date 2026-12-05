package app.smsorganizer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.domain.Pin
import app.smsorganizer.domain.Section
import kotlinx.coroutines.launch

@Composable
fun PinEntry(vm: MainViewModel, onOk: () -> Unit, label: String = "PIN") {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun submit() = scope.launch {
        when (val r = vm.tryUnlock(pin)) {
            PinResult.Ok -> onOk()
            is PinResult.Wrong -> { err = "Wrong PIN. ${r.left} more tries before a delay."; pin = "" }
            is PinResult.Locked -> { err = "Too many attempts. Try again in ${(r.ms + 999) / 1000}s."; pin = "" }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8); err = null }, label = { Text(label) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            isError = err != null, supportingText = { err?.let { Text(it) } }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { submit() }, enabled = pin.length >= 4, modifier = Modifier.fillMaxWidth()) { Text("Unlock") }
    }
}

@Composable
fun PinDialog(vm: MainViewModel, onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Enter PIN") }, text = { PinEntry(vm, onOk) },
        confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

/** Shows [content] only when the section isn't locked, or the PIN session is unlocked. */
@Composable
fun PinGate(vm: MainViewModel, section: Section, content: @Composable () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    if (s.pinRecord != null && section.name in s.lockedSections && !unlocked) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(12.dp))
            Text("${section.label} is locked", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            PinEntry(vm, onOk = {})
        }
    } else content()
}

/** Create a PIN, or change it (re-checks the current PIN first). */
@Composable
fun SetPinDialog(vm: MainViewModel, changing: Boolean, onDismiss: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val kb = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (changing) "Change PIN" else "Set a PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (changing) OutlinedTextField(current, { current = it.filter(Char::isDigit).take(8) }, label = { Text("Current PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                OutlinedTextField(a, { a = it.filter(Char::isDigit).take(8) }, label = { Text("New PIN (4 to 8 digits)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                OutlinedTextField(b, { b = it.filter(Char::isDigit).take(8) }, label = { Text("Repeat new PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                Text("There is no recovery. If you forget the PIN, the only way back in is clearing the app's data, which erases the local message database.", style = MaterialTheme.typography.bodySmall)
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    when {
                        !Pin.isValidFormat(a) -> err = "Use 4 to 8 digits."
                        a != b -> err = "The two PINs don't match."
                        changing && vm.tryUnlock(current) != PinResult.Ok -> err = "Current PIN is wrong."
                        else -> { vm.setPin(a); onDismiss() }
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
