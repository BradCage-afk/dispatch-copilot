package com.example.dispatch.persistence;

/** The full set of DAOs over one database. */
public record Daos(Database db, PlaceDao places, IncidentDao incidents, UnitDao units, AssignmentDao assignments,
                   EventDao events, CorrectionDao corrections, SimDao sim, BenchmarkDao benchmarks,
                   SnapshotDao snapshots) {

    public static Daos jdbc(Database db) {
        return new Daos(db, new JdbcPlaceDao(), new JdbcIncidentDao(), new JdbcUnitDao(), new JdbcAssignmentDao(),
                new JdbcEventDao(), new JdbcCorrectionDao(), new JdbcSimDao(), new JdbcBenchmarkDao(),
                new JdbcSnapshotDao());
    }

    public TransactionRunner tx() { return db.tx(); }
}
