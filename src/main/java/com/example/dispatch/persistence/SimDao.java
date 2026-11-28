package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

/** Simulation runs and the small key/value state used to restore the sim clock after a restart. */
public interface SimDao {
    long insertRun(Connection c, String mode, long seed, String strategy, long simStart, long wallStart, String notes)
            throws SQLException;
    Optional<String> getState(Connection c, String key) throws SQLException;
    void putState(Connection c, String key, String value) throws SQLException;
}
