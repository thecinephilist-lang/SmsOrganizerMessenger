package app.smsorganizer.sms

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Handles sms:/smsto: intents (required by the default-SMS role) with a minimal compose screen. */
class ComposeSmsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        val toInit = uri?.schemeSpecificPart?.substringBefore('?').orEmpty()
        val bodyInit = uri?.getQueryParameter("body") ?: intent?.getStringExtra("sms_body").orEmpty()
        setContent {
            MaterialTheme {
                var to by remember { mutableStateOf(toInit) }
                var body by remember { mutableStateOf(bodyInit) }
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("New message", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(to, { to = it }, label = { Text("To") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(body, { body = it }, label = { Text("Message") }, modifier = Modifier.fillMaxWidth().weight(1f, false))
                    Button(enabled = to.isNotBlank() && body.isNotBlank(), onClick = {
                        if (SmsSender.send(this@ComposeSmsActivity, to.trim(), body)) finish()
                        else Toast.makeText(this@ComposeSmsActivity, "Couldn't send. Is this the default SMS app?", Toast.LENGTH_LONG).show()
                    }) { Text("Send") }
                }
            }
        }
    }
}
