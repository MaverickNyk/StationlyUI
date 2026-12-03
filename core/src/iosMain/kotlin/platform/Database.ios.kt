package com.stationly.core.platform

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.stationly.db.StationlyDatabase
import platform.Foundation.NSUserDefaults

actual class DriverFactory {
    actual fun createDriver(): SqlDriver {
        // Q5_FIXED: iOS 1.0/1.1 databases are stamped version 1 but already
        // hold the version 2 shape. The wrapped schema migrates them from 2, so
        // `1.sqm` never runs on them. See [IosV1Restamp] (I12-01).
        //
        // An upgraded 1.x database also means this person is UPDATING, so they
        // are owed the one-time What's new screen (I12-06; Android marks the same
        // moment in `V1Upgrade.mark`). Written straight to the App Group suite
        // that `loadDurable` reads, because this runs while the platform is
        // still being built. A fresh install never gets the marker.
        val schema = IosV1Restamp.wrap(StationlyDatabase.Schema) {
            NSUserDefaults(suiteName = IosAppGroup.ID).apply {
                setObject(WhatsNewMarker.PENDING, forKey = WhatsNewMarker.KEY)
                synchronize()
            }
        }
        return NativeSqliteDriver(schema, "stationly.db")
    }
}
