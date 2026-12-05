package app.smsorganizer

import android.app.Application
import app.smsorganizer.data.*
import app.smsorganizer.notify.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** Tiny hand-rolled service locator; swap for Hilt/Koin if the project grows. */
class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var db: AppDb; private set
    lateinit var settings: SettingsStore; private set
    lateinit var contacts: ContactsLookup; private set
    lateinit var repo: MessageRepository; private set
    lateinit var notifier: Notifier; private set

    /** Fires when a message with a code arrives. The open app shows the OTP popup for it. */
    val otpEvents = MutableSharedFlow<MessageEntity>(extraBufferCapacity = 8)

    override fun onCreate() {
        super.onCreate()
        db = AppDb.build(this)
        settings = SettingsStore(this)
        contacts = ContactsLookup(this)
        repo = MessageRepository(this, db, settings, contacts)
        notifier = Notifier(this)
        scope.launch { contacts.reload(); repo.housekeeping() }
    }
}
