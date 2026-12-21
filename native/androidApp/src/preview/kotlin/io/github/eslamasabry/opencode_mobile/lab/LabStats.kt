package io.github.eslamasabry.opencode_mobile.lab

internal data class Trial(
    val provider: String,
    val minutes: Int,
    val profile: String,
    val start: Long,
    val end: Long,
    val before: Int?,
    val after: Int?,
    val reset: Long?,
    val nextReset: Long?,
    val mixed: Boolean,
    val success: Boolean,
    val rating: Int?,
    val activeSeconds: Long? = null,
    val build: String = "Unknown",
    val tests: String = "Unknown",
) {
    val problem: String?
        get() =
            when {
                mixed -> "Outside activity or delayed update"
                before == null || after == null || reset == null || nextReset == null ->
                    "Missing measurement"
                end <= start || reset != nextReset || end >= reset || after > before ->
                    "Reset or inconsistent reading"
                else -> null
            }

    val points: Int?
        get() = if (problem == null) before!! - after!! else null

    fun cells(): List<Any?> =
        listOf(
            provider,
            minutes,
            profile,
            start,
            end,
            before,
            after,
            reset,
            nextReset,
            mixed,
            success,
            rating,
            points,
            activeSeconds,
            build,
            tests,
        )

    companion object {
        val headers =
            "provider,windowMinutes,profile,startEpoch,endEpoch,beforeRemaining,afterRemaining,resetEpoch,nextResetEpoch,mixed,success,rating,points,activeSeconds,build,tests"
                .split(',')
    }
}

internal fun compareTrials(rows: List<Trial>): String {
    if (rows.isEmpty()) return "No tasks recorded for this period."
    return rows
        .groupBy { Triple(it.provider, it.minutes, it.profile) }
        .map { (key, group) ->
            val measured = group.filter { it.points != null }
            val wins = measured.count { it.success }
            val spent = measured.sumOf { it.points!! }
            val hours = measured.sumOf { it.end - it.start } / 3600.0
            val active = measured.filter {
                it.activeSeconds != null && it.activeSeconds in 1..(it.end - it.start)
            }
            val activeHours = active.sumOf { it.activeSeconds!! } / 3600.0
            val activeRate =
                if (activeHours > 0) "%.2f".format(active.sumOf { it.points!! } / activeHours)
                else "—"
            val ratings = group.mapNotNull { it.rating }
            fun ratio(divisor: Double) = if (divisor > 0) "%.2f".format(spent / divisor) else "—"
            val quality = if (ratings.isEmpty()) "—" else "%.1f".format(ratings.average())
            "${key.first} · ${key.second} min · ${key.third}\n" +
                "${group.size} tasks · ${group.size-measured.size} excluded · $wins measured wins\n" +
                "${ratio(wins.toDouble())} pp/win · ${ratio(hours)} pp/wall hour\n$activeRate pp/active hour (n=${active.size}) · $quality/5 rated (n=${ratings.size})"
        }
        .joinToString("\n\n")
}
