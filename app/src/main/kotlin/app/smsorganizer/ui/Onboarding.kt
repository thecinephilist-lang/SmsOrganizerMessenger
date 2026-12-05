package app.smsorganizer.ui

import android.Manifest
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.BuildConfig

/**
 * Prominent, plain-language explanation shown BEFORE any permission or role prompt.
 * The role is requested only when the user taps the button.
 */
@Composable
fun Onboarding(vm: MainViewModel, actions: Actions) {
    val access by vm.access.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Your messages, sorted on your phone", style = MaterialTheme.typography.headlineSmall)
        Text("To read and receive texts, this app needs to be your default SMS app. Everything is processed on this device. There is no internet permission, no account, and no analytics.", style = MaterialTheme.typography.bodyMedium)
        SectionCard("What we use SMS access for") {
            Text("• Sorting messages into Finance, OTPs, Bills, Personal and Junk\n• Copying one-time codes with a tap\n• Filtering unknown senders if you turn on Strict Sender Control\n• Nothing else. Messages are never uploaded or shared.", style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = actions.requestRole, enabled = !access.isDefault, modifier = Modifier.fillMaxWidth()) {
            Text(if (access.isDefault) "Default SMS app: done" else "Set as default SMS app")
        }
        if (BuildConfig.READ_ONLY_MODE) {
            OutlinedButton(onClick = { actions.requestPermissions(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) }, enabled = !access.smsRead, modifier = Modifier.fillMaxWidth()) {
                Text("Read-only mode (no default role)")
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            OutlinedButton(onClick = { actions.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }, enabled = !access.notifications, modifier = Modifier.fillMaxWidth()) {
                Text(if (access.notifications) "Notifications: allowed" else "Allow notifications (optional)")
            }
        }
        OutlinedButton(onClick = { actions.requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS)) }, enabled = !access.contacts, modifier = Modifier.fillMaxWidth()) {
            Text(if (access.contacts) "Contacts: allowed" else "Treat saved contacts as approved (optional)")
        }
        Button(onClick = { vm.update { copy(onboarded = true) } }, enabled = access.hasSmsAccess, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
        if (!access.hasSmsAccess) Text("Without SMS access the app can't show or sort your messages. You can change this any time in Android settings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
