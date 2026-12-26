package com.tagaddod.fleet.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert

/**
 * What the rep typed, kept on the phone.
 *
 * Ali's rule: numbers typed in sample analysis and travelling-vehicle entry must never be
 * lost, so every field is written here as it changes, not only when he saves. A draft is
 * deleted once the server confirms the record.
 */
@Entity(tableName = "drafts")
data class Draft(
    @PrimaryKey val key: String,
    val kind: String,
    val payload: String,
    val updatedAt: Long
)

@Dao
interface DraftDao {
    @Query("SELECT * FROM drafts WHERE `key` = :key LIMIT 1")
    suspend fun load(key: String): Draft?

    @Query("SELECT * FROM drafts WHERE kind = :kind ORDER BY updatedAt DESC")
    suspend fun byKind(kind: String): List<Draft>

    @Upsert
    suspend fun save(draft: Draft)

    @Query("DELETE FROM drafts WHERE `key` = :key")
    suspend fun clear(key: String)
}

@Database(entities = [Draft::class], version = 1, exportSchema = false)
abstract class FleetDatabase : RoomDatabase() {
    abstract fun drafts(): DraftDao

    companion object {
        @Volatile
        private var instance: FleetDatabase? = null

        fun get(context: Context): FleetDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FleetDatabase::class.java,
                    "fleet.db"
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}
