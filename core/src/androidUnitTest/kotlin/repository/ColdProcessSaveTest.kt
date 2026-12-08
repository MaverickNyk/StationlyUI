package com.stationly.core.repository

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.stationly.core.model.UserSelection
import com.stationly.core.platform.AndroidStorageManager
import com.stationly.db.StationlyDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals

/** A process a push started holds no boards in memory. Saving one must not lose the rest. */
class ColdProcessSaveTest {

    private fun row(station: String) = UserSelection(
        mode = "tube", line = "victoria", station = station, stationName = station,
        direction = "southbound", destinations = emptyList(), destinationIds = emptyList(),
    )

    private fun storage(): SqlStorage {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        StationlyDatabase.Schema.create(driver)
        return SqlStorage(StationlyDatabase(driver))
    }

    private fun repository(storage: SqlStorage) =
        SelectionRepository(AndroidStorageManager { error("no preferences here") }, storage)

    /** The cache is process-wide, so a cold process is imitated by loading an empty table. */
    private fun coldProcess() = runBlocking { repository(storage()).initialize() }

    private fun SqlStorage.stations() = getAllSelections().map { it.station }.toSet()

    @Test
    fun `a save in a cold process keeps every other board`() = runBlocking {
        val disk = storage().apply { saveSelection(row("V1")); saveSelection(row("V1B")) }
        coldProcess()
        repository(disk).saveSelection(row("IPHONE"), null)
        assertEquals(setOf("V1", "V1B", "IPHONE"), disk.stations())
    }

    @Test
    fun `an edit in a cold process is kept`() = runBlocking {
        val disk = storage().apply { saveSelection(row("V1")); saveSelection(row("V1B")) }
        coldProcess()
        repository(disk).updateSelectionInPlace(row("V1B").copy(parentStationId = "HUB"))
        assertEquals(setOf("V1", "V1B"), disk.stations())
        assertEquals("HUB", disk.getAllSelections().single { it.station == "V1B" }.parentStationId)
    }

    @Test
    fun `saving a board again keeps one row and never loses its hub`() = runBlocking {
        // Review, 2026-12-08: a restore payload with a blank parentStationId
        // must not erase the hub the device row carries.
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        StationlyDatabase.Schema.create(driver)
        val db = StationlyDatabase(driver)
        val disk = SqlStorage(db).apply { saveSelection(row("V1").copy(parentStationId = "HUB")) }
        coldProcess()
        val repo = repository(disk)
        repo.saveSelection(row("V1"), null)
        // The RAW table, not `getAllSelections`, which folds duplicates and
        // prefers the hub on read, so would pass without the fix.
        val raw = db.stationlyDatabaseQueries.selectAllSelections().executeAsList().filter { it.station == "V1" }
        assertEquals(1, raw.size)
        assertEquals("HUB", raw.single().parentStationId)
        assertEquals("HUB", repo.selections.value.single { it.station == "V1" }.parentStationId)
        // A newer, non-blank hub still wins.
        repo.saveSelection(row("V1").copy(parentStationId = "HUB2"), null)
        assertEquals("HUB2", disk.getAllSelections().single { it.station == "V1" }.parentStationId)
    }

    @Test
    fun `the first board of an empty account is saved`() = runBlocking {
        val disk = storage()
        coldProcess()
        repository(disk).saveSelection(row("FIRST"), null)
        assertEquals(setOf("FIRST"), disk.stations())
    }

    @Test
    fun `screens loading while pushes save lose nothing`() = runBlocking {
        val disk = storage()
        coldProcess()
        val added = (1..40).map { "S$it" }
        withContext(Dispatchers.Default) {
            added.forEach { launch { repository(disk).saveSelection(row(it), null) } }
            repeat(40) { launch { repository(disk).initialize() } }
        }
        assertEquals(added.toSet(), disk.stations())
    }

    @Test
    fun `a loaded cache is left alone`() = runBlocking {
        val disk = storage().apply { saveSelection(row("V1")) }
        coldProcess()
        val repo = repository(disk)
        repo.loadIfEmpty()
        disk.clearSelections() // mid-write, as a screen's save is between its two steps
        repo.loadIfEmpty()
        assertEquals(listOf("V1"), repo.selections.value.map { it.station })
    }

    @Test
    fun `an edit worked out from an old row keeps what changed since`() = runBlocking {
        val disk = storage().apply { saveSelection(row("V1")); saveSelection(row("V1B")) }
        coldProcess()
        val repo = repository(disk)
        // The network answer is for V1; meanwhile the person gave it a filter and deleted V1B.
        repo.updateSelectionInPlace(row("V1").copy(destinationIds = listOf("BRX")))
        repo.deleteSelection(row("V1B"))
        repo.editInPlace { if (it.station == "V1" || it.station == "V1B") it.copy(directionTowards = "Brixton") else null }
        val v1 = disk.getAllSelections().single()
        assertEquals("V1" to "Brixton", v1.station to v1.directionTowards)
        assertEquals(listOf("BRX"), v1.destinationIds)
    }

    @Test
    fun `setting up a board that is already there never stores it twice`() = runBlocking {
        // 2026-11-30, iPhone: a `profile` reconcile and the login restore both set
        // up the same boards at sign-in, and the table held every board twice.
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        StationlyDatabase.Schema.create(driver)
        val db = StationlyDatabase(driver)
        coldProcess()
        val repo = repository(SqlStorage(db))
        // The reconcile's pass, then the restore's, over the same three boards.
        repeat(2) { listOf("V1", "V2", "V3").reversed().forEach { repo.saveSelection(row(it), null) } }

        assertEquals(listOf("V1", "V2", "V3"), repo.selections.value.map { it.station }, "cache: once each, in order")
        // The RAW table, not `getAllSelections`, which folds duplicates on read.
        assertEquals(
            listOf("V1", "V2", "V3"),
            db.stationlyDatabaseQueries.selectAllSelections().executeAsList().map { it.station },
            "disk: once each",
        )
    }

    @Test
    fun `a re-save takes the newer copy of the board`() = runBlocking {
        val disk = storage()
        coldProcess()
        val repo = repository(disk)
        repo.saveSelection(row("V1"), null)
        repo.saveSelection(row("V1").copy(directionTowards = "Brixton"), null)
        assertEquals("Brixton", disk.getAllSelections().single().directionTowards)
    }
}
