package com.aislebyte.mira.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String, val turn: Long, val role: String, val cipherText: String, val provider: String?,
    val memorySourceCipherText: String? = null,
)
@Entity(tableName = "memories", indices = [Index("ownerId"), Index("sourceMessageId")])
data class MemoryEntity(@PrimaryKey val id: String, val ownerId: String, val sourceMessageId: String, val cipherText: String, val evidence: String, val revision: Long, val supersedes: String?, val lineageCipherText: String? = null)
@Entity(tableName = "settings")
data class SettingsEntity(@PrimaryKey val id: Int = 1, val payload: String)

@Dao
interface MiraDao {
    @Query("SELECT * FROM messages ORDER BY turn ASC, CASE role WHEN 'USER' THEN 0 ELSE 1 END ASC")
    suspend fun allMessages(): List<MessageEntity>
    @Query("SELECT * FROM messages WHERE turn < :beforeTurn ORDER BY turn DESC LIMIT :limit")
    suspend fun messagePage(beforeTurn: Long, limit: Int): List<MessageEntity>
    // Retrieval candidates have no UI pagination limit.
    @Query("SELECT * FROM memories WHERE ownerId = :ownerId ORDER BY revision DESC")
    suspend fun allMemories(ownerId: String): List<MemoryEntity>
    @Query("SELECT * FROM memories") suspend fun allMemoryRows(): List<MemoryEntity>
    @Query("SELECT * FROM settings WHERE id = 1") suspend fun settings(): SettingsEntity?
    @Insert suspend fun insertMessages(rows: List<MessageEntity>)
    @Insert suspend fun insertMemories(rows: List<MemoryEntity>)
    @Upsert suspend fun upsertMessages(rows: List<MessageEntity>)
    @Upsert suspend fun upsertMemories(rows: List<MemoryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setSettings(row: SettingsEntity)
    @Query("DELETE FROM messages WHERE id IN (:ids)") suspend fun deleteMessages(ids: List<String>)
    @Query("DELETE FROM memories WHERE id IN (:ids)") suspend fun deleteMemories(ids: List<String>)
    @Query("DELETE FROM messages") suspend fun clearMessages()
    @Query("DELETE FROM memories") suspend fun clearMemories()
}

@Database(entities = [MessageEntity::class, MemoryEntity::class, SettingsEntity::class], version = 3, exportSchema = false)
abstract class MiraDatabase : RoomDatabase() {
    abstract fun dao(): MiraDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE memories ADD COLUMN lineageCipherText TEXT")
            }
        }
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN memorySourceCipherText TEXT")
            }
        }
    }
}
