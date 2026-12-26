package ir.brouzb.bzip.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PasswordVaultRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testCipher = object : VaultCipher {
        override fun encrypt(plain: ByteArray): ByteArray = plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun decrypt(encrypted: ByteArray): ByteArray = encrypted.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }

    @Test
    fun ranksByFrequencyAndPreservesManualZeroUseAndDeduplicatesBuiltIns() {
        var now = 1000L
        val file = tempFolder.newFile("SmartPasswordVault.dat").apply { delete() }
        val repo = PasswordVaultRepository(file, testCipher) { now++ }

        repo.addManual("custom-zero")
        repo.recordSuccess("soft98.ir")
        repo.recordSuccess("alpha")
        repo.recordSuccess("alpha")

        val reloaded = PasswordVaultRepository(file, testCipher) { now++ }
        val user = reloaded.getUserEntries()
        assertEquals(listOf("alpha", "soft98.ir", "custom-zero"), user.map { it.password })
        assertEquals(0L, user.last().useCount)
        assertTrue(user.last().isManual)

        val candidates = reloaded.getRankedCandidates()
        // 3 user entries + (30 built-ins - 1 duplicate "soft98.ir") = 32
        assertEquals(32, candidates.size)
        assertEquals(1, candidates.count { it.password == "soft98.ir" })
    }
}