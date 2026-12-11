package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.example.backend.BackendManager
import com.example.backend.ChrootBackend
import com.example.backend.PRootBackend
import com.example.compatibility.DeviceCompatibilityDetector
import com.example.data.AppPreferencesRepository
import com.example.data.UbuntuDatabase
import com.example.files.FileManager
import com.example.installer.RootFsManager
import com.example.installer.UbuntuInstaller
import com.example.network.NetworkMonitor
import com.example.packages.AptPackageManager
import com.example.process.ProcessManager
import com.example.root.RootDetectionEngine
import com.example.root.RootPermissionManager
import com.example.security.SecurityManager
import com.example.terminal.TerminalEngine

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: UbuntuDatabase by lazy {
        Room.databaseBuilder(appContext, UbuntuDatabase::class.java, "ubuntudroid.db")
            .fallbackToDestructiveMigration(true)
            .build()
    }

    val preferencesRepository by lazy { AppPreferencesRepository(appContext) }
    val compatibilityDetector by lazy { DeviceCompatibilityDetector(appContext) }
    val networkMonitor by lazy { NetworkMonitor(appContext) }
    val securityManager by lazy { SecurityManager(database.auditLogDao()) }
    val rootDetectionEngine by lazy { RootDetectionEngine(appContext) }
    val rootPermissionManager by lazy {
        RootPermissionManager(rootDetectionEngine, compatibilityDetector, securityManager)
    }
    val rootFsManager by lazy { RootFsManager(appContext) }
    val ubuntuInstaller by lazy {
        UbuntuInstaller(appContext, rootFsManager, networkMonitor, securityManager, preferencesRepository)
    }
    val chrootBackend by lazy { ChrootBackend(rootPermissionManager, securityManager) }
    val prootBackend by lazy { PRootBackend(appContext) }
    val backendManager by lazy {
        BackendManager(chrootBackend, prootBackend, rootPermissionManager, networkMonitor, securityManager)
    }
    val terminalEngine by lazy {
        TerminalEngine(appContext, backendManager, database.terminalSessionDao())
    }
    val aptPackageManager by lazy {
        AptPackageManager(backendManager, database.packageHistoryDao())
    }
    val processManager by lazy { ProcessManager(backendManager) }
    val fileManager by lazy { FileManager(appContext, securityManager, rootPermissionManager) }
}

class UbuntuDroidApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.networkMonitor.startObserving()
    }

    override fun onTerminate() {
        container.networkMonitor.stopObserving()
        super.onTerminate()
    }
}
