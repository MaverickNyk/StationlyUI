package com.stationly.core.platform

import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema

/**
 * Q5_FIXED: the fix for iOS 1.0/1.1 databases (I12-01, BOARD Q5).
 *
 * ## The problem
 * The schema version number is shared across platforms, and the platforms
 * diverged. Android v1 created its database from the OLD `.sq` and is stamped
 * version 1; `1.sqm` exists to migrate exactly that. iOS 1.0 and 1.1 ran
 * `Schema.create` against a `.sq` that already had everything `1.sqm` adds, and
 * stamped the result version 1 too. Their shape is the VERSION 2 shape.
 *
 * Run `1.sqm` on one of those and its first statement (`CREATE TABLE
 * ActivityEventEntity`) fails, by design (see the guard comment in `1.sqm`):
 * the migration rolls back, the database never opens, every launch. The only
 * way out for the user would be to delete the app.
 *
 * ## The fix
 * Before migrating from version 1, look at what the database actually holds.
 * If every table and column of the version 2 shape is already there, it is an
 * iPhone database that has nothing for `1.sqm` to do: migrate it from version 2
 * instead, so only `2.sqm` onward runs. Anything else (a real Android v1
 * database, an empty one, some half-made development database) takes the
 * normal path, unchanged, guard and all.
 *
 * It is a probe of the columns, not of one table, on purpose. iOS TestFlight
 * builds from August 2026 had an older `.sq` (no `viaKeys`, `patternIds`,
 * `viaKey`...) while ALSO having the activity table. Re-stamping one of those
 * would skip the columns it lacks. They fall through to `1.sqm`, whose guard
 * refuses them loudly, exactly as before.
 *
 * Done inside [SqlSchema.migrate], so it runs in the driver's own migration
 * transaction, and the driver writes the final `user_version` itself. No
 * `PRAGMA user_version` is written by hand.
 *
 * Used by the iOS driver only (`Database.ios.kt`). Android keeps the plain
 * schema: a v1 Android database never has the version 2 shape, so the wrapper
 * would never fire there, and Android 2.0 is live and left alone.
 *
 * Lives in commonMain so `IosV1RestampTest` can run it on the JVM against a
 * real database built from the exact DDL iOS 1.1 shipped.
 */
object IosV1Restamp {

    /**
     * Every column of every table `1.sqm` creates or rebuilds, as it leaves
     * them (the version 2 shape). `LineStatusEntity` is not here: `1.sqm` does
     * not touch it. Pinned against a real v1 → v2 migration by
     * `IosV1RestampTest`, so it cannot drift from `1.sqm` unnoticed.
     */
    val VERSION_2_SHAPE: Map<String, Set<String>> = mapOf(
        "UserSelectionEntity" to setOf(
            "id", "mode", "line", "station", "parentStationId", "stationName", "direction",
            "destinations", "destinationIds", "filterMode", "viaStationId", "viaStationName",
            "viaKeys", "patternIds", "patternNames", "directionName", "directionDestinations",
            "directionTowards", "routeResolvedAt",
        ),
        "PredictionEntity" to setOf(
            "stationId", "lineId", "direction", "destination", "destId", "viaKey", "matchesFilter",
            "platform", "eta", "isDue", "stopLetter", "timestamp", "targetEpochMs",
        ),
        "SyncStatusEntity" to setOf("stationId", "lineId", "direction", "lastSyncMs"),
        "ActivityEventEntity" to setOf("id", "uid", "name", "t", "props"),
    )

    /** True when [driver]'s database already holds the whole version 2 shape. */
    fun hasVersion2Shape(driver: SqlDriver): Boolean =
        VERSION_2_SHAPE.all { (table, required) -> columnsOf(driver, table).containsAll(required) }

    /**
     * The version to migrate FROM. [oldVersion] unless it is 1 and the database
     * is already version 2 shaped (an iPhone 1.0/1.1 database), then 2.
     */
    fun effectiveOldVersion(driver: SqlDriver, oldVersion: Long): Long =
        if (oldVersion == 1L && hasVersion2Shape(driver)) 2L else oldVersion

    /** Column names of [table], empty if there is no such table. */
    internal fun columnsOf(driver: SqlDriver, table: String): Set<String> {
        // `table` comes only from VERSION_2_SHAPE's keys, never from input.
        return driver.executeQuery(
            identifier = null,
            sql = "PRAGMA table_info($table)",
            mapper = { cursor ->
                val names = mutableSetOf<String>()
                // table_info: cid, name, type, notnull, dflt_value, pk
                while (cursor.next().value) cursor.getString(1)?.let { names += it }
                QueryResult.Value(names.toSet())
            },
            parameters = 0,
        ).value
    }

    /**
     * [base] with [effectiveOldVersion] applied before every migration. The
     * schema the iOS driver is given.
     */
    fun wrap(
        base: SqlSchema<QueryResult.Value<Unit>>,
        /**
         * Called once, after a database from 1.0/1.1 (version 1) has been
         * migrated successfully: the moment iOS knows this is an UPDATE, not a
         * fresh install. iOS uses it to owe the user the What's new screen,
         * as Android's `V1Upgrade.mark` does.
         */
        onUpgradedFromV1: () -> Unit = {},
    ): SqlSchema<QueryResult.Value<Unit>> =
        object : SqlSchema<QueryResult.Value<Unit>> {
            override val version: Long get() = base.version

            override fun create(driver: SqlDriver): QueryResult.Value<Unit> = base.create(driver)

            override fun migrate(
                driver: SqlDriver,
                oldVersion: Long,
                newVersion: Long,
                vararg callbacks: AfterVersion,
            ): QueryResult.Value<Unit> {
                val from = effectiveOldVersion(driver, oldVersion)
                if (from != oldVersion) {
                    println("StationlyDB: Q5 re-stamp, iPhone 1.x database is already version $from shaped; migrating $from -> $newVersion")
                }
                val result = if (from >= newVersion) QueryResult.Value(Unit)
                    else base.migrate(driver, from, newVersion, *callbacks)
                // Only after the migration returned: a failed one throws past this.
                if (oldVersion == 1L) runCatching(onUpgradedFromV1)
                return result
            }
        }
}
