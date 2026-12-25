package com.zoro.mobileprinter.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [PrintJobEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class PrinterDatabase : RoomDatabase() {
    abstract fun printJobDao(): PrintJobDao
}
