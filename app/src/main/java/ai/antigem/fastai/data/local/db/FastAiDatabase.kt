package ai.antigem.fastai.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import ai.antigem.fastai.data.local.db.dao.ConversationDao
import ai.antigem.fastai.data.local.db.dao.MemoryDao
import ai.antigem.fastai.data.local.db.dao.MessageDao
import ai.antigem.fastai.data.local.db.entity.ConversationEntity
import ai.antigem.fastai.data.local.db.entity.MemoryEntity
import ai.antigem.fastai.data.local.db.entity.MessageEntity

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        MemoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FastAiDatabase : RoomDatabase() {

    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        @Volatile
        private var INSTANCE: FastAiDatabase? = null

        fun getInstance(context: Context): FastAiDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    FastAiDatabase::class.java,
                    "fast_ai_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
