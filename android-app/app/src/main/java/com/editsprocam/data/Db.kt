package com.editsprocam.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "projects")
data class ProjectEntity(@PrimaryKey val id: Long = 1, val name: String = "Default", val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "clips")
data class ClipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long = 1,
    val path: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fps: Int,
    val hdr: Boolean,
    val speed: Float = 1f,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "scripts", indices = [Index("remoteId", unique = true)])
data class ScriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val remoteId: String? = null,
    val title: String,
    val body: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Dao
interface ProjectDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun ensure(p: ProjectEntity)
}

@Dao
interface ClipDao {
    @Query("SELECT * FROM clips WHERE projectId = 1 ORDER BY createdAt") fun all(): Flow<List<ClipEntity>>
    @Insert suspend fun insert(c: ClipEntity): Long
    @Delete suspend fun delete(c: ClipEntity)
}

@Dao
interface ScriptDao {
    @Query("SELECT * FROM scripts ORDER BY updatedAt DESC") fun all(): Flow<List<ScriptEntity>>
    @Query("SELECT * FROM scripts WHERE remoteId = :rid LIMIT 1") suspend fun byRemote(rid: String): ScriptEntity?
    @Upsert suspend fun upsert(s: ScriptEntity): Long
    @Delete suspend fun delete(s: ScriptEntity)
}

@Database(entities = [ProjectEntity::class, ClipEntity::class, ScriptEntity::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun projects(): ProjectDao
    abstract fun clips(): ClipDao
    abstract fun scripts(): ScriptDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "editsprocam.db").build().also { inst = it }
        }
    }
}
