package com.example

import android.app.Application
import com.example.data.local.AppDatabase
import com.example.data.network.StreamProbeService
import com.example.data.repository.PreferencesRepository
import com.example.data.repository.StreamRepository
import com.example.data.storage.CoverStorageManager

class AppContainer(application: Application) {
    private val database: AppDatabase = AppDatabase.getInstance(application)
    val coverStorageManager: CoverStorageManager = CoverStorageManager(application)
    val streamRepository: StreamRepository = StreamRepository(database.streamDao(), coverStorageManager)
    val preferencesRepository: PreferencesRepository = PreferencesRepository(application)
    val streamProbeService: StreamProbeService = StreamProbeService()
}

class LiveStreamApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
