package app.smsorganizer.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.sms.DefaultSmsRole
import app.smsorganizer.ui.theme.OrganizerTheme

class MainActivity : ComponentActivity() {
    private val vm by viewModels<MainViewModel>()

    // Registered as properties so they exist before the activity is STARTED.
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.refreshAccess() }
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refreshAccess() }
    private val modelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importModel(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val actions = Actions(
            requestRole = { DefaultSmsRole.requestIntent(this)?.let { roleLauncher.launch(it) } },
            requestPermissions = { permLauncher.launch(it) },
            pickModel = { modelPicker.launch(arrayOf("*/*")) },
        )
        setContent {
            val s by vm.settings.collectAsStateWithLifecycle()
            val activity = LocalContext.current as Activity
            LaunchedEffect(s.secureWindow) {
                if (s.secureWindow) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            OrganizerTheme(s) { AppRoot(vm, actions) }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    // A notification tap brings us here with the message to open.
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent) }

    private fun handleIntent(i: Intent?) {
        val id = i?.getLongExtra(EXTRA_MESSAGE_ID, -1L) ?: -1L
        if (id > 0) { vm.openMessageById(id); i?.removeExtra(EXTRA_MESSAGE_ID) }
    }

    companion object { const val EXTRA_MESSAGE_ID = "message_id" }

    override fun onResume() { super.onResume(); vm.refreshAccess() }
    override fun onStop() { super.onStop(); vm.onBackgrounded() }
}
