package ir.brouzb.bzip.vault

object VaultConstants {
    const val MAGIC: Int = 0x56505A4E // 'NZPV'
    const val VERSION_2: Int = 2
    const val FLAG_MANUAL: Int = 1 shl 0
    const val FLAG_BUILTIN: Int = 1 shl 1
    const val MAX_ENTRIES: Int = 10_000
    const val DEFAULT_TIMEOUT_SECONDS: Int = 30
    const val MAX_TIMEOUT_SECONDS: Int = 3600
}

data class VaultEntry(
    val password: String,
    val useCount: Long,
    val lastUsedUtcMillis: Long,
    val isManual: Boolean,
    val isBuiltIn: Boolean = false
)