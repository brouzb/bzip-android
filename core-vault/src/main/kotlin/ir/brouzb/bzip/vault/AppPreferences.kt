package ir.brouzb.bzip.vault

import android.content.Context
import android.os.Environment
import java.io.File

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getDarkThemeOverride(): Boolean? {
        return when (prefs.getInt(KEY_THEME_MODE, THEME_SYSTEM)) {
            THEME_LIGHT -> false
            THEME_DARK -> true
            else -> null
        }
    }

    fun setDarkTheme(dark: Boolean) {
        prefs.edit().putInt(KEY_THEME_MODE, if (dark) THEME_DARK else THEME_LIGHT).apply()
    }

    fun getAutoPasswordTimeoutSeconds(): Int {
        val raw = prefs.getInt(KEY_AUTO_TIMEOUT_SEC, VaultConstants.DEFAULT_TIMEOUT_SECONDS)
        return raw.coerceIn(0, VaultConstants.MAX_TIMEOUT_SECONDS)
    }

    fun setAutoPasswordTimeoutSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, VaultConstants.MAX_TIMEOUT_SECONDS)
        prefs.edit().putInt(KEY_AUTO_TIMEOUT_SEC, clamped).apply()
    }

    fun getLastExportDir(): String {
        val saved = prefs.getString(KEY_LAST_EXPORT_DIR, null)
        if (!saved.isNullOrBlank() && File(saved).isDirectory) return saved
        val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return if (downloadDir.exists()) downloadDir.absolutePath
        else Environment.getExternalStorageDirectory().absolutePath
    }

    fun setLastExportDir(path: String) {
        if (path.isNotBlank()) {
            prefs.edit().putString(KEY_LAST_EXPORT_DIR, path).apply()
        }
    }

    private companion object {
        const val PREFS_NAME = "bzip_prefs"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_AUTO_TIMEOUT_SEC = "auto_password_timeout_sec"
        const val KEY_LAST_EXPORT_DIR = "last_export_dir"
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2
    }
}