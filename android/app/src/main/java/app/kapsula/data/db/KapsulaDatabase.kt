package app.kapsula.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [FolderEntity::class, NoteEntity::class, BackupEntity::class],
    version = 1,
    exportSchema = false
)
abstract class KapsulaDatabase : RoomDatabase() {
    abstract fun dao(): KapsulaDao

    companion object {
        @Volatile
        private var INSTANCE: KapsulaDatabase? = null

        fun getInstance(context: Context): KapsulaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KapsulaDatabase::class.java,
                    "kapsula.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
