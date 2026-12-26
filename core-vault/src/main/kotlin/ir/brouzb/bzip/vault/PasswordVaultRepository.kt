package ir.brouzb.bzip.vault

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Exact Android port of Windows bzip Smart Password Vault v2:
 * - Ranked by UseCount DESC, LastUsedUtc DESC, Password ASC
 * - Preserves manually added passwords even at UseCount = 0
 * - Appends 30 built-in defaults after user vault, skipping duplicates
 */
class PasswordVaultRepository(
    private val vaultFile: File,
    private val cipher: VaultCipher,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val entries = mutableListOf<VaultEntry>()
    private var loaded = false

    private val rankComparator = compareByDescending<VaultEntry> { it.useCount }
        .thenByDescending { it.lastUsedUtcMillis }
        .thenBy { it.password }

    fun getUserEntries(): List<VaultEntry> = synchronized(lock) {
        ensureLoadedLocked()
        entries.toList()
    }

    fun getRankedCandidates(): List<VaultEntry> = synchronized(lock) {
        ensureLoadedLocked()
        val userSet = entries.mapTo(HashSet(entries.size)) { it.password }
        val result = ArrayList<VaultEntry>(entries.size + DefaultPasswords.builtInCommonPasswords.size)
        result.addAll(entries)
        for (builtIn in DefaultPasswords.builtInCommonPasswords) {
            if (builtIn !in userSet) {
                result.add(VaultEntry(builtIn, 0L, 0L, isManual = false, isBuiltIn = true))
            }
        }
        result
    }

    fun recordSuccess(password: String) = synchronized(lock) {
        if (password.isEmpty()) return
        ensureLoadedLocked()
        val now = clockMillis()
        val idx = entries.indexOfFirst { it.password == password }
        if (idx >= 0) {
            val cur = entries[idx]
            entries[idx] = cur.copy(useCount = cur.useCount + 1, lastUsedUtcMillis = now)
        } else {
            entries.add(VaultEntry(password, useCount = 1L, lastUsedUtcMillis = now, isManual = false))
        }
        entries.sortWith(rankComparator)
        saveLocked()
    }

    fun addManual(password: String) = synchronized(lock) {
        if (password.isEmpty()) return
        ensureLoadedLocked()
        val now = clockMillis()
        val idx = entries.indexOfFirst { it.password == password }
        if (idx >= 0) {
            val cur = entries[idx]
            entries[idx] = cur.copy(
                isManual = true,
                lastUsedUtcMillis = if (cur.lastUsedUtcMillis == 0L) now else cur.lastUsedUtcMillis
            )
        } else {
            entries.add(VaultEntry(password, useCount = 0L, lastUsedUtcMillis = now, isManual = true))
        }
        entries.sortWith(rankComparator)
        saveLocked()
    }

    fun remove(password: String): Boolean = synchronized(lock) {
        ensureLoadedLocked()
        val removed = entries.removeAll { it.password == password }
        if (removed) saveLocked()
        removed
    }

    fun clearUserPasswords() = synchronized(lock) {
        entries.clear()
        loaded = true
        if (vaultFile.exists()) vaultFile.delete()
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        entries.clear()
        if (!vaultFile.exists() || vaultFile.length() <= 0L) return

        val plain = runCatching { cipher.decrypt(vaultFile.readBytes()) }.getOrNull() ?: return
        try {
            DataInputStream(ByteArrayInputStream(plain)).use { input ->
                val magic = input.readInt()
                val version = input.readInt()
                val count = input.readInt()
                if (magic != VaultConstants.MAGIC || version != VaultConstants.VERSION_2 || count !in 0..VaultConstants.MAX_ENTRIES) {
                    return
                }
                val dedup = HashMap<String, Int>(count)
                repeat(count) {
                    val useCount = input.readLong()
                    val lastUsed = input.readLong()
                    val flags = input.readInt()
                    val byteLen = input.readInt()
                    if (byteLen <= 0 || byteLen > 65536) return@repeat
                    val bytes = ByteArray(byteLen)
                    input.readFully(bytes)
                    val password = String(bytes, StandardCharsets.UTF_8)
                    val isManual = (flags and VaultConstants.FLAG_MANUAL) != 0
                    if (password.isNotEmpty() && (useCount > 0L || isManual)) {
                        val existingIdx = dedup[password]
                        if (existingIdx != null) {
                            val existing = entries[existingIdx]
                            entries[existingIdx] = existing.copy(
                                useCount = existing.useCount + useCount,
                                lastUsedUtcMillis = maxOf(existing.lastUsedUtcMillis, lastUsed),
                                isManual = existing.isManual || isManual
                            )
                        } else {
                            dedup[password] = entries.size
                            entries.add(VaultEntry(password, useCount, lastUsed, isManual))
                        }
                    }
                }
                entries.sortWith(rankComparator)
            }
        } finally {
            plain.fill(0)
        }
    }

    private fun saveLocked() {
        val baos = ByteArrayOutputStream(512)
        val count = minOf(entries.size, VaultConstants.MAX_ENTRIES)
        DataOutputStream(baos).use { out ->
            out.writeInt(VaultConstants.MAGIC)
            out.writeInt(VaultConstants.VERSION_2)
            out.writeInt(count)
            for (i in 0 until count) {
                val e = entries[i]
                val utf8 = e.password.toByteArray(StandardCharsets.UTF_8)
                out.writeLong(e.useCount)
                out.writeLong(e.lastUsedUtcMillis)
                out.writeInt(if (e.isManual) VaultConstants.FLAG_MANUAL else 0)
                out.writeInt(utf8.size)
                out.write(utf8)
                utf8.fill(0)
            }
        }
        val plain = baos.toByteArray()
        val encrypted = try { cipher.encrypt(plain) } finally { plain.fill(0) }
        vaultFile.parentFile?.mkdirs()
        val tmp = File(vaultFile.parentFile, "${vaultFile.name}.tmp")
        tmp.writeBytes(encrypted)
        if (!tmp.renameTo(vaultFile)) {
            vaultFile.writeBytes(encrypted)
            tmp.delete()
        }
    }
}