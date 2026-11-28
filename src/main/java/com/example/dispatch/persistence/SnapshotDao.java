package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface SnapshotDao {
    void insertBatch(Connection c, List<Snapshot> snapshots) throws SQLException;
    List<Snapshot> findBetween(Connection c, long from, long to) throws SQLException;
}
