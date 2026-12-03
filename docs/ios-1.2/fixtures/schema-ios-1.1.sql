-- The database schema iOS 1.0 (build 2) and 1.1 (build 3) created on every
-- iPhone, stamped `user_version = 1`.
--
-- Extracted, CREATE statements only, from StationlyDatabase.sq at fab76d6 (the
-- commit 1.1 was built from; 1.0's schema at 76309b2 is identical). Used by
-- IosV1RestampTest to build a real 1.1 database and upgrade it in place.
-- Never edit by hand: it is a record of what shipped.

CREATE TABLE UserSelectionEntity (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    mode TEXT NOT NULL,
    line TEXT NOT NULL,
    station TEXT NOT NULL,
    parentStationId TEXT NOT NULL DEFAULT '',
    stationName TEXT NOT NULL,
    direction TEXT NOT NULL,
    destinations TEXT NOT NULL,
    destinationIds TEXT NOT NULL,
    filterMode TEXT NOT NULL DEFAULT 'ALL',
    viaStationId TEXT,
    viaStationName TEXT,
    viaKeys TEXT NOT NULL DEFAULT '',
    patternIds TEXT NOT NULL DEFAULT '',
    patternNames TEXT NOT NULL DEFAULT '',
    directionName TEXT NOT NULL DEFAULT '',
    directionDestinations TEXT NOT NULL DEFAULT '',
    directionTowards TEXT NOT NULL DEFAULT '',
    routeResolvedAt INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE PredictionEntity (
    stationId TEXT NOT NULL,
    lineId TEXT NOT NULL,
    direction TEXT NOT NULL DEFAULT '',
    destination TEXT NOT NULL,
    destId TEXT NOT NULL DEFAULT '',
    viaKey TEXT,
    matchesFilter INTEGER NOT NULL DEFAULT 1,
    platform TEXT NOT NULL,
    eta TEXT NOT NULL,
    isDue INTEGER NOT NULL DEFAULT 0,
    stopLetter TEXT,
    timestamp INTEGER NOT NULL,
    targetEpochMs INTEGER,
    PRIMARY KEY (stationId, lineId, direction, destination, platform, eta)
);

CREATE INDEX prediction_lookup ON PredictionEntity(stationId, lineId, direction);

CREATE TABLE LineStatusEntity (
    mode TEXT NOT NULL,
    line TEXT NOT NULL,
    statusSeverityDescription TEXT NOT NULL,
    reason TEXT,
    lastUpdatedTime TEXT NOT NULL,
    timestamp INTEGER NOT NULL,
    PRIMARY KEY (mode, line)
);

CREATE TABLE SyncStatusEntity (
    stationId TEXT NOT NULL,
    lineId TEXT NOT NULL,
    direction TEXT NOT NULL DEFAULT '',
    lastSyncMs INTEGER NOT NULL,
    PRIMARY KEY (stationId, lineId, direction)
);

CREATE TABLE ActivityEventEntity (
    id TEXT NOT NULL PRIMARY KEY,
    uid TEXT NOT NULL DEFAULT '',
    name TEXT NOT NULL,
    t INTEGER NOT NULL,
    props TEXT NOT NULL DEFAULT '{}'
);

CREATE INDEX activity_by_time ON ActivityEventEntity(t);
