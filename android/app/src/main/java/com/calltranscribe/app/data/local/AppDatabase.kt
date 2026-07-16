package com.calltranscribe.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.calltranscribe.app.security.SecureStorage
import net.sqlcipher.database.SupportFactory

@Database(
    entities = [CallEntity::class, TranscriptLineEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun callDao(): CallDao
    abstract fun transcriptDao(): TranscriptDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context, secureStorage: SecureStorage): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context, secureStorage).also { instance = it }
            }
        }

        private fun buildDatabase(context: Context, secureStorage: SecureStorage): AppDatabase {
            val passphrase = secureStorage.getOrCreateDbPassphrase()
            val factory = SupportFactory(passphrase.toByteArray(Charsets.UTF_8))
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "call_transcribe.db",
            )
                .openHelperFactory(factory)
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
