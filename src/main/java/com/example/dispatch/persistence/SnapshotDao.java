package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface SnapshotDao {
    void insertBatch(Connection c, List<Snapshot> snapshots) throws SQLException;
    List<Snapshot> findBetween(Connection c, long from, long to) throws SQLException;

    /** Deletes at most {@code batch} of the oldest snapshots taken before {@code cutoff}; returns how many went. */
    int deleteOlderThan(Connection c, long cutoff, int batch) throws SQLException;

    /** Empties the table in one step (much faster than DELETE on millions of rows). */
    void truncate(Connection c) throws SQLException;
}
