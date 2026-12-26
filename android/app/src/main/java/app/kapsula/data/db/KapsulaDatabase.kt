package app.kapsula.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Local Room database storing encrypted vault entities (`kapsula.db`).
 *
 * Security note (residual risk): Note, folder, backup, template, and attachment
 * payloads (including names/titles/contents/MIME types) are encrypted with AES-256-GCM
 * before persistence, while SQLite metadata (`folderId`, hierarchy links, flags,
 * timestamps, deletion markers, and row counts) remains unencrypted on disk.
 * On rooted devices or with physical access to app storage, this metadata can be
 * observed. Full-database encryption via SQLCipher is a future hardening option.
 */
@Database(
    entities = [
        FolderEntity::class,
        NoteEntity::class,
        BackupEntity::class,
        AttachmentEntity::class,
        BlockLockEntity::class,
        TemplateEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class KapsulaDatabase : RoomDatabase() {
    abstract fun dao(): KapsulaDao

    companion object {
        @Volatile
        private var INSTANCE: KapsulaDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `attachments` (
                        `id` TEXT NOT NULL,
                        `noteId` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `encryptedFileName` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `deleted` INTEGER NOT NULL,
                        `dirty` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_noteId` ON `attachments` (`noteId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_dirty` ON `attachments` (`dirty`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `pinned` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `favorite` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `readOnly` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `block_locks` (
                        `noteId` TEXT NOT NULL,
                        `blockHash` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`noteId`, `blockHash`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `folders` ADD COLUMN `deletedAt` INTEGER")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `deletedAt` INTEGER")
                db.execSQL("ALTER TABLE `attachments` ADD COLUMN `deletedAt` INTEGER")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `note_templates` (
                        `id` TEXT NOT NULL,
                        `encryptedName` TEXT NOT NULL,
                        `encryptedTitlePattern` TEXT NOT NULL,
                        `encryptedContent` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): KapsulaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KapsulaDatabase::class.java,
                    "kapsula.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
