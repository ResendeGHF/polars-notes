package com.xnotes.tasks

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Local relational task index. Everything is keyed/indexed by task id, note id and due timestamp
 * so agenda date-range queries, current-note lookups and Google Calendar reconciliation are
 * index lookups instead of scanning note files.
 */
@Database(
    entities = [TaskEntity::class, TaskQueueEntity::class, TaskMetaEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class TaskDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
}

@Entity(
    tableName = "tasks",
    indices = [
        Index("noteId"),
        Index("scope"),
        Index("dueAt"),
        Index("googleEventId"),
        Index("calendarSynced"),
        Index("completed"),
    ],
)
data class TaskEntity(
    @PrimaryKey val id: String,
    /** Plain title, or AES-GCM ciphertext ("enc:...") when [encrypted] is set. */
    val title: String,
    val bodyMarkdown: String,
    val scope: String,
    val noteId: String?,
    val noteTitle: String?,
    val encrypted: Boolean,
    val dueAt: Long?,
    val durationMin: Int,
    val completed: Boolean,
    val priority: String,
    /** JSON array of tags (encrypted when [encrypted]). */
    val tags: String,
    val colorArgb: Int,
    val calendarSynced: Boolean,
    val externalUrl: String?,
    val localDirty: Boolean,
    val googleEventId: String?,
    val googleEtag: String?,
    val lastSyncedAt: Long,
    val remoteUpdatedAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "task_queue", indices = [Index("noteId")])
data class TaskQueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    /** Target note document id (encrypted with app key when inside an encrypted folder). */
    val noteId: String,
    /** Encrypted JSON mutation event: task id, operation and timestamp. */
    val payload: String,
    val createdAt: Long,
)

@Entity(tableName = "task_meta")
data class TaskMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY (dueAt IS NULL), dueAt ASC, priority ASC, title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY (dueAt IS NULL), dueAt ASC, priority ASC, title COLLATE NOCASE ASC")
    suspend fun all(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun byId(id: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE noteId = :noteId ORDER BY (dueAt IS NULL), dueAt ASC, priority ASC, title COLLATE NOCASE ASC")
    suspend fun forNote(noteId: String): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE dueAt IS NOT NULL AND dueAt >= :from AND dueAt <= :to ORDER BY dueAt ASC")
    suspend fun inRange(from: Long, to: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE calendarSynced = 1 ORDER BY updatedAt ASC")
    suspend fun calendarTasks(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE googleEventId = :eventId LIMIT 1")
    suspend fun byGoogleEvent(eventId: String): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tasks: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM tasks WHERE noteId = :noteId")
    suspend fun deleteForNote(noteId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(event: TaskQueueEntity)

    @Query("SELECT * FROM task_queue ORDER BY id ASC")
    suspend fun queue(): List<TaskQueueEntity>

    @Query("SELECT * FROM task_queue WHERE noteId = :noteId ORDER BY id ASC")
    suspend fun queueForNote(noteId: String): List<TaskQueueEntity>

    @Query("DELETE FROM task_queue WHERE id = :id")
    suspend fun deleteQueue(id: Long)

    @Query("DELETE FROM task_queue WHERE noteId = :noteId")
    suspend fun deleteQueueForNote(noteId: String)

    @Query("SELECT value FROM task_meta WHERE `key` = :key LIMIT 1")
    suspend fun meta(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(meta: TaskMetaEntity)

    @Query("DELETE FROM task_meta WHERE `key` = :key")
    suspend fun deleteMeta(key: String)
}
