package com.example.axiom.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ThreatLogDao {
    @Query("SELECT * FROM threat_logs ORDER BY timestamp DESC")
    fun getAllLogs(): Flow<List<ThreatLog>>
    
    @Query("SELECT * FROM threat_logs WHERE isRead = 0 ORDER BY timestamp DESC")
    fun getUnreadLogs(): Flow<List<ThreatLog>>
    
    @Insert
    suspend fun insert(log: ThreatLog)
    
    @Update
    suspend fun update(log: ThreatLog)
    
    @Query("UPDATE threat_logs SET isRead = 1 WHERE id = :logId")
    suspend fun markAsRead(logId: Long)
    
    @Query("DELETE FROM threat_logs")
    suspend fun deleteAll()
    
    @Query("SELECT COUNT(*) FROM threat_logs WHERE isRead = 0")
    fun getUnreadCount(): Flow<Int>
}
