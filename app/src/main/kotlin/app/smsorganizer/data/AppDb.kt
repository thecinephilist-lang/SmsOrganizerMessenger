package app.smsorganizer.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MessageEntity::class, CategoryEntity::class, RuleEntity::class, PersonEntity::class, ApprovedSender::class,
        Correction::class, ProposalEntity::class, AiLogEntity::class],
    version = 2, exportSchema = true,
)
abstract class AppDb : RoomDatabase() {
    abstract fun messages(): MessageDao
    abstract fun categories(): CategoryDao
    abstract fun rules(): RuleDao
    abstract fun people(): PersonDao
    abstract fun approved(): ApprovedDao
    abstract fun corrections(): CorrectionDao
    abstract fun proposals(): ProposalDao
    abstract fun aiLog(): AiLogDao

    companion object {
        /** v1 -> v2: sent messages, pinning, hand-made archive/trash, and an index for conversation lookups. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN outgoing INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN manualBucket TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_messages_senderCore ON messages (senderCore)")
            }
        }

        // No destructive-migration fallback: when not the default app this DB may hold the only copy of the user's state.
        fun build(ctx: Context): AppDb = Room.databaseBuilder(ctx, AppDb::class.java, "organizer.db").addMigrations(MIGRATION_1_2).build()
    }
}
