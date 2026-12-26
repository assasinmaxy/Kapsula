package app.kapsula

import android.app.Application
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.security.VaultImageProvider
import app.kapsula.sync.PushTokenManager
import app.kapsula.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class KapsulaApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var crypto: CryptoManager
        private set
    lateinit var database: KapsulaDatabase
        private set
    lateinit var repository: VaultRepository
        private set
    lateinit var importExport: ImportExportManager
        private set

    override fun onCreate() {
        super.onCreate()
        VaultImageProvider.clearSharedCache(this)
        app.kapsula.sync.SyncNotifications.ensureChannels(this)
        crypto = CryptoManager(this)
        database = KapsulaDatabase.getInstance(this)
        repository = VaultRepository(this, crypto, database)
        importExport = ImportExportManager(this, repository)
        if (crypto.isSyncConfigured()) {
            SyncWorker.schedulePeriodic(this)
            appScope.launch {
                repository.enqueueCatchUpSyncIfDirty()
                runCatching {
                    PushTokenManager.requestAndRegisterToken(this@KapsulaApp, repository)
                }
            }
        }
    }
}
