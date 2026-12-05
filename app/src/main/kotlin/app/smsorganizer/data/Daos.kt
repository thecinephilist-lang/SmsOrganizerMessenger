package app.smsorganizer.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

data class SenderCat(val senderCore: String, val categoryId: String)
data class SenderMem(val senderCore: String, val categoryId: String, val ts: Long)

/** Rows a list loads. 0 = no limit (SQLite treats a negative LIMIT as unlimited). */
fun limitArg(n: Int) = if (n <= 0) -1 else n

@Dao
interface MessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(m: MessageEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(m: List<MessageEntity>): List<Long>
    @Update suspend fun update(m: MessageEntity)
    @Update suspend fun updateAll(m: List<MessageEntity>)
    @Query("SELECT * FROM messages WHERE id = :id") suspend fun get(id: Long): MessageEntity?
    @Query("SELECT * FROM messages WHERE id IN (:ids)") suspend fun getAll(ids: List<Long>): List<MessageEntity>
    @Query("SELECT * FROM messages") suspend fun all(): List<MessageEntity>
    @Query("SELECT * FROM messages WHERE outgoing=0 AND bucket != 'TRASH' ORDER BY timestamp DESC LIMIT :n") suspend fun newest(n: Int): List<MessageEntity>
    @Query("SELECT * FROM messages WHERE senderCore = :core") suspend fun bySender(core: String): List<MessageEntity>
    @Query("SELECT COUNT(*) FROM messages WHERE senderCore = :core") suspend fun countBySender(core: String): Int
    @Query("UPDATE messages SET seen = 1 WHERE id = :id") suspend fun markSeen(id: Long)
    @Query("UPDATE messages SET seen = :seen WHERE id IN (:ids)") suspend fun setSeen(ids: List<Long>, seen: Boolean)
    @Query("UPDATE messages SET seen = 1 WHERE senderCore = :core AND outgoing = 0 AND seen = 0") suspend fun markSenderSeen(core: String)
    @Query("UPDATE messages SET pinned = :pinned WHERE id IN (:ids)") suspend fun setPinned(ids: List<Long>, pinned: Boolean)
    @Query("UPDATE messages SET manualBucket = :bucket, bucket = COALESCE(:bucket, bucket) WHERE id IN (:ids)") suspend fun setManualBucket(ids: List<Long>, bucket: String?)
    @Query("DELETE FROM messages WHERE id IN (:ids)") suspend fun deleteIds(ids: List<Long>)
    @Query("SELECT providerId FROM messages WHERE id IN (:ids) AND providerId IS NOT NULL") suspend fun providerIds(ids: List<Long>): List<Long>
    @Query("SELECT id FROM messages WHERE bucket = 'TRASH'") suspend fun trashIds(): List<Long>
    @Query("SELECT id FROM messages WHERE bucket = 'TRASH' AND timestamp < :before") suspend fun trashIdsOlderThan(before: Long): List<Long>

    @Query("SELECT COUNT(*) FROM messages WHERE sender = :s AND body = :b AND outgoing = :out AND timestamp BETWEEN :from AND :to")
    suspend fun countNear(s: String, b: String, out: Boolean, from: Long, to: Long): Int

    // ---- lists. Every list tab shows ALL of its messages (read or not); New is the "unread" view across lists. ----
    @Query("SELECT * FROM messages WHERE bucket='PRIMARY' AND outgoing=0 AND seen=0 AND categoryId NOT IN (SELECT id FROM categories WHERE showInNew=0) ORDER BY pinned DESC, timestamp DESC LIMIT :n")
    fun observeNew(n: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE bucket='PRIMARY' AND outgoing=0 AND categoryId=:c ORDER BY pinned DESC, timestamp DESC LIMIT :n")
    fun observeCategory(c: String, n: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE bucket='JUNK' ORDER BY pinned DESC, timestamp DESC LIMIT :n")
    fun observeJunk(n: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE bucket='ARCHIVE' ORDER BY pinned DESC, timestamp DESC LIMIT :n")
    fun observeArchive(n: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE bucket='TRASH' ORDER BY timestamp DESC LIMIT :n")
    fun observeTrash(n: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE bucket='PENDING' AND outgoing=0 ORDER BY timestamp DESC LIMIT :n")
    fun observePending(n: Int): Flow<List<MessageEntity>>

    /** One whole conversation, oldest first: what the sender sent you and what you sent them. */
    @Query("SELECT * FROM messages WHERE senderCore=:core AND bucket != 'TRASH' ORDER BY timestamp ASC")
    fun observeThread(core: String): Flow<List<MessageEntity>>

    /** Recent messages that carry a code, for the OTP popup. */
    @Query("SELECT * FROM messages WHERE otp IS NOT NULL AND outgoing=0 AND bucket != 'TRASH' ORDER BY timestamp DESC LIMIT :n")
    suspend fun recentOtps(n: Int): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE bucket='PRIMARY' AND outgoing=0 AND seen=0 AND categoryId NOT IN (SELECT id FROM categories WHERE showInNew=0)")
    fun newCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM messages WHERE bucket='PENDING'")
    fun pendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM messages WHERE categoryId=:c AND outgoing=0") suspend fun countIn(c: String): Int
    @Query("UPDATE messages SET categoryId=:to WHERE categoryId=:from") suspend fun reassign(from: String, to: String)

    // ---- AI queue: only unsorted messages from new numbers ever get here ----
    @Query("SELECT * FROM messages WHERE aiState=1 AND bucket != 'TRASH' ORDER BY timestamp DESC LIMIT :n") suspend fun aiQueue(n: Int): List<MessageEntity>
    @Query("SELECT COUNT(*) FROM messages WHERE aiState=1 AND bucket != 'TRASH'") fun aiQueueCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM messages WHERE aiState=1 AND bucket != 'TRASH'") suspend fun aiQueueSize(): Int
    @Query("UPDATE messages SET aiState=0 WHERE id=:id") suspend fun aiDone(id: Long)
    @Query("UPDATE messages SET aiState=0") suspend fun aiClearQueue()
    @Query("UPDATE messages SET aiState=1 WHERE categoryId=:fallback AND source='DEFAULT' AND locked=0 AND personId IS NULL AND outgoing=0") suspend fun queueUnsorted(fallback: String): Int

    /** Sender -> list for messages no rule decided; feeds the rule miner. */
    @Query("SELECT senderCore, categoryId FROM messages WHERE source != 'RULE' AND senderCore != '' AND outgoing=0")
    suspend fun senderHistory(): List<SenderCat>

    /** The newest list you (or an approved AI proposal) filed each sender under. This is the "sender memory". */
    @Query("SELECT senderCore, categoryId, MAX(timestamp) AS ts FROM messages WHERE source='USER' AND outgoing=0 AND senderCore != '' GROUP BY senderCore")
    suspend fun senderMemory(): List<SenderMem>
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY position, name") fun observeAll(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM categories ORDER BY position, name") suspend fun all(): List<CategoryEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(c: CategoryEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIfMissing(c: List<CategoryEntity>)
    @Query("DELETE FROM categories WHERE id=:id") suspend fun delete(id: String)
    @Query("SELECT COALESCE(MAX(position), -1) FROM categories") suspend fun maxPosition(): Int
    @Query("SELECT COUNT(*) FROM categories") suspend fun count(): Int
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules ORDER BY priority DESC, id") fun observeAll(): Flow<List<RuleEntity>>
    @Query("SELECT * FROM rules") suspend fun all(): List<RuleEntity>
    @Insert suspend fun insert(r: RuleEntity): Long
    @Insert suspend fun insertAll(r: List<RuleEntity>)
    @Update suspend fun update(r: RuleEntity)
    @Delete suspend fun delete(r: RuleEntity)
    @Query("DELETE FROM rules WHERE categoryId=:cat") suspend fun deleteForCategory(cat: String)
    @Query("DELETE FROM rules WHERE builtIn=1") suspend fun deleteBuiltIns()
}

@Dao
interface PersonDao {
    @Query("SELECT * FROM people ORDER BY name COLLATE NOCASE") fun observeAll(): Flow<List<PersonEntity>>
    @Query("SELECT * FROM people") suspend fun all(): List<PersonEntity>
    @Insert suspend fun insert(p: PersonEntity): Long
    @Update suspend fun update(p: PersonEntity)
    @Delete suspend fun delete(p: PersonEntity)
    @Query("UPDATE people SET categoryId=NULL WHERE categoryId=:cat") suspend fun detachCategory(cat: String)
}

@Dao
interface ApprovedDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(a: ApprovedSender)
    @Query("SELECT * FROM approved_senders") suspend fun all(): List<ApprovedSender>
}

@Dao
interface CorrectionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(c: Correction)
    @Query("SELECT * FROM corrections") suspend fun all(): List<Correction>
    @Query("DELETE FROM corrections") suspend fun clear()
}

@Dao
interface ProposalDao {
    @Query("SELECT COUNT(*) FROM proposals WHERE status='PENDING'") suspend fun pendingSize(): Int
    @Insert suspend fun insert(p: ProposalEntity): Long
    @Query("SELECT * FROM proposals WHERE status='PENDING' ORDER BY createdAt DESC") fun observePending(): Flow<List<ProposalEntity>>
    @Query("SELECT * FROM proposals WHERE status='PENDING'") suspend fun pending(): List<ProposalEntity>
    @Query("SELECT * FROM proposals WHERE id=:id") suspend fun get(id: Long): ProposalEntity?
    @Query("UPDATE proposals SET status=:status WHERE id=:id") suspend fun setStatus(id: Long, status: String)
    @Query("SELECT COUNT(*) FROM proposals WHERE status='PENDING' AND kind=:kind AND senderCore=:core") suspend fun pendingRuleFor(kind: String, core: String): Int
    @Query("SELECT COUNT(*) FROM proposals WHERE status='PENDING' AND messageId=:mid") suspend fun pendingForMessage(mid: Long): Int
}

@Dao
interface AiLogDao {
    @Insert suspend fun insert(l: AiLogEntity)
    @Query("SELECT * FROM ai_log ORDER BY ts DESC LIMIT 50") fun observeRecent(): Flow<List<AiLogEntity>>
    @Query("DELETE FROM ai_log") suspend fun clear()
    @Query("DELETE FROM ai_log WHERE id NOT IN (SELECT id FROM ai_log ORDER BY ts DESC LIMIT 200)") suspend fun trim()
}
