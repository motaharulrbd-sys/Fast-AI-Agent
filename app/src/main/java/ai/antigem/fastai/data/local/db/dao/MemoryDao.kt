package ai.antigem.fastai.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ai.antigem.fastai.data.local.db.entity.MemoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {

    @Query("SELECT * FROM personal_memories WHERE userId = :userId ORDER BY createdAt DESC")
    fun getMemoriesForUser(userId: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM personal_memories WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun getMemoriesList(userId: String): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryEntity)

    @Query("DELETE FROM personal_memories WHERE id = :id")
    suspend fun deleteMemoryById(id: String)

    @Query("DELETE FROM personal_memories WHERE userId = :userId")
    suspend fun clearAllMemories(userId: String)
}
