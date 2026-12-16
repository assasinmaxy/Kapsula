package app.kapsula.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [FolderEntity::class, NoteEntity::class, BackupEntity::class, AttachmentEntity::class],
    version = 2,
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

        fun getInstance(context: Context): KapsulaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KapsulaDatabase::class.java,
                    "kapsula.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
