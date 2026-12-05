package app.smsorganizer.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.smsorganizer.domain.*

@Entity(tableName = "messages", indices = [Index("providerId", unique = true), Index("bucket"), Index("timestamp"), Index("aiState"), Index("senderCore")])
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** _id in the system SMS provider; null until/unless known (unique when present). */
    val providerId: Long?,
    val sender: String,
    val senderCore: String,
    val body: String,
    val timestamp: Long,
    /** Telephony subscription id (dual-SIM); -1 when unknown. */
    val subscriptionId: Int,
    val categoryId: String,
    val bucket: String,
    val confidence: Float,
    val source: String,
    val seen: Boolean,
    val otp: String?,
    val amount: String?,
    val dueDate: String?,
    val matchedRuleId: Long?,
    val suggestedCategoryId: String?,
    val suggestedConfidence: Float,
    val silenced: Boolean,
    val priority: Boolean,
    /** Masked in the UI and notifications until the PIN is entered. */
    val locked: Boolean,
    val personId: Long?,
    /** 1 = waiting for the async AI manager to review, 0 = nothing to do / done. */
    val aiState: Int,
    /** A message YOU sent. Shown only inside its conversation, never in the list tabs. */
    val outgoing: Boolean = false,
    /** Pinned messages stay at the top of their list. */
    val pinned: Boolean = false,
    /** Set by hand (ARCHIVE or TRASH). Re-sorting never overrides it. */
    val manualBucket: String? = null,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val iconKey: String,
    val colorIdx: Int,
    val actions: String,
    val showInNew: Boolean,
    val exemptStrict: Boolean,
    val locked: Boolean,
    val position: Int,
    val builtIn: Boolean,
)

@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val field: String,
    val type: String,
    val pattern: String,
    val categoryId: String?,
    val priority: Int,
    val enabled: Boolean,
    val forceKeep: Boolean,
    val allowSender: Boolean,
    val stopProcessing: Boolean,
    val builtIn: Boolean,
)

@Entity(tableName = "people")
data class PersonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** One number or sender ID per line. */
    val numbers: String,
    val grp: String,
    val categoryId: String?,
    val notify: String,
    val locked: Boolean,
    val note: String,
)

@Entity(tableName = "approved_senders")
data class ApprovedSender(@PrimaryKey val senderCore: String, val createdAt: Long)

/** What the user corrected a sender to; feeds the on-device classifier. Never leaves the device. */
@Entity(tableName = "corrections")
data class Correction(@PrimaryKey val senderCore: String, val categoryId: String)

/** A change the AI manager wants to make. Nothing happens until you approve it (or Auto applies a low-risk SET_CATEGORY). */
@Entity(tableName = "proposals")
data class ProposalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val messageId: Long?,
    val categoryId: String?,
    val newName: String?,
    val senderCore: String?,
    val confidence: Float,
    val reason: String,
    val provider: String,
    /** PENDING, APPLIED, REJECTED */
    val status: String,
    val createdAt: Long,
)

/** Every AI request, as sent. Inspectable and clearable, so you can verify exactly what left (or didn't leave) the device. */
@Entity(tableName = "ai_log")
data class AiLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val provider: String,
    val remote: Boolean,
    val sent: String,
    val received: String,
    val ok: Boolean,
)

fun CategoryEntity.toDomain() = Category(
    id, name, iconKey, colorIdx, actions.split(',').mapNotNull { runCatching { CatAction.valueOf(it) }.getOrNull() }.toSet(),
    showInNew, exemptStrict, locked, position, builtIn,
)

fun Category.toEntity() = CategoryEntity(id, name, iconKey, colorIdx, actions.joinToString(",") { it.name }, showInNew, exemptStrict, locked, position, builtIn)

fun RuleEntity.toDomain() = Rule(
    id, name, MatchField.valueOf(field), MatchType.valueOf(type), pattern, categoryId, priority, enabled, forceKeep, allowSender, stopProcessing, builtIn,
)

fun Rule.toEntity() = RuleEntity(id, name, field.name, type.name, pattern, categoryId, priority, enabled, forceKeep, allowSender, stopProcessing, builtIn)

fun PersonEntity.toDomain() = Person(
    id, name, numbers.lines().map { it.trim() }.filter { it.isNotEmpty() }, grp, categoryId,
    runCatching { NotifyMode.valueOf(notify) }.getOrDefault(NotifyMode.NORMAL), locked, note,
)

fun Person.toEntity() = PersonEntity(id, name, numbers.joinToString("\n"), group, categoryId, notify.name, locked, note)
