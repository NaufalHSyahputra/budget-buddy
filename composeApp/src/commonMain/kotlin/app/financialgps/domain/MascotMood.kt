package app.financialgps.domain

internal enum class MascotMood(val description: String, val speech: String) {
    HAPPY_RELAXED("Buddy looks relaxed", "You're pacing nicely! Plenty of wiggle room left until payday."),
    CAREFUL_SAVING("Buddy is watching the spending pace", "Heads up—spending is running a little hot this cycle."),
    CELEBRATING("Buddy is celebrating", "Awesome! Another money win in the books."),
    COZY_RESTING("Buddy is resting", "100% offline & private. Your money stays right on this device."),
    CURIOUS_SEARCHING("Buddy is looking around", "Let's try a different search."),
}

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
