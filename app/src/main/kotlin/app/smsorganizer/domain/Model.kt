package app.smsorganizer.domain

/** What happens to messages in a list. Every list (built-in or yours) can combine these freely. */
enum class CatAction { LOG, ARCHIVE, MARK_READ, SILENCE }
enum class Bucket { PRIMARY, PENDING, JUNK, ARCHIVE, TRASH }
enum class AiMode { SUGGEST, ASK, AUTO }
/** MEMORY = routed by what you did with this sender before (no AI needed). USER_ONE = moved by hand, this one message only. */
enum class Source { RULE, PERSON, USER, USER_ONE, MEMORY, AI, DEFAULT }
enum class SenderKind { PERSON, SHORT_CODE, ALPHANUMERIC }
enum class MatchField { SENDER, BODY }
/** KEYWORDS = several words separated by commas; matches when ANY of them is found. */
enum class MatchType { KEYWORDS, CONTAINS, STARTS_WITH, EQUALS, REGEX }
enum class NotifyMode { NORMAL, SILENT, PRIORITY }

/** What swiping a message row left or right can do. Both directions are chosen in Settings. */
enum class SwipeAction(val label: String) {
    NONE("Nothing"), ARCHIVE("Archive"), DELETE("Delete (to Trash)"), TOGGLE_READ("Mark read / unread"),
    PIN("Pin / unpin"), JUNK("Send to Junk"), OTP("Add to OTPs"), MOVE_TO_LIST("Move to a list"),
}

/** A sorting list ("category"). Fully user-controlled: add, rename, reorder, delete, change behavior. */
data class Category(
    val id: String,
    val name: String,
    val iconKey: String = "folder",
    /** Index into the Persian palette. */
    val colorIdx: Int = 3,
    val actions: Set<CatAction> = emptySet(),
    val showInNew: Boolean = true,
    /** Messages in this list reach the main inbox even from unknown senders under Strict Sender Control. */
    val exemptStrict: Boolean = false,
    /** Messages in this list are masked until the PIN is entered. */
    val locked: Boolean = false,
    val position: Int = 0,
    val builtIn: Boolean = false,
) {
    /** Logged lists are kept out of the main tabs and shown in the inspectable Junk log instead. */
    val isLogged get() = CatAction.LOG in actions || CatAction.ARCHIVE in actions
}

object Cats {
    const val FINANCE = "finance"; const val OTP = "otp"; const val BILLS = "bills"
    const val PERSONAL = "personal"; const val PROMO = "promo"
}

object DefaultCategories {
    fun all(): List<Category> = listOf(
        Category(Cats.FINANCE, "Finance", "card", 2, position = 0, builtIn = true),
        Category(Cats.OTP, "OTPs", "key", 3, exemptStrict = true, position = 1, builtIn = true),
        Category(Cats.BILLS, "Bills", "receipt", 1, position = 2, builtIn = true),
        Category(Cats.PERSONAL, "Personal", "person", 3, position = 3, builtIn = true),
        Category(Cats.PROMO, "Junk", "block", 0, setOf(CatAction.LOG, CatAction.MARK_READ, CatAction.SILENCE), showInNew = false, position = 4, builtIn = true),
    )
}

data class Extracted(val otp: String? = null, val amount: String? = null, val dueDate: String? = null)

/** Someone you know. Their numbers (or sender IDs) are approved senders, never junk, and can carry their own behavior. */
data class Person(
    val id: Long = 0,
    val name: String,
    val numbers: List<String>,
    val group: String = "Friends",
    /** Optional: always file this person's messages in this list. */
    val categoryId: String? = null,
    val notify: NotifyMode = NotifyMode.NORMAL,
    val locked: Boolean = false,
    val note: String = "",
)

class PeopleIndex(people: List<Person>) {
    private val byCore = HashMap<String, Person>()
    init { people.forEach { p -> p.numbers.forEach { n -> Senders.core(n).takeIf { it.isNotEmpty() }?.let { byCore.putIfAbsent(it, p) } } } }
    fun find(sender: String): Person? = byCore[Senders.core(sender)]
}

data class Rule(
    val id: Long = 0,
    val name: String,
    val field: MatchField,
    val type: MatchType,
    val pattern: String,
    val categoryId: String? = null,
    /** Higher wins. User rules default to 50; built-ins use 60-100, so raise yours to override them. */
    val priority: Int = 50,
    val enabled: Boolean = true,
    /** Never treat matches as junk (priority override). */
    val forceKeep: Boolean = false,
    /** Matches count as approved senders for Strict Sender Control. */
    val allowSender: Boolean = false,
    val stopProcessing: Boolean = true,
    val builtIn: Boolean = false,
)

data class PipelineConfig(
    val strict: Boolean = false,
    val strictSilencePending: Boolean = true,
    val aiEnabled: Boolean = true,
    val aiMode: AiMode = AiMode.SUGGEST,
    val aiThreshold: Float = 0.9f,
)

data class Suggestion(val categoryId: String, val confidence: Float, val reason: String)

data class Decision(
    val categoryId: String,
    val confidence: Float,
    val source: Source,
    val bucket: Bucket,
    val extracted: Extracted,
    val matchedRuleId: Long?,
    val markRead: Boolean,
    val silence: Boolean,
    val priority: Boolean,
    val locked: Boolean,
    val personId: Long?,
    val suggestion: Suggestion?,
)

object Senders {
    private val trai = Regex("^[A-Za-z]{2}-(.+)$")

    fun kind(address: String): SenderKind {
        val a = address.trim()
        if (a.any { it.isLetter() }) return SenderKind.ALPHANUMERIC
        val digits = a.count { it.isDigit() }
        return if (digits <= 6 && !a.startsWith("+")) SenderKind.SHORT_CODE else SenderKind.PERSON
    }

    /**
     * Stable identity for allowlists, people and learning. Alphanumeric IDs drop the carrier prefix
     * ("AX-HDFCBK" -> "HDFCBK"); phone numbers compare on their last 10 digits.
     * Alphanumeric IDs are NOT authenticated, so this is a convenience, not a security boundary.
     */
    fun core(address: String): String {
        val a = address.trim()
        return when (kind(a)) {
            SenderKind.ALPHANUMERIC -> (trai.matchEntire(a)?.groupValues?.get(1) ?: a).uppercase()
            SenderKind.SHORT_CODE -> a.filter { it.isDigit() }
            SenderKind.PERSON -> a.filter { it.isDigit() }.takeLast(10)
        }
    }
}
