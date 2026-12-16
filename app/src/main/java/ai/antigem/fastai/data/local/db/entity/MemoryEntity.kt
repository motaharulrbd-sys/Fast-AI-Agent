package ai.antigem.fastai.data.local.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "personal_memories")
data class MemoryEntity(
    @PrimaryKey val id: String = java.util.UUID.randomUUID().toString(),
    val content: String,
    val category: String = "general", // "general", "preference", "fact", "work"
    val createdAt: Long = System.currentTimeMillis(),
    val userId: String = "local_user"
)
