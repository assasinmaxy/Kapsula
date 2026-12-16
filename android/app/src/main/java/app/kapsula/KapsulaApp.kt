package app.kapsula

import android.app.Application
import app.kapsula.crypto.CryptoManager
import app.kapsula.data.db.KapsulaDatabase
import app.kapsula.data.repo.VaultRepository
import app.kapsula.export.ImportExportManager
import app.kapsula.sync.SyncWorker

class KapsulaApp : Application() {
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
        crypto = CryptoManager(this)
        database = KapsulaDatabase.getInstance(this)
        repository = VaultRepository(this, crypto, database)
        importExport = ImportExportManager(this, repository)
        if (crypto.syncEnabled && crypto.serverUrl.isNotBlank()) {
            SyncWorker.schedulePeriodic(this)
        }
    }
}
