package ir.brouzb.bzip.vault

enum class PasswordProbeOutcome {
    MATCHED,
    WRONG,
    CANCELLED,
    ERROR
}

sealed interface VaultSolveResult {
    data class Solved(
        val password: String,
        val checkedCount: Int,
        val elapsedMillis: Long
    ) : VaultSolveResult

    data class Exhausted(
        val checkedCount: Int,
        val totalCandidates: Int,
        val timedOut: Boolean,
        val elapsedMillis: Long
    ) : VaultSolveResult

    data class Cancelled(
        val checkedCount: Int,
        val elapsedMillis: Long
    ) : VaultSolveResult
}

data class VaultSolveProgress(
    val checkedCount: Int,
    val totalCandidates: Int,
    val elapsedMillis: Long
)

class SmartPasswordSolver(
    private val repository: PasswordVaultRepository,
    private val nowMillis: () -> Long = { System.currentTimeMillis() }
) {
    fun solve(
        timeoutSeconds: Int = VaultConstants.DEFAULT_TIMEOUT_SECONDS,
        isCancelled: () -> Boolean = { false },
        onProgress: ((VaultSolveProgress) -> Unit)? = null,
        probe: (candidate: String) -> PasswordProbeOutcome
    ): VaultSolveResult {
        val candidates = repository.getRankedCandidates()
        val startMs = nowMillis()
        val clampedTimeout = timeoutSeconds.coerceIn(0, VaultConstants.MAX_TIMEOUT_SECONDS)
        val deadlineMs = if (clampedTimeout > 0) startMs + clampedTimeout * 1000L else Long.MAX_VALUE

        var checked = 0
        for (entry in candidates) {
            val now = nowMillis()
            if (isCancelled()) {
                return VaultSolveResult.Cancelled(checked, now - startMs)
            }
            if (now >= deadlineMs) {
                return VaultSolveResult.Exhausted(
                    checkedCount = checked,
                    totalCandidates = candidates.size,
                    timedOut = true,
                    elapsedMillis = now - startMs
                )
            }

            checked++
            onProgress?.invoke(VaultSolveProgress(checked, candidates.size, now - startMs))

            when (probe(entry.password)) {
                PasswordProbeOutcome.MATCHED -> {
                    repository.recordSuccess(entry.password)
                    return VaultSolveResult.Solved(entry.password, checked, nowMillis() - startMs)
                }
                PasswordProbeOutcome.CANCELLED -> {
                    return VaultSolveResult.Cancelled(checked, nowMillis() - startMs)
                }
                PasswordProbeOutcome.WRONG,
                PasswordProbeOutcome.ERROR -> Unit
            }
        }

        return VaultSolveResult.Exhausted(
            checkedCount = checked,
            totalCandidates = candidates.size,
            timedOut = false,
            elapsedMillis = nowMillis() - startMs
        )
    }
}