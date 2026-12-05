package app.smsorganizer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.smsorganizer.BuildConfig
import app.smsorganizer.data.Look
import app.smsorganizer.data.ProposalEntity
import app.smsorganizer.domain.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

private val PRESETS = listOf(
    Triple("gemini", "Gemini (free tier)", "https://generativelanguage.googleapis.com/v1beta/openai"),
    Triple("groq", "Groq (free tier)", "https://api.groq.com/openai/v1"),
    Triple("openrouter", "OpenRouter (:free models)", "https://openrouter.ai/api/v1"),
    Triple("local", "Local server", "http://127.0.0.1:11434/v1"),
    Triple("custom", "Custom", ""),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiScreen(vm: MainViewModel, actions: Actions) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val proposals by vm.proposals.collectAsStateWithLifecycle()
    val catMap by vm.catMap.collectAsStateWithLifecycle()
    val busy by vm.aiBusy.collectAsStateWithLifecycle()
    val msg by vm.aiMessage.collectAsStateWithLifecycle()
    val log by vm.aiLog.collectAsStateWithLifecycle()
    val queue by vm.aiQueue.collectAsStateWithLifecycle()
    val pm by vm.proposalMessages.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val prof = Perf.profile(s.perfMode)
    val veryLite = s.perfMode == PerfMode.VERY_LITE
    val p = s.pipeline
    val modelReady = s.aiModelPath.isNotEmpty()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp)) {
        item {
            Text("AI manager", fontSize = if (s.look == Look.IOS) 28.sp else 22.sp, fontWeight = if (s.look == Look.IOS) FontWeight.Bold else FontWeight.Normal)
            Text("It can only suggest one of four things: move a message to one of your lists, propose a new list, propose a rule, or approve a sender. It can't send, reply, forward or delete.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))

            PerfModeCard(vm)

            SectionCard("Run") {
                Text("Engine: " + when { !prof.modelAllowed -> "built-in offline keywords (this mode never loads a model)"; s.aiProvider == "ondevice" -> "on-device model"; s.aiProvider == "remote" -> "API"; else -> "built-in offline keywords" }, style = MaterialTheme.typography.bodyMedium)
                Text(when {
                    veryLite -> "AI is off in Very lite mode. Nothing runs in the background."
                    queue == 0 -> "Sleeping: nothing left to sort. It wakes only when a new, unsorted number writes to you."
                    else -> "$queue message(s) waiting. " + if (s.aiIdleOnly) "They are reviewed while the phone is idle." else "They are reviewed in the background."
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                ToggleRow("Only while the phone is idle", "Keeps the phone fast while you use it", s.aiIdleOnly, enabled = !veryLite) { vm.setAiSchedule(it, s.aiChargingOnly) }
                ToggleRow("Only while charging", null, s.aiChargingOnly, enabled = !veryLite) { vm.setAiSchedule(s.aiIdleOnly, it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Button(onClick = { vm.runAiReview() }, enabled = !busy) { Text(if (veryLite) "Scan with keywords now" else "Run review now") }
                    OutlinedButton(onClick = { vm.testAi() }, enabled = !busy && s.aiProvider != "bundled" && prof.modelAllowed) { Text("Test engine") }
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                Text("The AI only looks at messages that are still unsorted and come from a number it has never seen. Anything you already sorted, or a rule or person matches, goes to its place without the AI.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }

            SectionCard("Proposals (${proposals.size})") {
                if (proposals.isEmpty()) Text("Nothing waiting for approval.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else OutlinedButton(onClick = { vm.approveAllProposals() }) { Text("Approve all") }
                ToggleRow("Reject sends the message to Junk", "Off: reject only clears the proposal", s.rejectToJunk) { on -> vm.update { copy(rejectToJunk = on) } }
            }
        }
        items(proposals, key = { it.id }) { pr ->
            val m = pr.messageId?.let { pm[it] }
            var menu by remember { mutableStateOf(false) }
            SectionCard {
                Text(describe(pr, catMap), style = MaterialTheme.typography.bodyMedium)
                if (m != null) Text(if (vm.isMasked(m)) "Locked message" else "\u201C${m.body.take(160)}\u201D", style = MaterialTheme.typography.bodySmall, maxLines = 3, modifier = Modifier.padding(top = 4.dp))
                Text("${(pr.confidence * 100).roundToInt()}% · ${pr.provider}" + if (pr.reason.isNotBlank()) " · ${pr.reason}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Approve files it where the AI said. "Move to" lets you pick any other list. Reject clears it (and files the message in Junk).
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Button(onClick = { vm.approveProposal(pr) }) { Text("Approve") }
                    if (ProposalKind.valueOf(pr.kind) != ProposalKind.ALLOW_SENDER) Box {
                        OutlinedButton(onClick = { menu = true }) { Text("Move to…") }
                        DropdownMenu(menu, { menu = false }) {
                            cats.forEach { c -> DropdownMenuItem(text = { Text(c.name) }, onClick = { menu = false; vm.approveProposal(pr, c.id) }) }
                        }
                    }
                    OutlinedButton(onClick = { vm.rejectProposal(pr) }) { Text("Reject") }
                }
            }
        }
        item {
            SectionCard("How much it may do") {
                Seg(listOf(AiMode.SUGGEST to "Suggest", AiMode.ASK to "Ask first", AiMode.AUTO to "Auto"), p.aiMode) { m -> vm.update(reclassify = true) { copy(pipeline = pipeline.copy(aiMode = m)) } }
                Text(when (p.aiMode) {
                    AiMode.SUGGEST -> "Everything waits in Proposals."
                    AiMode.ASK -> "Same as Suggest, with an Approve all button."
                    AiMode.AUTO -> "Moving a message into one of your lists is applied automatically above the confidence below. New lists, rules and approvals always wait for you."
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
                if (p.aiMode == AiMode.AUTO) {
                    Text("Auto-apply above ${(p.aiThreshold * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                    Slider(p.aiThreshold, { v -> vm.update { copy(pipeline = pipeline.copy(aiThreshold = v)) } }, valueRange = 0.7f..0.99f)
                }
                ToggleRow("Built-in keyword AI", "Offline suggestions on arrival", p.aiEnabled && "categorize" in s.aiCaps) { on ->
                    vm.update(reclassify = true) { copy(pipeline = pipeline.copy(aiEnabled = on), aiCaps = if (on) aiCaps + "categorize" else aiCaps - "categorize") }
                }
                ToggleRow("Learn from my corrections", "Stored only in the local database", "learn" in s.aiCaps) { on -> vm.update { copy(aiCaps = if (on) aiCaps + "learn" else aiCaps - "learn") } }
                OutlinedButton(onClick = { vm.clearLearning() }) { Text("Reset AI memory") }
            }

            SectionCard("Engine") {
                val opts = buildList {
                    add("bundled" to "Built-in"); add("ondevice" to "On-device model")
                    if (BuildConfig.REMOTE_AI) add("remote" to "API")
                }
                if (!prof.modelAllowed) Text("${s.perfMode.label} mode never loads a model or calls an API. Switch to Normal or Full above to use these.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 6.dp))
                Seg(opts, s.aiProvider) { v -> vm.update { copy(aiProvider = v) } }
                when (s.aiProvider) {
                    "bundled" -> Text("Keyword matching and your own corrections. Always offline, no setup.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    "ondevice" -> OnDevicePanel(vm, actions, modelReady)
                    "remote" -> RemotePanel(vm)
                }
                if (!BuildConfig.REMOTE_AI) Text("This build has no internet permission, so API providers are unavailable by design. Everything above runs on your phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }

            SectionCard("AI log (what each model was sent)") {
                if (log.isEmpty()) Text("No requests yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else OutlinedButton(onClick = { vm.clearAiLog() }) { Text("Clear log") }
            }
        }
        items(log.take(15), key = { it.id }) { l ->
            SectionCard {
                Text("${SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(l.ts))} · ${l.provider}" + if (l.remote) " · left device" else " · stayed on device", style = MaterialTheme.typography.labelMedium, color = if (l.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                Text("Sent: ${l.sent.replace('\n', ' ')}", style = MaterialTheme.typography.bodySmall, maxLines = 3)
                Text("Got: ${l.received.replace('\n', ' ')}", style = MaterialTheme.typography.bodySmall, maxLines = 3, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun describe(p: ProposalEntity, cats: Map<String, Category>): String {
    val cat = p.categoryId?.let { cats[it]?.name ?: "(deleted list)" }
    return when (ProposalKind.valueOf(p.kind)) {
        ProposalKind.SET_CATEGORY -> "Move ${p.senderCore ?: "message"} → $cat"
        ProposalKind.NEW_CATEGORY -> "New list \"${p.newName}\" for ${p.senderCore ?: "message"}"
        ProposalKind.NEW_RULE -> "Always file ${p.senderCore} in $cat"
        ProposalKind.ALLOW_SENDER -> "Approve sender ${p.senderCore}"
    }
}

@Composable
private fun OnDevicePanel(vm: MainViewModel, actions: Actions, modelReady: Boolean) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Runs a model file on this phone with Google's LiteRT-LM, the engine behind the Google AI Edge Gallery app. Edge Gallery itself doesn't expose an API to other apps, so you import the same kind of .litertlm file (for example a small Gemma model from the LiteRT Community on Hugging Face). Nothing is sent anywhere.", style = MaterialTheme.typography.bodySmall)
        Text(if (modelReady) "Model imported." else "No model imported yet. Small ones (about 0.5 to 1 GB) are plenty for sorting SMS.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = actions.pickModel) { Text(if (modelReady) "Replace model" else "Import model file") }
            if (modelReady) OutlinedButton(onClick = { vm.removeModel() }) { Text("Remove") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemotePanel(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val r = s.aiRemote
    var preset by remember(r.preset) { mutableStateOf(r.preset) }
    var url by remember(r.baseUrl) { mutableStateOf(r.baseUrl) }
    var model by remember(r.model) { mutableStateOf(r.model) }
    var key by remember { mutableStateOf("") }
    val urlError = if (url.isBlank()) null else AiEndpoints.validate(url)
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Any OpenAI-compatible chat endpoint: a free-tier cloud API, or a server on this phone or your network (Ollama, llama.cpp, the LiteRT-LM CLI server).", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PRESETS.forEach { (id, label, base) -> FilterChip(preset == id, { preset = id; if (base.isNotEmpty()) url = base }, { Text(label) }) }
        }
        OutlinedTextField(url, { url = it }, label = { Text("Base URL") }, singleLine = true, isError = urlError != null, supportingText = { urlError?.let { Text(it) } }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(model, { model = it }, label = { Text("Model name") }, singleLine = true, supportingText = { Text("Pick a free model from the provider's own list") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(key, { key = it }, label = { Text(if (r.keyEnc.isNotEmpty()) "API key (saved, type to replace)" else "API key (optional for local)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Text("Redaction before anything is sent", style = MaterialTheme.typography.labelLarge)
        Seg(listOf(RedactLevel.STRICT to "Strict: no digits", RedactLevel.LIGHT to "Light: 4+ digit runs"), s.aiRedact) { v -> vm.update { copy(aiRedact = v) } }
        Text("Always removed: links, emails, phone numbers. Never sent at all: texts from phone numbers, people you know, locked lists or people, and anything with a code.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ToggleRow("Allow network AI", "Master switch. Off means no request ever leaves this phone.", s.aiNetworkAllowed) { on -> vm.update { copy(aiNetworkAllowed = on) } }
        if (AiEndpoints.isRemote(url) && url.isNotBlank()) Text("Free tiers often let the provider keep or train on what you send. Only redacted text goes out, but read their terms first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = urlError == null && url.isNotBlank() && model.isNotBlank(), onClick = { vm.saveRemoteAi(preset, url, model, key.ifEmpty { null }); key = "" }) { Text("Save") }
        }
    }
}

/** Pick how hard the app and its AI manager may work. Starts at what the device check recommends. Used in the AI screen and in Settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerfModeCard(vm: MainViewModel) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val dev = vm.device
    var warn by remember { mutableStateOf(false) }
    SectionCard("Performance mode") {
        Text("This phone: ${dev.summary()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Recommended for it: ${dev.recommended.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PerfMode.entries.forEach { m ->
                FilterChip(selected = s.perfMode == m, onClick = { if (m == PerfMode.HEAVY && s.perfMode != PerfMode.HEAVY) warn = true else vm.setPerfMode(m) }, label = { Text(m.label) })
            }
        }
        Text(s.perfMode.blurb, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        if (s.perfMode != dev.recommended) TextButton(onClick = { vm.setPerfMode(dev.recommended) }) { Text("Use the recommended mode (${dev.recommended.label})") }
    }
    if (warn) AlertDialog(
        onDismissRequest = { warn = false }, title = { Text("Full mode may slow your phone") },
        text = { Text("Full mode reviews many messages at once and may run while you use the phone. It can make the phone slower or warmer until it finishes. When nothing is left to sort, it goes back to sleep by itself. Use it only on a fast phone.") },
        confirmButton = { TextButton(onClick = { warn = false; vm.setPerfMode(PerfMode.HEAVY) }) { Text("Use Full mode") } },
        dismissButton = { TextButton(onClick = { warn = false }) { Text("Cancel") } },
    )
}
