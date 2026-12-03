package com.stationly.core.db

import app.cash.sqldelight.TransacterImpl
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.stationly.core.platform.IosV1Restamp
import com.stationly.db.StationlyDatabase
import java.io.File
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * I12-01 (Q5): an iPhone running 1.0/1.1 updates to 1.2 and keeps everything.
 *
 * The database under test is built from `docs/ios-1.2/fixtures/schema-ios-1.1.sql`,
 * the exact DDL 1.1 shipped, stamped version 1, holding what a real phone holds:
 * boards with filters, cached departures, line status, and activity events not
 * yet sent. It is then opened the way the iOS driver opens it (see [openLikeIos]),
 * with the schema the iOS driver is given ([IosV1Restamp.wrap]).
 *
 * The other shapes are tested too: a real Android v1 database must take the
 * normal `1.sqm` path, and an August 2026 TestFlight database (activity table,
 * but older columns) must NOT be re-stamped.
 */
class IosV1RestampTest {

    private val repoRoot = File(
        System.getProperty("stationly.repoRoot")
            ?: error("stationly.repoRoot is not set — see core/build.gradle.kts testOptions"),
    )
    private val ios11Schema = File(repoRoot, "docs/ios-1.2/fixtures/schema-ios-1.1.sql")
    private val androidV1Schema = File(repoRoot, "docs/android-v2/fixtures/v1/schema-v1.sql")

    private val temporaryFiles = mutableListOf<File>()

    @AfterTest
    fun cleanUp() {
        temporaryFiles.forEach { it.delete() }
    }

    private fun driver(): SqlDriver {
        val file = File.createTempFile("restamp-${UUID.randomUUID()}", ".db")
            .also { it.delete(); temporaryFiles += it }
        return JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")
    }

    private fun SqlDriver.exec(sql: String) = execute(null, sql, 0)

    private fun SqlDriver.applyDdl(file: File) {
        file.readText()
            .lineSequence().filterNot { it.trimStart().startsWith("--") }.joinToString("\n")
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { exec(it) }
    }

    private fun SqlDriver.query(sql: String): List<List<String?>> = executeQuery(
        identifier = null,
        sql = sql,
        parameters = 0,
        mapper = { cursor ->
            val rows = mutableListOf<List<String?>>()
            while (cursor.next().value) {
                rows += (0 until 6).map { runCatching { cursor.getString(it) }.getOrNull() }
            }
            QueryResult.Value(rows.toList())
        },
    ).value

    private fun SqlDriver.userVersion(): Long = query("PRAGMA user_version").single().first()!!.toLong()

    private fun SqlDriver.tableInfo(table: String) =
        query("PRAGMA table_info($table)").map { it.take(6).joinToString("|") }

    private fun SqlDriver.tableNames() =
        query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
            .mapNotNull { it.firstOrNull() }

    private fun SqlDriver.indexNames() =
        query("SELECT name FROM sqlite_master WHERE type='index' AND sql IS NOT NULL ORDER BY name")
            .mapNotNull { it.firstOrNull() }

    private fun SqlDriver.count(table: String) =
        query("SELECT COUNT(*) FROM $table").single().first()!!.toInt()

    /**
     * Open [this] database the way SQLDelight's native driver does on iOS:
     * read `user_version`; 0 creates, lower than the schema migrates; both in
     * one transaction, which a failure rolls back; then stamp the new version.
     */
    private fun SqlDriver.openLikeIos(schema: SqlSchema<QueryResult.Value<Unit>> = IosV1Restamp.wrap(StationlyDatabase.Schema)) {
        val current = userVersion()
        if (current == schema.version) return
        val driver = this
        // A throw inside `transaction` rolls it back, as the native driver's does.
        object : TransacterImpl(driver) {}.transaction {
            if (current == 0L) schema.create(driver).value
            else schema.migrate(driver, current, schema.version).value
            driver.exec("PRAGMA user_version = ${schema.version}")
        }
    }

    /** A real iPhone 1.1 database, with what a phone that has been used holds. */
    private fun ios11Database(): SqlDriver = driver().apply {
        applyDdl(ios11Schema)
        exec("PRAGMA user_version = 1")
        exec(
            """
            INSERT INTO UserSelectionEntity(mode, line, station, parentStationId, stationName, direction,
                destinations, destinationIds, filterMode, viaStationId, viaStationName, viaKeys, patternIds,
                patternNames, directionName, directionDestinations, directionTowards, routeResolvedAt)
            VALUES
              ('tube','northern','940GZZLUKSX','','King''s Cross St. Pancras','southbound','[]','[]',
               'VIA','940GZZLUBNK','Bank','bank','','','Southbound','Morden','Morden',1764000000000),
              ('bus','39','490008805N','490012211N','Smithwood Close','inbound','["Putney Bridge"]','["940GZZLUPYB"]',
               'DESTINATIONS',NULL,NULL,'','p123','Putney Bridge','Inbound','Putney Bridge','Putney Bridge',1764000000000),
              ('overground','mildmay','910GHACKNYC','','Hackney Central','eastbound','[]','[]',
               'ALL',NULL,NULL,'','','','','','',0)
            """.trimIndent()
        )
        // Two "1 min" trains: legal in 1.1's key only if eta differs, so make them distinct.
        exec(
            """
            INSERT INTO PredictionEntity(stationId, lineId, direction, destination, destId, platform, eta, isDue, timestamp, targetEpochMs)
            VALUES ('940GZZLUKSX','northern','southbound','Morden','940GZZLUMDN','Platform 5','1 min',0,1764000000000,1764000060000)
            """.trimIndent()
        )
        exec(
            """
            INSERT INTO LineStatusEntity(mode, line, statusSeverityDescription, reason, lastUpdatedTime, timestamp)
            VALUES ('tube','northern','Minor Delays','Signal failure','2026-11-30T09:00:00Z',1764000000000)
            """.trimIndent()
        )
        exec("INSERT INTO SyncStatusEntity(stationId, lineId, direction, lastSyncMs) VALUES ('940GZZLUKSX','northern','southbound',1764000000000)")
        // The activity queue with events not yet sent: "make it awkward".
        exec(
            """
            INSERT INTO ActivityEventEntity(id, uid, name, t, props)
            VALUES ('e1','uid_a','board.open',1764000000000,'{"station":"940GZZLUKSX"}'),
                   ('e2','uid_a','support.ask',1764000001000,'{}')
            """.trimIndent()
        )
    }

    // ── The upgrade ─────────────────────────────────────────────────────────

    @Test
    fun `a 1_1 iPhone database opens on 1_2 with every board, filter and queued event intact`() {
        val db = ios11Database()
        val boardsBefore = db.query(
            "SELECT id, station, parentStationId, filterMode, viaKeys, patternIds FROM UserSelectionEntity ORDER BY id"
        )

        db.openLikeIos()

        assertEquals(StationlyDatabase.Schema.version, db.userVersion(), "stamped at the current version")
        assertEquals(boardsBefore, db.query(
            "SELECT id, station, parentStationId, filterMode, viaKeys, patternIds FROM UserSelectionEntity ORDER BY id"
        ), "boards, their order, ids and filters all survive")
        assertEquals(
            listOf(listOf("Bank", "Southbound", "Morden", "1764000000000", null, null)),
            db.query("SELECT viaStationName, directionName, directionTowards, routeResolvedAt FROM UserSelectionEntity WHERE line = 'northern'"),
        )
        assertEquals(2, db.count("ActivityEventEntity"), "unsent activity events are still queued")
        assertEquals(1, db.count("LineStatusEntity"), "line status untouched")
        assertTrue(db.tableNames().none { it.endsWith("_v1") }, "1.sqm never ran: no rebuild scaffolding")
    }

    @Test
    fun `an upgraded 1_1 database is indistinguishable from a fresh 1_2 install`() {
        val upgraded = ios11Database().apply { openLikeIos() }
        val fresh = driver().apply { openLikeIos() }

        assertEquals(fresh.tableNames(), upgraded.tableNames())
        assertEquals(fresh.indexNames(), upgraded.indexNames())
        fresh.tableNames().forEach { table ->
            assertEquals(fresh.tableInfo(table), upgraded.tableInfo(table), "column definitions differ for $table")
        }
    }

    @Test
    fun `the upgraded database takes two trains that both read 1 min (2_sqm ran)`() {
        val db = ios11Database().apply { openLikeIos() }
        db.exec(
            """
            INSERT INTO PredictionEntity(stationId, lineId, direction, destination, platform, eta, timestamp, targetEpochMs)
            VALUES ('940GZZLUKSX','northern','southbound','Morden','Platform 5','1 min',1764000100000,1764000150000),
                   ('940GZZLUKSX','northern','southbound','Morden','Platform 5','1 min',1764000100000,1764000190000)
            """.trimIndent()
        )
        assertEquals(2, db.count("PredictionEntity"), "the version 3 key keeps both")
    }

    @Test
    fun `a second launch after the upgrade changes nothing`() {
        val db = ios11Database().apply { openLikeIos() }
        val before = db.query("SELECT id, station, filterMode FROM UserSelectionEntity ORDER BY id")
        db.openLikeIos()
        db.openLikeIos()
        assertEquals(before, db.query("SELECT id, station, filterMode FROM UserSelectionEntity ORDER BY id"))
        assertEquals(2, db.count("ActivityEventEntity"))
    }

    @Test
    fun `a fresh 1_2 install is created normally`() {
        val db = driver().apply { openLikeIos() }
        assertEquals(StationlyDatabase.Schema.version, db.userVersion())
        assertTrue("ActivityEventEntity" in db.tableNames())
    }

    @Test
    fun `without the fix the same database fails and rolls back (the bug this replaces)`() {
        val db = ios11Database()
        val failure = assertFailsWith<Exception> { db.openLikeIos(StationlyDatabase.Schema) }
        assertContains(failure.message.orEmpty() + failure.cause?.message.orEmpty(), "ActivityEventEntity")
        assertEquals(1L, db.userVersion(), "rolled back: still version 1, so every launch fails again")
        assertEquals(3, db.count("UserSelectionEntity"))
    }

    // ── Shapes it must leave alone ──────────────────────────────────────────

    @Test
    fun `a real Android v1 database is not re-stamped and migrates through 1_sqm as before`() {
        val db = driver().apply {
            applyDdl(androidV1Schema)
            exec("PRAGMA user_version = 1")
            exec(
                """
                INSERT INTO UserSelectionEntity(mode, line, station, stationName, direction, destinations, destinationIds)
                VALUES ('tube','victoria','940GZZLUKSX','King''s Cross St. Pancras','southbound','[]','[]')
                """.trimIndent()
            )
        }
        assertFalse(IosV1Restamp.hasVersion2Shape(db))
        assertEquals(1L, IosV1Restamp.effectiveOldVersion(db, 1L))

        db.openLikeIos()
        assertEquals(1, db.count("UserSelectionEntity"))
        assertEquals(listOf(listOf("", "ALL", null, null, null, null)),
            db.query("SELECT parentStationId, filterMode FROM UserSelectionEntity"), "1.sqm defaults: it really ran")
    }

    @Test
    fun `an August TestFlight database (activity table, older columns) is not re-stamped`() {
        // Has the activity table but not the columns added later. Re-stamping it
        // would skip what it lacks; it must fall through to 1.sqm's loud guard.
        val db = driver().apply {
            applyDdl(ios11Schema)
            exec("ALTER TABLE UserSelectionEntity DROP COLUMN viaKeys")
            exec("PRAGMA user_version = 1")
        }
        assertFalse(IosV1Restamp.hasVersion2Shape(db))
        assertEquals(1L, IosV1Restamp.effectiveOldVersion(db, 1L))
        assertFailsWith<Exception> { db.openLikeIos() }
        assertEquals(1L, db.userVersion(), "left as it was")
    }

    @Test
    fun `only version 1 is ever re-stamped`() {
        val db = ios11Database()
        assertEquals(2L, IosV1Restamp.effectiveOldVersion(db, 1L))
        assertEquals(2L, IosV1Restamp.effectiveOldVersion(db, 2L))
        assertEquals(3L, IosV1Restamp.effectiveOldVersion(db, 3L))
        assertEquals(0L, IosV1Restamp.effectiveOldVersion(driver(), 0L))
    }

    // ── The probe cannot drift from 1.sqm ───────────────────────────────────

    @Test
    fun `VERSION_2_SHAPE is exactly what 1_sqm leaves behind`() {
        val migratedToV2 = driver().apply {
            applyDdl(androidV1Schema)
            StationlyDatabase.Schema.migrate(this, 1, 2).value
        }
        IosV1Restamp.VERSION_2_SHAPE.forEach { (table, columns) ->
            assertEquals(
                migratedToV2.query("PRAGMA table_info($table)").mapNotNull { it[1] }.toSet(),
                columns,
                "VERSION_2_SHAPE[$table] must match the table 1.sqm creates",
            )
        }
        assertTrue(IosV1Restamp.hasVersion2Shape(migratedToV2))
    }

    // ── What's new is owed only to people updating ──────────────────────────

    @Test
    fun `an update from 1_1 owes What's new, once`() {
        var marked = 0
        val db = ios11Database()
        db.openLikeIos(IosV1Restamp.wrap(StationlyDatabase.Schema) { marked++ })
        assertEquals(1, marked)
        db.openLikeIos(IosV1Restamp.wrap(StationlyDatabase.Schema) { marked++ })
        assertEquals(1, marked, "a second launch is not an update")
    }

    @Test
    fun `a fresh install never owes What's new`() {
        var marked = 0
        driver().openLikeIos(IosV1Restamp.wrap(StationlyDatabase.Schema) { marked++ })
        assertEquals(0, marked)
    }

    @Test
    fun `a failed upgrade owes nothing`() {
        var marked = 0
        val db = driver().apply {
            applyDdl(ios11Schema)
            exec("ALTER TABLE UserSelectionEntity DROP COLUMN viaKeys")
            exec("PRAGMA user_version = 1")
        }
        assertFailsWith<Exception> { db.openLikeIos(IosV1Restamp.wrap(StationlyDatabase.Schema) { marked++ }) }
        assertEquals(0, marked)
    }
}
