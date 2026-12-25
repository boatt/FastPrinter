package com.zoro.mobileprinter.core.driver

import com.zoro.mobileprinter.core.driver.catalog.PrinterCatalog
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import android.content.Context
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DriverModule {
    @Provides
    @Singleton
    fun providePrinterCatalog(@ApplicationContext context: Context): PrinterCatalog =
        PrinterCatalog.fromAssets(context.assets)
}
