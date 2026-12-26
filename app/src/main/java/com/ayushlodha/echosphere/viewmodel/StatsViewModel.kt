package com.ayushlodha.echosphere.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.ayushlodha.echosphere.data.local.AppDatabase
import com.ayushlodha.echosphere.data.local.ListeningSummary
import com.ayushlodha.echosphere.data.local.PlaylistStats
import com.ayushlodha.echosphere.data.local.SongStats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class StatsPeriod(val label: String) {
    WEEK("Week"),
    MONTH("Month"),
    YEAR("Year"),
    ALL_TIME("All time")
}

// The time span shown on screen, from (included) to (excluded), in ms.
data class StatsRange(
    val period: StatsPeriod,
    val label: String,
    val from: Long,
    val to: Long,
    val isLatest: Boolean
)

// stepsBack = 0 is this week, month or year, 1 is the one before it, and so on.
fun statsRange(
    period: StatsPeriod,
    stepsBack: Int,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): StatsRange {
    fun millis(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()

    return when (period) {
        StatsPeriod.WEEK -> {
            // Weeks start on Monday.
            val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .minusWeeks(stepsBack.toLong())
            val format = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
            val label = "${start.format(format)} to ${start.plusDays(6).format(format)}"
            StatsRange(period, label, millis(start), millis(start.plusWeeks(1)), stepsBack == 0)
        }
        StatsPeriod.MONTH -> {
            val start = today.withDayOfMonth(1).minusMonths(stepsBack.toLong())
            val label = start.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
            StatsRange(period, label, millis(start), millis(start.plusMonths(1)), stepsBack == 0)
        }
        StatsPeriod.YEAR -> {
            val start = today.withDayOfYear(1).minusYears(stepsBack.toLong())
            StatsRange(period, "${start.year}", millis(start), millis(start.plusYears(1)), stepsBack == 0)
        }
        StatsPeriod.ALL_TIME -> StatsRange(period, "All time", 0L, Long.MAX_VALUE, true)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = AppDatabase.getInstance(application).statsDao()

    private var period = StatsPeriod.MONTH
    private var stepsBack = 0

    private val _range = MutableStateFlow(statsRange(period, stepsBack))
    val range: StateFlow<StatsRange> = _range.asStateFlow()

    // Whenever the range changes, switch to the queries for the new one.
    val summary: Flow<ListeningSummary> = _range.flatMapLatest { dao.getSummary(it.from, it.to) }
    val topSongs: Flow<List<SongStats>> = _range.flatMapLatest { dao.getTopSongs(it.from, it.to) }
    val topPlaylist: Flow<PlaylistStats?> = _range.flatMapLatest { dao.getTopPlaylist(it.from, it.to) }

    fun selectPeriod(newPeriod: StatsPeriod) {
        period = newPeriod
        stepsBack = 0
        refresh()
    }

    fun showPrevious() {
        if (period == StatsPeriod.ALL_TIME) return
        stepsBack++
        refresh()
    }

    fun showNext() {
        if (stepsBack == 0) return
        stepsBack--
        refresh()
    }

    // Works out the dates again, in case a new month started while the app was open.
    fun refresh() {
        _range.value = statsRange(period, stepsBack)
    }
}