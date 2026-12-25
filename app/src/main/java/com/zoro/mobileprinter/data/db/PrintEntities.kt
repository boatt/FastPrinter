package com.zoro.mobileprinter.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.zoro.mobileprinter.core.model.ConnectionType
import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.core.model.PrintErrorCode
import com.zoro.mobileprinter.core.model.PrintJobStatus
import com.zoro.mobileprinter.core.model.PrinterProtocol

@Entity(tableName = "print_job")
data class PrintJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val fileUri: String? = null,
    val fileType: String = DocumentType.RAW.name,
    val connectionType: String = ConnectionType.USB_OTG.name,
    val protocol: String = PrinterProtocol.UNKNOWN.name,
    val copies: Int = 1,
    val colorMode: String = "MONOCHROME",
    val pageRange: String = "",
    val scalePercent: Int = 100,
    val rotationDegrees: Int = 0,
    val grayscale: Boolean = true,
    val status: String = PrintJobStatus.PENDING.name,
    val progress: Int = 0,
    val errorCode: String = PrintErrorCode.NONE.name,
    val errorMessage: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)
