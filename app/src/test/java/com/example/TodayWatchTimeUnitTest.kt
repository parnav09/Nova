package com.example

import com.example.domain.NovaTextUtils
import com.example.domain.TodayWatchTimeEngine
import com.example.domain.WatchTimeLogEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TodayWatchTimeUnitTest {

    private fun epochMs(
        year: Int,
        month1Based: Int,
        day: Int,
        hour: Int,
        minute: Int,
        tz: TimeZone
    ): Long {
        val cal = Calendar.getInstance(tz)
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, month1Based - 1)
        cal.set(Calendar.DAY_OF_MONTH, day)
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun singlePlusOneAndBulkJumpAndCompletionAndMovie_sumAccurately() {
        val tz = TimeZone.getTimeZone("America/Los_Angeles")
        val today = epochMs(2026, 12, 20, 14, 0, tz)
        val todayKey = NovaTextUtils.localDayKey(today, tz)

        val logs = listOf(
            // Single +1 anime episode (24 min)
            WatchTimeLogEntry("anime", delta = 1, runtimeMin = 24, kind = "live", atUtc = today),
            // Bulk jump Ep 2 -> Ep 7 (5 newly watched episodes * 24 min = 120 min)
            WatchTimeLogEntry("anime", delta = 5, runtimeMin = 24, kind = "live", atUtc = today + 1000),
            // Legacy catchup row from earlier bulk update today should also count
            WatchTimeLogEntry("series", delta = 4, runtimeMin = 45, kind = "catchup", atUtc = today + 2000),
            // Remaining unwatched episodes when completing 8/12 -> 12/12 (4 * 24 = 96 min)
            WatchTimeLogEntry("anime", delta = 4, runtimeMin = 24, kind = "live", atUtc = today + 3000),
            // Full movie completion (125 min)
            WatchTimeLogEntry("movie", delta = 125, runtimeMin = 1, kind = "live", atUtc = today + 4000)
        )

        val totalToday = TodayWatchTimeEngine.computeTodayWatchMinutes(logs, todayKey, tz)
        assertEquals(24 + 120 + 180 + 96 + 125, totalToday)
    }

    @Test
    fun decrementAndUndo_subtractAndClampAtZero() {
        val tz = TimeZone.getTimeZone("UTC")
        val today = epochMs(2026, 12, 20, 10, 0, tz)
        val todayKey = NovaTextUtils.localDayKey(today, tz)

        val normalLogs = listOf(
            WatchTimeLogEntry("anime", delta = 3, runtimeMin = 24, kind = "live", atUtc = today),
            WatchTimeLogEntry("anime", delta = -1, runtimeMin = 24, kind = "correction", atUtc = today + 500)
        )
        assertEquals(48, TodayWatchTimeEngine.computeTodayWatchMinutes(normalLogs, todayKey, tz))

        // Decrementing beyond today's logged amount clamps cleanly at 0 (never negative)
        val overCorrectedLogs = listOf(
            WatchTimeLogEntry("anime", delta = -2, runtimeMin = 24, kind = "correction", atUtc = today)
        )
        assertEquals(0, TodayWatchTimeEngine.computeTodayWatchMinutes(overCorrectedLogs, todayKey, tz))
    }

    @Test
    fun initialImportAndManga_excludedFromTodayWatchMinutes() {
        val tz = TimeZone.getTimeZone("UTC")
        val today = epochMs(2026, 12, 20, 12, 0, tz)
        val todayKey = NovaTextUtils.localDayKey(today, tz)

        val logs = listOf(
            // Importing One Piece at Ep 1000 must not blow up Today's Minutes
            WatchTimeLogEntry("anime", delta = 1000, runtimeMin = 24, kind = TodayWatchTimeEngine.INITIAL_IMPORT_KIND, atUtc = today),
            // Manga reading is tracked separately from Today's Watch Time
            WatchTimeLogEntry("manga", delta = 15, runtimeMin = 10, kind = "live", atUtc = today),
            // Actual movie watched today counts
            WatchTimeLogEntry("movie", delta = 95, runtimeMin = 1, kind = "live", atUtc = today)
        )
        assertEquals(95, TodayWatchTimeEngine.computeTodayWatchMinutes(logs, todayKey, tz))
    }

    @Test
    fun missingRuntime_usesSensibleDefaults() {
        assertEquals(24, TodayWatchTimeEngine.safeRuntimeMinutes("anime", 0))
        assertEquals(45, TodayWatchTimeEngine.safeRuntimeMinutes("series", -5))
        assertEquals(TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN, TodayWatchTimeEngine.safeRuntimeMinutes("movie", 0))
        assertEquals(10, TodayWatchTimeEngine.safeRuntimeMinutes("manga", 0))
        assertEquals(52, TodayWatchTimeEngine.safeRuntimeMinutes("series", 52))

        val tz = TimeZone.getTimeZone("UTC")
        val today = epochMs(2026, 12, 20, 12, 0, tz)
        val todayKey = NovaTextUtils.localDayKey(today, tz)
        val logs = listOf(
            WatchTimeLogEntry("anime", delta = 2, runtimeMin = 0, kind = "live", atUtc = today),
            WatchTimeLogEntry("series", delta = 1, runtimeMin = 0, kind = "live", atUtc = today)
        )
        assertEquals(2 * 24 + 45, TodayWatchTimeEngine.computeTodayWatchMinutes(logs, todayKey, tz))
    }

    @Test
    fun localTimezoneRollover_usesLocalMidnightNotUtc() {
        val laTz = TimeZone.getTimeZone("America/Los_Angeles")
        // 2026-12-20 23:55 PST == 2026-12-21 07:55 UTC (already next day in UTC, still Dec 20 locally!)
        val lateNightLocal = epochMs(2026, 12, 20, 23, 55, laTz)
        // 2026-12-21 00:05 PST == 2026-12-21 08:05 UTC (now Dec 21 locally)
        val afterMidnightLocal = epochMs(2026, 12, 21, 0, 5, laTz)
        // Earlier same local day: 2026-12-20 18:00 PST
        val eveningLocal = epochMs(2026, 12, 20, 18, 0, laTz)

        val dec20Key = NovaTextUtils.localDayKey(lateNightLocal, laTz)
        val dec21Key = NovaTextUtils.localDayKey(afterMidnightLocal, laTz)
        assertEquals("2026-12-20", dec20Key)
        assertEquals("2026-12-21", dec21Key)

        val logs = listOf(
            WatchTimeLogEntry("anime", delta = 2, runtimeMin = 24, kind = "live", atUtc = eveningLocal),
            WatchTimeLogEntry("movie", delta = 110, runtimeMin = 1, kind = "live", atUtc = lateNightLocal)
        )

        // At 23:55 PST both entries count on Dec 20
        assertEquals(48 + 110, TodayWatchTimeEngine.computeTodayWatchMinutes(logs, dec20Key, laTz))
        // At 00:05 PST local midnight rollover cleanly resets Today's Minutes to 0
        assertEquals(0, TodayWatchTimeEngine.computeTodayWatchMinutes(logs, dec21Key, laTz))

        // Delay until next local midnight from 23:55:00 PST should be 5 minutes (300,000 ms)
        assertEquals(300_000L, NovaTextUtils.msUntilNextLocalMidnight(lateNightLocal, laTz))
    }

    @Test
    fun computeDeltaMinutes_handlesMoviesAndEpisodes() {
        assertEquals(120, TodayWatchTimeEngine.computeDeltaMinutes("anime", 2, 7, 24))
        assertEquals(-48, TodayWatchTimeEngine.computeDeltaMinutes("anime", 7, 5, 24))
        assertEquals(90, TodayWatchTimeEngine.computeDeltaMinutes("movie", 30, 120, 120))
        assertEquals(-15, TodayWatchTimeEngine.computeDeltaMinutes("movie", 120, 105, 120))
        assertEquals(0, TodayWatchTimeEngine.computeDeltaMinutes("series", 4, 4, 45))
    }
}
