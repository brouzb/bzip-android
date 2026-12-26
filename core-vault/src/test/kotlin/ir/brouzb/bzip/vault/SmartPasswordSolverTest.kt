package ir.brouzb.bzip.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SmartPasswordSolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val xorCipher = object : VaultCipher {
        override fun encrypt(plain: ByteArray): ByteArray = plain.map { (it.toInt() xor 0x3C).toByte() }.toByteArray()
        override fun decrypt(encrypted: ByteArray): ByteArray = encrypted.map { (it.toInt() xor 0x3C).toByte() }.toByteArray()
    }

    @Test
    fun solvesBuiltInPasswordAndRecordsOnlyOnSuccess() {
        val file = tempFolder.newFile("vault.dat").apply { delete() }
        val repo = PasswordVaultRepository(file, xorCipher)
        val solver = SmartPasswordSolver(repo)

        val result = solver.solve { candidate ->
            if (candidate == "soft98.ir") PasswordProbeOutcome.MATCHED else PasswordProbeOutcome.WRONG
        }

        assertTrue(result is VaultSolveResult.Solved)
        assertEquals("soft98.ir", (result as VaultSolveResult.Solved).password)
        val saved = repo.getUserEntries()
        assertEquals(1, saved.size)
        assertEquals("soft98.ir", saved.first().password)
        assertEquals(1L, saved.first().useCount)
    }

    @Test
    fun enforcesTimeoutAndNeverSavesFailedPasswords() {
        var fakeClock = 0L
        val file = tempFolder.newFile("vault2.dat").apply { delete() }
        val repo = PasswordVaultRepository(file, xorCipher) { fakeClock }
        val solver = SmartPasswordSolver(repo) { fakeClock }

        val result = solver.solve(timeoutSeconds = 5) {
            fakeClock += 2000L
            PasswordProbeOutcome.WRONG
        }

        assertTrue(result is VaultSolveResult.Exhausted)
        val ex = result as VaultSolveResult.Exhausted
        assertTrue(ex.timedOut)
        assertEquals(3, ex.checkedCount)
        assertTrue(repo.getUserEntries().isEmpty())
    }
}