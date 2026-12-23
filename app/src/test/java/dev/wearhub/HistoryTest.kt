package dev.wearhub

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** All readings here are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HistoryTest {
    private lateinit var store: HistoryStore
    private val day = LocalDate.of(2026, 1, 2)
    private fun s(at: LocalDateTime, v: Int, live: Boolean = false) = Sample(Measure.HEART, at, v, live)

    @Before fun open() { store = HistoryStore(ApplicationProvider.getApplicationContext(), null) }
    @After fun close() = store.close()

    @Test fun savesOncePerMomentAndSkipsLiveReadings() {
        val items = listOf(s(day.atTime(3, 0), 60), s(day.atTime(3, 10), 64), s(day.atTime(3, 11), 99, live = true))
        store.addSamples(Source.BAND, items)
        store.addSamples(Source.BAND, items)
        assertEquals(items.take(2), store.samples(Source.BAND, Measure.HEART, day))
        assertEquals(2, store.count())
    }

    @Test fun midnightBelongsToTheNewDay() {
        store.addSamples(Source.BAND, listOf(s(day.atTime(23, 59, 59), 60), s(day.plusDays(1).atStartOfDay(), 70)))
        assertEquals(listOf(60), store.samples(Source.BAND, Measure.HEART, day).map { it.value })
        assertEquals(listOf(70), store.samples(Source.BAND, Measure.HEART, day.plusDays(1)).map { it.value })
    }

    @Test fun dailyRangesKeepTheDevicesApart() {
        store.addSamples(Source.BAND, listOf(s(day.atTime(1, 0), 50), s(day.atTime(2, 0), 71)))
        store.addSamples(Source.RING, listOf(s(day.atTime(2, 30), 180)))
        assertEquals(listOf(DayRange(day, Source.BAND, 50, 61, 71)), store.ranges(Source.BAND, Measure.HEART, day.minusDays(6), day))
        assertEquals(listOf(DayRange(day, Source.RING, 180, 180, 180)), store.ranges(Source.RING, Measure.HEART, day.minusDays(6), day))
    }

    @Test fun keepsEachDevicesSleepForTheSameNight() {
        val night = BandReading.Sleep(day.minusDays(1).atTime(23, 0), day.atTime(7, 0), Duration.ofMinutes(410))
        store.addSleep(Source.BAND, night)
        store.addSleep(Source.RING, night.copy(asleep = Duration.ofMinutes(395)))
        assertEquals(listOf(Source.BAND to night, Source.RING to night.copy(asleep = Duration.ofMinutes(395))), store.nights(day))
        assertEquals(listOf(DayTotal(day, Source.BAND, 410), DayTotal(day, Source.RING, 395)), store.sleep(day, day))
    }

    @Test fun keepsSleepSavedByVersion1_4() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("old.db").apply { parentFile!!.mkdirs() }, null).use { db ->
            db.execSQL("CREATE TABLE sleep (start TEXT NOT NULL PRIMARY KEY, finish TEXT NOT NULL, minutes INTEGER NOT NULL) WITHOUT ROWID")
            db.execSQL("INSERT INTO sleep VALUES ('2026-01-01T23:00:00', '2026-01-02T07:00:00', 410)")
            db.version = 1
        }
        HistoryStore(context, "old.db").use { old ->
            assertEquals(listOf(Source.BAND to BandReading.Sleep(day.minusDays(1).atTime(23, 0), day.atTime(7, 0), Duration.ofMinutes(410))), old.nights(day))
        }
    }

    @Test fun stepsNeverGoDownWithinADay() {
        store.addSteps(Source.BAND, day, 900, 600)
        store.addSteps(Source.BAND, day, 100, 70)
        store.addSteps(Source.RING, day, 850, 580)
        assertEquals(listOf(DayTotal(day, Source.BAND, 900), DayTotal(day, Source.RING, 850)), store.steps(day, day))
    }

    @Test fun sleepCountsOnTheDayItEnds() {
        store.addSleep(Source.BAND, BandReading.Sleep(day.atTime(23, 0), day.plusDays(1).atTime(6, 0), Duration.ofMinutes(400)))
        assertEquals(emptyList<DayTotal>(), store.sleep(day, day))
        assertEquals(400, store.sleep(day.plusDays(1), day.plusDays(1)).single().value)
    }

    @Test fun exportsEverythingThenDeletesIt() {
        store.addSamples(Source.BAND, listOf(s(day.atTime(3, 0), 60)))
        store.addSteps(Source.RING, day, 850, 580)
        store.addSleep(Source.BAND, BandReading.Sleep(day.atTime(1, 0), day.atTime(6, 0), Duration.ofMinutes(290)))
        val csv = StringBuilder().also { out -> store.exportCsv { out.append(it) } }.toString()
        assertEquals(listOf(
            "source,reading,start,end,value,unit",
            "Band,Heart rate,2026-01-02T03:00:00,,60,bpm",
            "Ring,Steps,2026-01-02,,850,steps",
            "Ring,Distance,2026-01-02,,580,m",
            "Band,Sleep,2026-01-02T01:00:00,2026-01-02T06:00:00,290,min",
        ), csv.trim().lines())
        store.deleteAll()
        assertEquals(0, store.count())
    }

    @Test fun periodsAndScales() {
        assertEquals(LocalDate.of(2025, 12, 27), Span.WEEK.firstDay(day))
        assertEquals(listOf(1, 5, 10, 1000, 2000), listOf(0, 3, 7, 999, 1001).map(::niceTop))
        assertEquals("6h 5m", hoursMinutes(365))
    }
}
