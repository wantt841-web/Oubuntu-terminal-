package com.example.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "privileged_audit_logs")
data class PrivilegedAuditLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val action: String,
    val target: String,
    val profile: String,
    val effectiveUid: Int,
    val authorized: Boolean,
    val outcome: String
)

@Entity(tableName = "package_history")
data class PackageHistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val packageName: String,
    val action: String,
    val releaseCodename: String,
    val success: Boolean,
    val logSummary: String
)

@Entity(tableName = "env_profiles")
data class EnvProfileEntity(
    @PrimaryKey val name: String,
    val linuxUser: String,
    val envVarsText: String,
    val customReposText: String,
    val bashrcExtra: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "terminal_sessions")
data class TerminalSessionRecord(
    @PrimaryKey val sessionId: String,
    val title: String,
    val profileName: String,
    val workingDir: String,
    val lastCommand: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM privileged_audit_logs ORDER BY timestampMs DESC LIMIT 200")
    fun observeLogs(): Flow<List<PrivilegedAuditLog>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: PrivilegedAuditLog)

    @Query("DELETE FROM privileged_audit_logs")
    suspend fun clearAll()
}

@Dao
interface PackageHistoryDao {
    @Query("SELECT * FROM package_history ORDER BY timestampMs DESC LIMIT 200")
    fun observeHistory(): Flow<List<PackageHistoryEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: PackageHistoryEntry)

    @Query("DELETE FROM package_history")
    suspend fun clearAll()
}

@Dao
interface EnvProfileDao {
    @Query("SELECT * FROM env_profiles ORDER BY updatedAtMs DESC")
    fun observeProfiles(): Flow<List<EnvProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: EnvProfileEntity)
}

@Dao
interface TerminalSessionDao {
    @Query("SELECT * FROM terminal_sessions ORDER BY updatedAtMs DESC")
    fun observeSessions(): Flow<List<TerminalSessionRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: TerminalSessionRecord)

    @Query("DELETE FROM terminal_sessions WHERE sessionId = :sessionId")
    suspend fun deleteById(sessionId: String)
}

@Database(
    entities = [
        PrivilegedAuditLog::class,
        PackageHistoryEntry::class,
        EnvProfileEntity::class,
        TerminalSessionRecord::class
    ],
    version = 1,
    exportSchema = false
)
abstract class UbuntuDatabase : RoomDatabase() {
    abstract fun auditLogDao(): AuditLogDao
    abstract fun packageHistoryDao(): PackageHistoryDao
    abstract fun envProfileDao(): EnvProfileDao
    abstract fun terminalSessionDao(): TerminalSessionDao
}
