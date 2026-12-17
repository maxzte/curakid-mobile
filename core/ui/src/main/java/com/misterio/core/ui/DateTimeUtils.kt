package com.misterio.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateTimeUtils {
    private fun formatter(pattern: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(pattern, Locale.getDefault())

    fun formatDateTime(dateTime: LocalDateTime): String =
        dateTime.format(formatter("d MMMM yyyy, HH:mm"))

    fun formatCompactDateTime(dateTime: LocalDateTime): String =
        dateTime.format(formatter("dd.MM.yyyy HH:mm"))

    fun formatDate(date: LocalDate): String =
        date.format(formatter("d MMMM yyyy"))

    fun formatMediumDate(date: LocalDate): String =
        date.format(formatter("dd MMM yyyy"))

    fun formatDayMonth(date: LocalDate): String =
        date.format(formatter("d MMMM"))

    fun formatShortDate(date: LocalDate): String =
        date.format(formatter("dd.MM.yyyy"))

    fun formatMonthYear(yearMonth: YearMonth): String {
        val locale = Locale.getDefault()
        return yearMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(locale) else it.toString()
        }
    }

    fun formatMonthYear(date: LocalDate): String {
        val locale = Locale.getDefault()
        return date.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(locale) else it.toString()
        }
    }

    /**
     * Formats child age in a human-friendly format (e.g., "3 міс 12 дн" or "3 mo 12 d").
     */
    fun formatAgeDetailed(
        months: Int,
        days: Int,
        monthsUnit: String = "mo",
        daysUnit: String = "d"
    ): String {
        return if (months > 0) {
            if (days > 0) "$months $monthsUnit $days $daysUnit" else "$months $monthsUnit"
        } else {
            "$days $daysUnit"
        }
    }

    /**
     * Formats total days into months and days (approximating 30 days per month).
     */
    fun formatAgeDetailed(
        totalDays: Int,
        monthsUnit: String = "mo",
        daysUnit: String = "d"
    ): String {
        if (totalDays <= 0) return "0 $daysUnit"
        val months = totalDays / 30
        val remainingDays = totalDays % 30
        return formatAgeDetailed(months, remainingDays, monthsUnit, daysUnit)
    }

    @Composable
    fun formatAgeDetailedLocalized(months: Int, days: Int): String = formatAgeDetailed(
        months = months,
        days = days,
        monthsUnit = stringResource(R.string.unit_months_short),
        daysUnit = stringResource(R.string.unit_days_short)
    )

    @Composable
    fun formatAgeDetailedLocalized(totalDays: Int): String = formatAgeDetailed(
        totalDays = totalDays,
        monthsUnit = stringResource(R.string.unit_months_short),
        daysUnit = stringResource(R.string.unit_days_short)
    )
}

fun LocalDateTime.toFormatted(): String = DateTimeUtils.formatDateTime(this)
fun LocalDateTime.toCompactFormatted(): String = DateTimeUtils.formatCompactDateTime(this)
fun LocalDateTime.toFormattedDate(): String = DateTimeUtils.formatDate(this.toLocalDate())
fun LocalDate.toFormatted(): String = DateTimeUtils.formatDate(this)
fun LocalDate.toMediumDate(): String = DateTimeUtils.formatMediumDate(this)
fun LocalDate.toDayMonth(): String = DateTimeUtils.formatDayMonth(this)
fun LocalDate.toShortDate(): String = DateTimeUtils.formatShortDate(this)
fun LocalDate.toMonthYear(): String = DateTimeUtils.formatMonthYear(this)
fun YearMonth.toMonthYear(): String = DateTimeUtils.formatMonthYear(this)
