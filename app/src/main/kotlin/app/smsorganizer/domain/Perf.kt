package app.smsorganizer.domain

/**
 * How hard the app (and its AI manager) may work. Chosen by you, with a device check that recommends a starting point.
 * VERY_LITE turns every optional background job off; the app still receives, shows, sends and sorts by rules.
 */
enum class PerfMode(val label: String, val blurb: String) {
    VERY_LITE("Very lite", "No AI at all and no background work. Rules, people and what you taught it still sort. Short lists, fewest animations. For very slow phones."),
    LITE("Lite", "Built-in keyword AI only, small batches, only while the phone is idle. For slower phones."),
    NORMAL("Normal", "Keyword AI plus your on-device model or API when set up. Medium batches, mostly while idle."),
    HEAVY("Full", "Biggest batches, may run any time. Can slow the phone while it works."),
}

/** Every number the app tunes by mode lives here, so the modes are easy to check and to change. */
data class PerfProfile(
    /** Run the offline keyword AI the moment a message arrives (cheap). */
    val keywordAiOnArrival: Boolean,
    /** Allow the background AI review at all. */
    val backgroundReview: Boolean,
    /** Allow loading an imported on-device model or calling an API. */
    val modelAllowed: Boolean,
    /** Messages reviewed per background run. */
    val batchSize: Int,
    /** Pause between two messages in a run, so the CPU is never pinned. */
    val pauseMs: Long,
    /** Hard time limit for one background run. */
    val runBudgetMs: Long,
    /** Rows a list loads at once. 0 = no limit. */
    val listLimit: Int,
    /** Message preview lines in lists. */
    val previewLines: Int,
    /** How many of the newest messages are re-sorted automatically after a setting change. 0 = all. */
    val autoResortLimit: Int,
    /** Look up contact names for senders. */
    val contactNames: Boolean,
    /** Free the on-device model from RAM when a run ends. */
    val releaseModelAfterRun: Boolean,
    /** Default for "run only while idle". */
    val idleByDefault: Boolean,
)

object Perf {
    fun profile(m: PerfMode): PerfProfile = when (m) {
        PerfMode.VERY_LITE -> PerfProfile(false, false, false, 0, 0, 0, 120, 1, 300, false, true, true)
        PerfMode.LITE -> PerfProfile(true, true, false, 10, 400, 15_000, 300, 2, 1500, true, true, true)
        PerfMode.NORMAL -> PerfProfile(true, true, true, 25, 150, 45_000, 0, 2, 0, true, true, true)
        PerfMode.HEAVY -> PerfProfile(true, true, true, 100, 0, 120_000, 0, 3, 0, true, false, false)
    }

    /** Pure so it can be tested; the Android side feeds it real numbers (see ai/DeviceCheck). */
    fun recommend(ramMb: Long, cores: Int, lowRamFlag: Boolean, sdk: Int): PerfMode = when {
        lowRamFlag || ramMb < 2_000 || cores <= 4 && ramMb < 3_000 -> PerfMode.VERY_LITE
        ramMb < 4_000 || cores <= 4 || sdk < 28 -> PerfMode.LITE
        ramMb >= 8_000 && cores >= 8 -> PerfMode.HEAVY
        else -> PerfMode.NORMAL
    }
}
