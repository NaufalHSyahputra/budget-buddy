package app.financialgps.domain

internal enum class MascotMood { HAPPY_RELAXED, CAREFUL_SAVING, CELEBRATING, COZY_RESTING }

internal object MascotMoodResolver {
    fun resolve(
        todaySpending: Long,
        remainingAllowance: Long,
        initialAllowance: Long,
        onTrack: Boolean,
        celebrating: Boolean = false,
        empty: Boolean = false,
    ): MascotMood = when {
        celebrating -> MascotMood.CELEBRATING
        empty -> MascotMood.COZY_RESTING
        !onTrack || todaySpending > remainingAllowance ||
            (initialAllowance > 0 && remainingAllowance <= (initialAllowance - 1) / 4) -> MascotMood.CAREFUL_SAVING
        else -> MascotMood.HAPPY_RELAXED
    }
}

internal fun reachedSavingsTarget(before: Long, after: Long, target: Long?): Boolean =
    target != null && before < target && after >= target

internal fun clearedCreditBalance(before: Long?, after: Long?): Boolean =
    before != null && before < 0L && after == 0L
