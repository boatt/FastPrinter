package com.zoro.mobileprinter.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PrintJobDao {
    @Query("SELECT * FROM print_job ORDER BY createdAt DESC LIMIT 1000")
    fun observeAll(): Flow<List<PrintJobEntity>>

    @Query("SELECT * FROM print_job WHERE id = :id")
    suspend fun getById(id: Long): PrintJobEntity?

    @Query("SELECT * FROM print_job WHERE status IN ('PENDING','CONNECTING','RENDERING','SENDING','WAITING_PRINTER') ORDER BY createdAt ASC")
    suspend fun getPending(): List<PrintJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(job: PrintJobEntity): Long

    @Update
    suspend fun update(job: PrintJobEntity)

    @Query("UPDATE print_job SET status = :status, progress = :progress, errorCode = :errorCode, errorMessage = :errorMessage, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateState(
        id: Long,
        status: String,
        progress: Int,
        errorCode: String,
        errorMessage: String,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Delete
    suspend fun delete(job: PrintJobEntity)

    @Query("UPDATE print_job SET status = 'CANCELLED', errorCode = 'NONE', errorMessage = '已取消这次打印', updatedAt = :now WHERE id = :id")
    suspend fun cancelJob(id: Long, now: Long = System.currentTimeMillis())

    @Query("UPDATE print_job SET status = 'CANCELLED', errorCode = 'NONE', errorMessage = '已取消这次打印', updatedAt = :now WHERE status IN ('PENDING','CONNECTING','RENDERING','SENDING','WAITING_PRINTER')")
    suspend fun cancelAllActive(now: Long = System.currentTimeMillis())

    @Query("DELETE FROM print_job WHERE status IN ('SUCCESS','FAILED','CANCELLED')")
    suspend fun clearFinished()
}
