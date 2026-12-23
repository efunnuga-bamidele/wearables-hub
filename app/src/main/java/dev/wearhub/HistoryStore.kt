package dev.wearhub

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Saved readings, in this app's private storage on the phone. Other apps can't open it, it isn't
 * backed up, and uninstalling the app deletes it. Times are the wearer's local time, as text.
 * Blocking: use from a background thread.
 */
class HistoryStore(context: Context, name: String? = "history.db") : SQLiteOpenHelper(context, name, null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sample (source TEXT NOT NULL, measure TEXT NOT NULL, time TEXT NOT NULL, " +
            "value INTEGER NOT NULL, PRIMARY KEY (measure, time, source)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE steps (day TEXT NOT NULL, source TEXT NOT NULL, steps INTEGER NOT NULL, " +
            "metres INTEGER NOT NULL, PRIMARY KEY (day, source)) WITHOUT ROWID")
        createSleep(db)
    }

    private fun createSleep(db: SQLiteDatabase) = db.execSQL("CREATE TABLE sleep (source TEXT NOT NULL, " +
        "start TEXT NOT NULL, finish TEXT NOT NULL, minutes INTEGER NOT NULL, PRIMARY KEY (start, source)) WITHOUT ROWID")

    /** Version 1 (app 1.4.0) kept the band's sleep only. */
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) {
            db.execSQL("ALTER TABLE sleep RENAME TO sleep_1")
            createSleep(db)
            db.execSQL("INSERT INTO sleep SELECT 'BAND', start, finish, minutes FROM sleep_1")
            db.execSQL("DROP TABLE sleep_1")
        }
    }

    private fun transaction(work: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            work(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addSamples(source: Source, items: List<Sample>) = transaction { db ->
        items.filter { !it.live }.forEach {
            db.replaceOrThrow("sample", null, ContentValues().apply {
                put("source", source.name)
                put("measure", it.measure.name)
                put("time", it.time.key())
                put("value", it.value)
            })
        }
    }

    /** Totals only grow during a day, so a smaller late answer never replaces a bigger one. */
    fun addSteps(source: Source, day: LocalDate, steps: Int, metres: Int) = transaction { db ->
        val old = db.rawQuery("SELECT steps FROM steps WHERE day = ? AND source = ?", arrayOf("$day", source.name))
            .use { if (it.moveToFirst()) it.getInt(0) else -1 }
        if (steps > old) db.replaceOrThrow("steps", null, ContentValues().apply {
            put("day", "$day")
            put("source", source.name)
            put("steps", steps)
            put("metres", metres)
        })
    }

    fun addSleep(source: Source, s: BandReading.Sleep) = transaction { db ->
        db.replaceOrThrow("sleep", null, ContentValues().apply {
            put("source", source.name)
            put("start", s.start.key())
            put("finish", s.end.key())
            put("minutes", s.asleep.toMinutes())
        })
    }

    private fun <T> rows(sql: String, vararg args: String, read: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, args).use { c -> buildList { while (c.moveToNext()) add(read(c)) } }

    fun samples(source: Source, measure: Measure, day: LocalDate): List<Sample> = rows(
        "SELECT time, value FROM sample WHERE measure = ? AND source = ? AND time >= ? AND time < ? ORDER BY time",
        measure.name, source.name, "$day", "${day.plusDays(1)}",
    ) { Sample(measure, LocalDateTime.parse(it.getString(0)), it.getInt(1), false) }

    fun ranges(source: Source, measure: Measure, first: LocalDate, last: LocalDate): List<DayRange> = rows(
        "SELECT substr(time, 1, 10) AS day, min(value), avg(value), max(value) FROM sample " +
            "WHERE measure = ? AND source = ? AND time >= ? AND time < ? GROUP BY day ORDER BY day",
        measure.name, source.name, "$first", "${last.plusDays(1)}",
    ) { DayRange(LocalDate.parse(it.getString(0)), source, it.getInt(1), Math.round(it.getDouble(2)).toInt(), it.getInt(3)) }

    fun steps(first: LocalDate, last: LocalDate): List<DayTotal> = rows(
        "SELECT day, source, steps FROM steps WHERE day BETWEEN ? AND ? ORDER BY day, source", "$first", "$last",
    ) { DayTotal(LocalDate.parse(it.getString(0)), Source.valueOf(it.getString(1)), it.getInt(2)) }

    /** Minutes asleep, counted on the day the sleep ended. */
    fun sleep(first: LocalDate, last: LocalDate): List<DayTotal> = rows(
        "SELECT substr(finish, 1, 10) AS day, source, sum(minutes) FROM sleep WHERE finish >= ? AND finish < ? GROUP BY day, source ORDER BY day, source",
        "$first", "${last.plusDays(1)}",
    ) { DayTotal(LocalDate.parse(it.getString(0)), Source.valueOf(it.getString(1)), it.getInt(2)) }

    /** Sleep that ended on [day]. */
    fun nights(day: LocalDate): List<Pair<Source, BandReading.Sleep>> = rows(
        "SELECT source, start, finish, minutes FROM sleep WHERE finish >= ? AND finish < ? ORDER BY start", "$day", "${day.plusDays(1)}",
    ) {
        Source.valueOf(it.getString(0)) to BandReading.Sleep(LocalDateTime.parse(it.getString(1)),
            LocalDateTime.parse(it.getString(2)), Duration.ofMinutes(it.getLong(3)))
    }

    fun count(): Int = rows("SELECT (SELECT count(*) FROM sample) + (SELECT count(*) FROM steps) + (SELECT count(*) FROM sleep)") {
        it.getInt(0)
    }.first()

    fun exportCsv(write: (String) -> Unit) {
        write(Csv.HEADER + "\n")
        readableDatabase.rawQuery("SELECT source, measure, time, value FROM sample ORDER BY time, measure", null).use { c ->
            while (c.moveToNext()) {
                val m = Measure.valueOf(c.getString(1))
                write(Csv.line(Source.valueOf(c.getString(0)), m.label, c.getString(2), "", c.getInt(3), m.unit) + "\n")
            }
        }
        rows("SELECT source, day, steps, metres FROM steps ORDER BY day, source") {
            val s = Source.valueOf(it.getString(0))
            Csv.line(s, "Steps", it.getString(1), "", it.getInt(2), "steps") + "\n" +
                Csv.line(s, "Distance", it.getString(1), "", it.getInt(3), "m") + "\n"
        }.forEach(write)
        rows("SELECT source, start, finish, minutes FROM sleep ORDER BY start") {
            Csv.line(Source.valueOf(it.getString(0)), "Sleep", it.getString(1), it.getString(2), it.getInt(3), "min") + "\n"
        }.forEach(write)
    }

    fun deleteAll() = transaction { db -> listOf("sample", "steps", "sleep").forEach { db.delete(it, null, null) } }
}
