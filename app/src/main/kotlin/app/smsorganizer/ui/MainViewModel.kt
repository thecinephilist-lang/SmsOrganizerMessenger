package app.smsorganizer.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.smsorganizer.App
import app.smsorganizer.BuildConfig
import app.smsorganizer.ai.AiAgent
import app.smsorganizer.ai.AiReviewWorker
import app.smsorganizer.ai.DeviceCheck
import app.smsorganizer.ai.DeviceInfo
import app.smsorganizer.ai.LiteRtLmProvider
import app.smsorganizer.data.*
import app.smsorganizer.domain.*
import app.smsorganizer.sms.DefaultSmsRole
import app.smsorganizer.sms.SmsImporter
import app.smsorganizer.sms.SmsSender
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

sealed interface TabKey {
    data object New : TabKey
    data class Cat(val id: String, val name: String) : TabKey
    data object Junk : TabKey
    data object Archive : TabKey
    data object Trash : TabKey
    data object Pending : TabKey
}

fun TabKey.label() = when (this) {
    TabKey.New -> "New"; is TabKey.Cat -> name; TabKey.Junk -> "Junk"; TabKey.Archive -> "Archive"; TabKey.Trash -> "Trash"; TabKey.Pending -> "Pending"
}

/** An open conversation. [address] is what a reply is sent to. */
data class ThreadRef(val core: String, val address: String)

data class AccessState(val isDefault: Boolean = false, val smsRead: Boolean = false, val notifications: Boolean = true, val contacts: Boolean = false) {
    /** Play build requires the default-handler role; the `full` flavor may also run read-only. */
    val hasSmsAccess get() = isDefault || (BuildConfig.READ_ONLY_MODE && smsRead)
}

sealed interface PinResult {
    data object Ok : PinResult
    data class Wrong(val left: Int) : PinResult
    data class Locked(val ms: Long) : PinResult
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    private val dao = app.db.messages()
    private fun <T> Flow<T>.eager(init: T) = stateIn(viewModelScope, SharingStarted.Eagerly, init)
    private fun <T> Flow<T>.lazy(init: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), init)

    val settings = app.settings.flow.eager(AppSettings())
    /** False until the saved settings were read once. Until then the app shows a blank screen instead of flashing the first-steps page. */
    val settingsLoaded = app.settings.flow.map { true }.eager(false)
    val perf = settings.map { Perf.profile(it.perfMode) }.distinctUntilChanged().eager(Perf.profile(PerfMode.NORMAL))

    val categories = app.db.categories().observeAll().map { l -> l.map { it.toDomain() } }.eager(emptyList())
    val catMap = categories.map { l -> l.associateBy { it.id } }.eager(emptyMap())
    val rules = app.db.rules().observeAll().lazy(emptyList())
    val people = app.db.people().observeAll().lazy(emptyList())
    val proposals = app.db.proposals().observePending().lazy(emptyList())
    val aiLog = app.db.aiLog().observeRecent().lazy(emptyList())
    val newCount = dao.newCount().eager(0)
    val pendingCount = dao.pendingCount().eager(0)
    val aiQueue = dao.aiQueueCount().eager(0)

    /** The message each pending AI proposal is about, so the AI screen can show what is being decided. */
    val proposalMessages: StateFlow<Map<Long, MessageEntity>> = proposals.mapLatest { list ->
        val ids = list.mapNotNull { it.messageId }.distinct()
        if (ids.isEmpty()) emptyMap() else ids.chunked(500).flatMap { dao.getAll(it) }.associateBy { it.id }
    }.lazy(emptyMap())

    // ---------- contacts ----------
    val contactNames: StateFlow<Map<String, String>> = app.contacts.names
    val deviceContacts: StateFlow<List<DeviceContact>> = app.contacts.all
    fun searchContacts(q: String) = app.contacts.search(q)
    fun reloadContacts() = viewModelScope.launch { app.contacts.reload() }

    val tabKeys: StateFlow<List<TabKey>> = combine(settings, categories) { s, c ->
        buildList {
            add(TabKey.New)
            c.filter { !it.isLogged }.forEach { add(TabKey.Cat(it.id, it.name)) }
            add(TabKey.Junk); add(TabKey.Archive); add(TabKey.Trash)
            if (s.pipeline.strict) add(TabKey.Pending)
        }
    }.eager(listOf(TabKey.New))

    val selected = MutableStateFlow<TabKey>(TabKey.New)
    val query = MutableStateFlow("")
    val note = MutableStateFlow<String?>(null)

    // ---------- security ----------
    val unlocked = MutableStateFlow(false)
    private var relockJob: Job? = null
    val pinSet get() = settings.value.pinRecord != null

    /** Locked messages (locked list or locked person) stay masked while a PIN exists and the session isn't unlocked. */
    fun isMasked(m: MessageEntity) = m.locked && pinSet && !unlocked.value

    private fun unlock() {
        unlocked.value = true; relockJob?.cancel()
        val min = settings.value.relockMinutes
        if (min > 0) relockJob = viewModelScope.launch { delay(min * 60_000L); unlocked.value = false }
    }
    fun onBackgrounded() { if (settings.value.relockMinutes == 0) unlocked.value = false }
    fun lockNow() { unlocked.value = false }

    suspend fun tryUnlock(pin: String): PinResult {
        val s = settings.value; val rec = s.pinRecord ?: return PinResult.Ok
        val now = System.currentTimeMillis()
        if (s.pinLockUntil > now) return PinResult.Locked(s.pinLockUntil - now)
        if (withContext(Dispatchers.Default) { Pin.verify(pin, rec) }) {
            app.settings.update { copy(pinFails = 0, pinLockUntil = 0) }; unlock(); return PinResult.Ok
        }
        val f = s.pinFails + 1; val wait = Pin.lockoutMillis(f)
        app.settings.update { copy(pinFails = f, pinLockUntil = if (wait > 0) now + wait else 0) }
        return if (wait > 0) PinResult.Locked(wait) else PinResult.Wrong(5 - f)
    }
    suspend fun setPin(pin: String) {
        val rec = withContext(Dispatchers.Default) { Pin.create(pin) }
        app.settings.update { copy(pinRecord = rec, pinFails = 0, pinLockUntil = 0) }; unlock()
    }
    suspend fun removePin() { app.settings.update { copy(pinRecord = null, lockedSections = emptySet()) }; unlocked.value = false }

    // ---------- messages ----------
    private val listLimit = perf.map { limitArg(it.listLimit) }.distinctUntilChanged()

    private fun flowFor(key: TabKey, n: Int): Flow<List<MessageEntity>> = when (key) {
        TabKey.New -> dao.observeNew(n)
        is TabKey.Cat -> dao.observeCategory(key.id, n)
        TabKey.Junk -> dao.observeJunk(n)
        TabKey.Archive -> dao.observeArchive(n)
        TabKey.Trash -> dao.observeTrash(n)
        TabKey.Pending -> dao.observePending(n)
    }

    val messages: StateFlow<List<MessageEntity>> = combine(selected, listLimit) { k, n -> k to n }.flatMapLatest { (key, n) -> flowFor(key, n) }.combine(query) { list, q ->
        // Masked (locked) messages never match a search, so search can't be used to probe hidden content.
        if (q.isBlank()) list else list.filter { !isMasked(it) && (it.body.contains(q, true) || it.sender.contains(q, true) || (app.contacts.nameFor(it.sender)?.contains(q, true) == true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------- access & first run ----------
    val access = MutableStateFlow(computeAccess())
    private var importing = false

    private fun computeAccess(): AccessState {
        val c = getApplication<Application>()
        fun granted(p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        return AccessState(
            isDefault = DefaultSmsRole.isDefault(c), smsRead = granted(Manifest.permission.READ_SMS),
            notifications = android.os.Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS),
            contacts = granted(Manifest.permission.READ_CONTACTS),
        )
    }

    fun refreshAccess() {
        access.value = computeAccess()
        app.contacts.clear()
        if (perf.value.contactNames) viewModelScope.launch { app.contacts.reload() }
        if (access.value.hasSmsAccess) importHistory()
    }

    private fun importHistory() {
        if (importing) return
        importing = true
        viewModelScope.launch {
            try {
                val s = app.settings.flow.first()   // read the REAL saved flags, not the not-yet-loaded defaults
                val imp = SmsImporter(getApplication(), app.repo)
                if (!s.historyImported) {
                    val n = imp.importInbox()
                    app.settings.update { copy(historyImported = true) }
                    note.value = "Imported $n messages. Everything stays on this device."
                }
                if (!s.sentImported) { imp.importSent(); app.settings.update { copy(sentImported = true) } }
            } finally { importing = false }
        }
    }

    init {
        // First run: pick the AI/performance mode this phone can handle. After that the choice is yours.
        viewModelScope.launch {
            val s = app.settings.flow.first()
            if (!s.perfChosen) {
                val rec = DeviceCheck.read(getApplication()).recommended
                app.settings.update { copy(perfMode = rec, perfChosen = true, aiIdleOnly = Perf.profile(rec).idleByDefault) }
            }
        }
        // A code arrived while the app is open: show the special OTP popup.
        viewModelScope.launch { app.otpEvents.collect { if (settings.value.otpPopup) otpCurrent.value = it } }
    }

    // ---------- navigation: conversation, compose, OTP popup ----------
    val thread = MutableStateFlow<ThreadRef?>(null)
    val composeOpen = MutableStateFlow(false)
    val otpCurrent = MutableStateFlow<MessageEntity?>(null)
    val otpList = MutableStateFlow<List<MessageEntity>?>(null)

    fun select(k: TabKey) { selected.value = k; note.value = null; clearSelection() }

    fun openThread(m: MessageEntity) {
        if (isMasked(m)) return
        thread.value = ThreadRef(m.senderCore, m.sender)
    }
    fun openThread(core: String, address: String) { thread.value = ThreadRef(core, address) }
    fun closeThread() { thread.value = null }
    fun openMessageById(id: Long) = viewModelScope.launch { dao.get(id)?.let { if (!isMasked(it)) thread.value = ThreadRef(it.senderCore, it.sender) } }

    /** What a tap on a message row does. Rows in the OTP list show the special code popup; everything else opens the conversation. */
    fun tap(m: MessageEntity, tab: TabKey) {
        if (isMasked(m)) return
        val s = settings.value
        if (s.markReadOnOpen && !m.seen) viewModelScope.launch { app.repo.markSeen(m.id) }
        if (m.otp != null && ((tab is TabKey.Cat && tab.id == Cats.OTP) || !s.tapOpensConversation)) otpCurrent.value = m
        else if (s.tapOpensConversation) openThread(m)
    }

    fun showOtpList() = viewModelScope.launch { otpList.value = dao.recentOtps(15) }

    fun markThreadSeen(core: String) = viewModelScope.launch { app.repo.markThreadSeen(core) }
    fun observeThread(core: String): Flow<List<MessageEntity>> = dao.observeThread(core)

    fun send(to: String, body: String): Boolean {
        val ok = SmsSender.send(getApplication(), to.trim(), body.trim())
        if (!ok) note.value = "Couldn't send. Is this the default SMS app?"
        return ok
    }

    // ---------- selection & bulk actions ----------
    val selecting = MutableStateFlow(false)
    val selectedIds = MutableStateFlow<Set<Long>>(emptySet())

    fun startSelection(id: Long) { selecting.value = true; selectedIds.value = setOf(id) }
    fun toggleSelect(id: Long) {
        val n = if (id in selectedIds.value) selectedIds.value - id else selectedIds.value + id
        selectedIds.value = n; if (n.isEmpty()) selecting.value = false
    }
    fun selectAll() { selecting.value = true; selectedIds.value = messages.value.map { it.id }.toSet() }
    fun enterSelectMode() { selecting.value = true }

    /** Long-press on a tab: open it and select everything in it (the list is read straight from the database, so it works across tabs). */
    fun selectAllIn(k: TabKey) {
        if (k != selected.value) select(k)
        viewModelScope.launch {
            val ids = if (k == selected.value && query.value.isNotBlank()) messages.value.map { it.id } else flowFor(k, limitArg(perf.value.listLimit)).first().map { it.id }
            selecting.value = ids.isNotEmpty(); selectedIds.value = ids.toSet()
        }
    }
    fun clearSelection() { selecting.value = false; selectedIds.value = emptySet() }

    private fun bulk(msg: String, f: suspend (List<Long>) -> Unit) {
        val ids = selectedIds.value.toList(); if (ids.isEmpty()) return
        clearSelection()
        viewModelScope.launch { f(ids); note.value = msg.replace("#", ids.size.toString()) }
    }
    private fun selectedMessages() = messages.value.filter { it.id in selectedIds.value }

    fun bulkMarkRead(read: Boolean) = bulk(if (read) "# marked read." else "# marked unread.") { app.repo.setSeen(it, read) }
    fun bulkPin() { val pin = !selectedMessages().all { it.pinned }; bulk(if (pin) "# pinned." else "# unpinned.") { app.repo.setPinned(it, pin) } }
    fun bulkArchive() = bulk("# archived.") { app.repo.archive(it) }
    fun bulkTrash() = bulk("# moved to Trash.") { app.repo.trash(it) }
    fun bulkRestore() = bulk("# restored.") { app.repo.restore(it) }
    fun bulkDeleteForever() = bulk("# deleted for good.") { app.repo.deleteForever(it) }
    fun bulkMoveTo(listId: String, onlyThis: Boolean = false, always: Boolean = false) =
        bulk("# moved.") { app.repo.moveMessages(it, listId, wholeSender = !onlyThis && settings.value.moveWholeSender, always = always) }
    fun bulkAddPeople() {
        val msgs = selectedMessages().distinctBy { it.senderCore }; clearSelection()
        viewModelScope.launch { msgs.forEach { app.repo.addPersonFromMessage(it) }; note.value = "Added ${msgs.size} to People." }
    }
    fun bulkToOtp() = bulk("# added to OTPs.") { app.repo.moveMessages(it, Cats.OTP, wholeSender = false) }
    fun bulkToJunk() = bulk("# sent to Junk.") { ids -> app.repo.junkCategoryId()?.let { app.repo.moveMessages(ids, it, wholeSender = settings.value.moveWholeSender) } }
    fun bulkApproveSenders() {
        val msgs = selectedMessages(); clearSelection()
        viewModelScope.launch { msgs.map { it.senderCore }.distinct().forEach { c -> msgs.first { it.senderCore == c }.let { app.repo.approveSender(it) } }; note.value = "Senders approved." }
    }

    // ---------- single message / swipe ----------
    fun open(m: MessageEntity) = tap(m, selected.value)
    fun approve(m: MessageEntity) = viewModelScope.launch { app.repo.approveSender(m); note.value = "Sender approved." }
    fun move(m: MessageEntity, to: String, always: Boolean, onlyThis: Boolean = false) = viewModelScope.launch {
        app.repo.moveMessages(listOf(m.id), to, wholeSender = !onlyThis && settings.value.moveWholeSender, always = always)
        note.value = if (!onlyThis && settings.value.moveWholeSender) "Moved everything from ${contactNames.value[m.senderCore] ?: m.sender}." else "Moved."
    }
    /** Moves everything from this sender, whatever the "whole sender" setting says (used by the conversation screen). */
    fun moveSender(m: MessageEntity, to: String) = viewModelScope.launch { app.repo.moveMessages(listOf(m.id), to, wholeSender = true); note.value = "Moved the whole conversation." }
    fun acceptSuggestion(m: MessageEntity) = viewModelScope.launch { m.suggestedCategoryId?.let { app.repo.correct(m, it) } }
    fun addPersonFrom(m: MessageEntity) = viewModelScope.launch { app.repo.addPersonFromMessage(m); note.value = "Added to People." }
    fun togglePin(m: MessageEntity) = viewModelScope.launch { app.repo.setPinned(listOf(m.id), !m.pinned) }
    fun trash(m: MessageEntity) = viewModelScope.launch { app.repo.trash(listOf(m.id)); note.value = "Moved to Trash." }
    fun deleteForever(ids: List<Long>) = viewModelScope.launch { app.repo.deleteForever(ids); note.value = "Deleted for good." }
    fun addToOtp(m: MessageEntity) = viewModelScope.launch { app.repo.moveMessages(listOf(m.id), Cats.OTP, wholeSender = false); note.value = "Added to OTPs." }

    /** Runs the swipe action you chose in Settings on one message. */
    fun swipe(a: SwipeAction, m: MessageEntity, listId: String) {
        when (a) {
            SwipeAction.NONE -> {}
            SwipeAction.ARCHIVE -> viewModelScope.launch { app.repo.archive(listOf(m.id)); note.value = "Archived." }
            SwipeAction.DELETE -> trash(m)
            SwipeAction.TOGGLE_READ -> viewModelScope.launch { app.repo.setSeen(listOf(m.id), !m.seen) }
            SwipeAction.PIN -> togglePin(m)
            SwipeAction.JUNK -> viewModelScope.launch { app.repo.junkCategoryId()?.let { app.repo.moveMessages(listOf(m.id), it, settings.value.moveWholeSender); note.value = "Sent to Junk." } }
            SwipeAction.OTP -> addToOtp(m)
            SwipeAction.MOVE_TO_LIST -> if (listId.isNotBlank() && catMap.value.containsKey(listId)) move(m, listId, always = false) else note.value = "Pick the list for this swipe in Settings."
        }
    }
    fun restore(m: MessageEntity) = viewModelScope.launch { app.repo.restore(listOf(m.id)); note.value = "Restored." }

    // ---------- lists, rules, people ----------
    fun quickAddList(name: String) = viewModelScope.launch { if (name.isNotBlank()) app.repo.saveCategory(Category("", name.trim())) }
    fun saveCategory(c: Category, keywords: List<String>) = viewModelScope.launch { app.repo.saveCategory(c, keywords) }
    fun deleteCategory(id: String) = viewModelScope.launch { if (!app.repo.deleteCategory(id)) note.value = "You need at least one list." }
    fun moveCategory(id: String, delta: Int) = viewModelScope.launch { app.repo.moveCategory(id, delta) }
    fun restoreDefaultCategories() = viewModelScope.launch { app.repo.restoreDefaultCategories() }
    fun restoreDefaultRules() = viewModelScope.launch { app.repo.restoreDefaultRules() }
    suspend fun messageCount(catId: String) = dao.countIn(catId)

    fun saveRule(r: Rule) = viewModelScope.launch { app.repo.saveRule(r) }
    fun deleteRule(r: RuleEntity) = viewModelScope.launch { app.repo.deleteRule(r) }
    fun toggleRule(r: RuleEntity, on: Boolean) = viewModelScope.launch { app.repo.setRuleEnabled(r, on) }

    fun savePerson(p: Person) = viewModelScope.launch { app.repo.savePerson(p) }
    fun deletePerson(p: PersonEntity) = viewModelScope.launch { app.repo.deletePerson(p) }
    fun importPeople(list: List<DeviceContact>) = viewModelScope.launch { val n = app.repo.importPeople(list); note.value = "Added $n people." }
    fun importAllContacts() = viewModelScope.launch { app.contacts.reload(); val n = app.repo.importPeople(app.contacts.all.value); note.value = "Added $n people from your contacts." }

    /** Settings mutation; changes that affect routing re-run the pipeline over existing messages (in the background). */
    fun update(reclassify: Boolean = false, f: AppSettings.() -> AppSettings) = viewModelScope.launch {
        app.settings.update(f)
        if (reclassify) app.repo.reclassifyAll()
    }
    fun clearLearning() = viewModelScope.launch { app.repo.clearLearning(); note.value = "AI memory cleared." }

    // ---------- data upkeep ----------
    fun resortEverything() = viewModelScope.launch { note.value = "Re-sorting…"; app.repo.reclassifyAll(everything = true); note.value = "Everything re-sorted." }
    fun emptyTrash() = viewModelScope.launch { val n = app.repo.emptyTrash(); note.value = "Trash emptied ($n)." }
    fun importAgain() = viewModelScope.launch { app.settings.update { copy(historyImported = false, sentImported = false) }; refreshAccess() }

    // ---------- AI manager ----------
    val aiBusy = MutableStateFlow(false)
    val aiMessage = MutableStateFlow<String?>(null)
    val device: DeviceInfo by lazy { DeviceCheck.read(getApplication()) }

    /** Chooses how hard the AI manager and the app may work. Very lite stops all background AI immediately. */
    fun setPerfMode(m: PerfMode) = viewModelScope.launch {
        val prof = Perf.profile(m)
        app.settings.update { copy(perfMode = m, perfChosen = true, aiIdleOnly = prof.idleByDefault, aiChargingOnly = false) }
        if (!prof.backgroundReview) {
            AiReviewWorker.cancelAll(getApplication())
            if (!prof.modelAllowed) LiteRtLmProvider.release()
        } else if (dao.aiQueueSize() > 0) AiReviewWorker.enqueue(getApplication(), settings.value.copy(perfMode = m))
    }

    fun setAiSchedule(idleOnly: Boolean, chargingOnly: Boolean) = viewModelScope.launch {
        app.settings.update { copy(aiIdleOnly = idleOnly, aiChargingOnly = chargingOnly) }
        AiReviewWorker.cancelAll(getApplication())
        if (dao.aiQueueSize() > 0) AiReviewWorker.enqueue(getApplication(), settings.value.copy(aiIdleOnly = idleOnly, aiChargingOnly = chargingOnly))
    }

    fun runAiReview() = viewModelScope.launch {
        aiBusy.value = true
        val r = withContext(Dispatchers.Default) { AiAgent(app).runReview(manual = true) }
        aiMessage.value = when {
            r.busy -> "A review is already running."
            else -> buildString {
                append("Reviewed ${r.reviewed}, ${r.proposals} new proposal(s), ${r.applied} auto-applied, ${r.skipped} kept on device.")
                if (r.remaining > 0) append(" ${r.remaining} still waiting.")
                r.error?.let { append(" Stopped: $it") }
            }
        }
        aiBusy.value = false
    }
    fun testAi() = viewModelScope.launch { aiBusy.value = true; aiMessage.value = withContext(Dispatchers.Default) { AiAgent(app).testProvider() }; aiBusy.value = false }
    fun approveProposal(p: ProposalEntity, to: String? = null) = viewModelScope.launch { app.repo.approve(p, to); note.value = "Approved." }
    fun rejectProposal(p: ProposalEntity) = viewModelScope.launch { app.repo.reject(p) }
    fun approveAllProposals() = viewModelScope.launch { proposals.value.forEach { app.repo.approve(it) }; note.value = "All approved." }
    fun clearAiLog() = viewModelScope.launch { app.db.aiLog().clear() }

    fun saveRemoteAi(preset: String, url: String, model: String, newKey: String?) = viewModelScope.launch {
        app.settings.update {
            copy(aiRemote = aiRemote.copy(preset = preset, baseUrl = url.trim(), model = model.trim(), keyEnc = if (newKey != null) Secrets.encrypt(newKey.trim()) else aiRemote.keyEnc))
        }
    }

    /** Copies a .litertlm model the user picked into app-private storage. Nothing is downloaded by the app. */
    fun importModel(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        aiBusy.value = true
        try {
            val dst = LiteRtLmProvider.modelFile(getApplication()); dst.parentFile?.mkdirs()
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            app.settings.update { copy(aiModelPath = dst.path, aiProvider = "ondevice") }
            aiMessage.value = "Model imported (${dst.length() / 1_000_000} MB). Tap Test to check it."
        } catch (e: Exception) { aiMessage.value = "Import failed: ${e.message}" }
        aiBusy.value = false
    }
    fun removeModel() = viewModelScope.launch(Dispatchers.IO) {
        LiteRtLmProvider.release()
        LiteRtLmProvider.modelFile(getApplication()).delete()
        app.settings.update { copy(aiModelPath = "", aiProvider = if (aiProvider == "ondevice") "bundled" else aiProvider) }
    }
}
