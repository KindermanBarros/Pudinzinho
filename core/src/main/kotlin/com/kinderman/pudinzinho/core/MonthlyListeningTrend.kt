package com.kinderman.pudinzinho.core

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

data class MonthlyListeningPoint(
    val month: YearMonth,
    val minutes: Long?,
    val percentChange: Int?,
    val comparisonDays: Int?,
)

data class MonthlyListeningTrend(val year: Int, val months: List<MonthlyListeningPoint>) {
    companion object {
        fun from(observedMs: Map<LocalDate, Long>, today: LocalDate): MonthlyListeningTrend {
            val current = YearMonth.from(today)
            val byMonth = observedMs.entries
                .filter { (day, duration) -> day <= today && duration > 0 }
                .groupBy { YearMonth.from(it.key) }

            val months = (1..12).map { number ->
                val month = YearMonth.of(today.year, number)
                val previous = month.minusMonths(1)
                val days = if (month == current) {
                    minOf(today.dayOfMonth, previous.lengthOfMonth())
                } else null
                val fullPeriod = byMonth[month].orEmpty().sumOf { it.value }
                val comparablePeriod = byMonth[month].orEmpty()
                    .filter { days == null || it.key.dayOfMonth <= days }.sumOf { it.value }
                val previousPeriod = byMonth[previous].orEmpty()
                    .filter { days == null || it.key.dayOfMonth <= days }.sumOf { it.value }
                val change = if (comparablePeriod > 0 && previousPeriod > 0) {
                    ((comparablePeriod.toDouble() / previousPeriod - 1) * 100).roundToInt()
                } else null
                MonthlyListeningPoint(month, (fullPeriod / 60_000).takeIf { fullPeriod > 0 }, change, days)
            }
            return MonthlyListeningTrend(today.year, months)
        }
    }
}
