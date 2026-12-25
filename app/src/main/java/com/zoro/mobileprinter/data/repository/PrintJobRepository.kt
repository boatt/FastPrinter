package com.zoro.mobileprinter.data.repository

import com.zoro.mobileprinter.core.model.PrintErrorCode
import com.zoro.mobileprinter.core.model.PrintJobStatus
import com.zoro.mobileprinter.data.db.PrintJobDao
import com.zoro.mobileprinter.data.db.PrintJobEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PrintJobRepository @Inject constructor(private val dao: PrintJobDao) {
    fun observeAll(): Flow<List<PrintJobEntity>> = dao.observeAll()
    suspend fun getById(id: Long): PrintJobEntity? = dao.getById(id)
    suspend fun getPending(): List<PrintJobEntity> = dao.getPending()
    suspend fun insert(job: PrintJobEntity): Long = dao.insert(job)
    suspend fun update(job: PrintJobEntity) = dao.update(job)
    suspend fun updateState(
        id: Long,
        status: PrintJobStatus,
        progress: Int = 0,
        errorCode: PrintErrorCode = PrintErrorCode.NONE,
        errorMessage: String = "",
    ) = dao.updateState(id, status.name, progress, errorCode.name, errorMessage)

    suspend fun delete(job: PrintJobEntity) = dao.delete(job)
    suspend fun cancelJob(id: Long) = dao.cancelJob(id)
    suspend fun cancelAllActive() = dao.cancelAllActive()
    suspend fun clearFinished() = dao.clearFinished()
}
