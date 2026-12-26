package ir.brouzb.bzip

import android.app.Application
import ir.brouzb.bzip.cache.PreviewCacheManager
import ir.brouzb.bzip.engine.ArchiveEngine
import ir.brouzb.bzip.engine.NativeArchiveEngine
import ir.brouzb.bzip.intent.ExternalIntentResolver
import ir.brouzb.bzip.vault.AndroidKeystoreVaultCipher
import ir.brouzb.bzip.vault.AppPreferences
import ir.brouzb.bzip.vault.PasswordVaultRepository
import ir.brouzb.bzip.vault.SmartPasswordSolver
import kotlin.concurrent.thread

class BzipApplication : Application() {

    val engine: ArchiveEngine by lazy { NativeArchiveEngine() }
    val preferences: AppPreferences by lazy { AppPreferences(this) }
    val previewCacheManager: PreviewCacheManager by lazy { PreviewCacheManager(this) }
    val vaultRepository: PasswordVaultRepository by lazy {
        PasswordVaultRepository(
            vaultFile = getFileStreamPath("SmartPasswordVault.dat"),
            cipher = AndroidKeystoreVaultCipher()
        )
    }
    val passwordSolver: SmartPasswordSolver by lazy {
        SmartPasswordSolver(vaultRepository)
    }

    override fun onCreate() {
        super.onCreate()
        thread(isDaemon = true, name = "bzip-cache-sweep") {
            previewCacheManager.purgeAllPreviewCache()
            ExternalIntentResolver.purgeAllIncomingCache(this)
        }
    }
}