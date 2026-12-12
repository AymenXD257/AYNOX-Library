package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.AppPreferences
import com.example.data.local.DownloadedBookEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.ReadingStatus
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReadingDashboardStats(
  val totalMinutes: Int = 0,
  val todayMinutes: Int = 0,
  val todayPages: Int = 0,
  val weeklyAvgMinutes: Int = 0,
  val peakHour: Int = 0,
  val peakHourMinutes: Int = 0,
  val minutesByHour: List<Int> = List(24) { 0 },
  val dailyActivityLast42Days: List<Int> = List(42) { 0 },
  val booksCompleted: Int = 0,
  val booksStarted: Int = 0,
  val totalPagesOrChapters: Int = 0,
  val uniqueAuthorsCount: Int = 0,
  val avgPagesPerHour: Float = 0f,
  val currentStreakDays: Int = 0,
  val dailyGoalMinutes: Int = 20,
  val dailyGoalPages: Int = 15,
  val monthlyGoalBooks: Int = 2,
  val monthlyCompletedBooks: Int = 0,
) {
  companion object {
    fun compute(
      sessions: List<ReadingSessionEntity>,
      downloaded: List<DownloadedBookEntity>,
      prefs: AppPreferences,
      nowMs: Long = System.currentTimeMillis(),
    ): ReadingDashboardStats {
      val totalSec = sessions.sumOf { it.durationSeconds }
      val totalMinutes = totalSec / 60
      val totalPages = sessions.sumOf { it.pagesOrChaptersRead }

      val cal = Calendar.getInstance()
      val startOfToday = dayStartMs(cal, nowMs, 0)
      val todaySessions = sessions.filter { it.startedAt >= startOfToday }
      val todayMinutes = todaySessions.sumOf { it.durationSeconds } / 60
      val todayPages = todaySessions.sumOf { it.pagesOrChaptersRead }

      val hourBuckets = IntArray(24)
      sessions.forEach { s ->
        cal.timeInMillis = s.startedAt
        val h = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
        hourBuckets[h] += (s.durationSeconds / 60).coerceAtLeast(1)
      }
      var peakHour = 0
      var peakMinutes = 0
      hourBuckets.forEachIndexed { idx, mins ->
        if (mins > peakMinutes) {
          peakMinutes = mins
          peakHour = idx
        }
      }

      // 42-day calendar grid (6 weeks)
      val dayCounts = MutableList(42) { 0 }
      val activeDaySet = HashSet<Long>(sessions.size.coerceAtLeast(8))
      sessions.forEach { s ->
        val dayStart = dayStartMs(cal, s.startedAt, 0)
        activeDaySet += dayStart
        val diffDays = ((startOfToday - dayStart) / 86_400_000L).toInt()
        if (diffDays in 0..41) {
          val index = 41 - diffDays
          dayCounts[index] += (s.durationSeconds / 60).coerceAtLeast(1)
        }
      }

      // Current streak (consecutive days ending today or yesterday)
      var streak = 0
      var probeOffset = if (startOfToday in activeDaySet) 0 else 1
      while (probeOffset <= 365) {
        val d = dayStartMs(cal, nowMs, -probeOffset)
        if (d in activeDaySet) {
          streak++
          probeOffset++
        } else {
          break
        }
      }

      val completed = downloaded.count { it.statusEnum == ReadingStatus.FINISHED || it.progressPercent >= 0.98f }
      val started = downloaded.count { it.lastReadAt > 0L || it.progressPercent > 0f }
      val authors =
        (downloaded.filter { !it.isImported }.flatMap { it.authors.split(",") } + sessions.map { it.author })
          .map { it.trim() }
          .filter { it.isNotBlank() && !it.contains("Local Device", ignoreCase = true) }
          .distinct()
          .size

      val monthStart =
        Calendar.getInstance().apply {
          timeInMillis = nowMs
          set(Calendar.DAY_OF_MONTH, 1)
          set(Calendar.HOUR_OF_DAY, 0)
          set(Calendar.MINUTE, 0)
          set(Calendar.SECOND, 0)
          set(Calendar.MILLISECOND, 0)
        }.timeInMillis

      val monthlyCompleted =
        downloaded.count {
          (it.statusEnum == ReadingStatus.FINISHED || it.progressPercent >= 0.98f) &&
            it.lastReadAt >= monthStart
        }

      val weeklyAvg = if (sessions.isEmpty()) 0 else (totalMinutes / 1).coerceAtLeast(todayMinutes)
      val avgSpeed =
        if (totalSec >= 60) (totalPages * 3600f) / totalSec.toFloat()
        else totalPages.toFloat()

      return ReadingDashboardStats(
        totalMinutes = totalMinutes,
        todayMinutes = todayMinutes,
        todayPages = todayPages,
        weeklyAvgMinutes = weeklyAvg,
        peakHour = peakHour,
        peakHourMinutes = peakMinutes,
        minutesByHour = hourBuckets.toList(),
        dailyActivityLast42Days = dayCounts,
        booksCompleted = completed,
        booksStarted = started,
        totalPagesOrChapters = totalPages,
        uniqueAuthorsCount = authors,
        avgPagesPerHour = avgSpeed,
        currentStreakDays = streak,
        dailyGoalMinutes = prefs.dailyGoalMinutes,
        dailyGoalPages = prefs.dailyGoalPages,
        monthlyGoalBooks = prefs.monthlyGoalBooks,
        monthlyCompletedBooks = monthlyCompleted,
      )
    }

    private fun dayStartMs(cal: Calendar, baseMs: Long, dayOffset: Int): Long {
      cal.timeInMillis = baseMs
      if (dayOffset != 0) cal.add(Calendar.DAY_OF_YEAR, dayOffset)
      cal.set(Calendar.HOUR_OF_DAY, 0)
      cal.set(Calendar.MINUTE, 0)
      cal.set(Calendar.SECOND, 0)
      cal.set(Calendar.MILLISECOND, 0)
      return cal.timeInMillis
    }
  }
}

class DashboardViewModel(
  private val container: AppContainer,
) : ViewModel() {

  private val collectionsRepo = container.collectionsRepository
  private val downloadRepo = container.downloadRepository
  private val prefs = container.preferencesStore
  private val statsScope = CoroutineScope(viewModelScope.coroutineContext + Dispatchers.Default)

  val stats: StateFlow<ReadingDashboardStats> =
    combine(
      collectionsRepo.readingSessions,
      downloadRepo.downloadedBooks,
      prefs.appPreferences,
    ) { sessions, downloaded, appPrefs ->
      ReadingDashboardStats.compute(sessions, downloaded, appPrefs)
    }.stateIn(statsScope, SharingStarted.WhileSubscribed(5000), ReadingDashboardStats())

  fun updateGoals(dailyMinutes: Int, dailyPages: Int, monthlyBooks: Int) {
    viewModelScope.launch {
      prefs.updateAppPreferences {
        it.copy(
          dailyGoalMinutes = dailyMinutes.coerceIn(5, 600),
          dailyGoalPages = dailyPages.coerceIn(1, 500),
          monthlyGoalBooks = monthlyBooks.coerceIn(1, 50),
        )
      }
    }
  }

  class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      DashboardViewModel(container) as T
  }
}
