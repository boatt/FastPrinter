package com.zoro.mobileprinter.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /** 1→2：删除探测期的 printer 表与 print_job 中无 UI 入口的僵尸列，保留全部历史打印记录。 */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `print_job_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `fileName` TEXT NOT NULL,
                    `fileUri` TEXT,
                    `fileType` TEXT NOT NULL,
                    `connectionType` TEXT NOT NULL,
                    `protocol` TEXT NOT NULL,
                    `copies` INTEGER NOT NULL,
                    `colorMode` TEXT NOT NULL,
                    `pageRange` TEXT NOT NULL,
                    `scalePercent` INTEGER NOT NULL,
                    `rotationDegrees` INTEGER NOT NULL,
                    `grayscale` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `progress` INTEGER NOT NULL,
                    `errorCode` TEXT NOT NULL,
                    `errorMessage` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `print_job_new` (
                    `id`, `fileName`, `fileUri`, `fileType`, `connectionType`, `protocol`,
                    `copies`, `colorMode`, `pageRange`, `scalePercent`, `rotationDegrees`,
                    `grayscale`, `status`, `progress`, `errorCode`, `errorMessage`, `createdAt`, `updatedAt`
                ) SELECT
                    `id`, `fileName`, `fileUri`, `fileType`, `connectionType`, `protocol`,
                    `copies`, `colorMode`, `pageRange`, `scalePercent`, `rotationDegrees`,
                    `grayscale`, `status`, `progress`, `errorCode`, `errorMessage`, `createdAt`, `updatedAt`
                FROM `print_job`
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE `print_job`")
            db.execSQL("ALTER TABLE `print_job_new` RENAME TO `print_job`")
            db.execSQL("DROP TABLE IF EXISTS `printer`")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PrinterDatabase =
        Room.databaseBuilder(context, PrinterDatabase::class.java, "mobile_printer.db")
            .addMigrations(MIGRATION_1_2)
            .build()

    @Provides
    fun providePrintJobDao(db: PrinterDatabase): PrintJobDao = db.printJobDao()
}
