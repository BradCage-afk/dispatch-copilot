package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

public final class JdbcSimDao implements SimDao {
    @Override
    public long insertRun(Connection c, String mode, long seed, String strategy, long simStart, long wallStart, String notes)
            throws SQLException {
        String sql = "INSERT INTO sim_runs (mode, seed, strategy, sim_start, wall_start, notes) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, mode);
            ps.setLong(2, seed);
            ps.setString(3, strategy);
            ps.setLong(4, simStart);
            ps.setLong(5, wallStart);
            Rows.setString(ps, 6, notes);
            ps.executeUpdate();
            return Rows.generatedId(ps);
        }
    }

    @Override
    public Optional<String> getState(Connection c, String key) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT v FROM sim_state WHERE k = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty();
            }
        }
    }

    /** Portable upsert: update, and insert when nothing was updated. */
    @Override
    public void putState(Connection c, String key, String value) throws SQLException {
        try (PreparedStatement up = c.prepareStatement("UPDATE sim_state SET v = ? WHERE k = ?")) {
            up.setString(1, value);
            up.setString(2, key);
            if (up.executeUpdate() > 0) return;
        }
        try (PreparedStatement ins = c.prepareStatement("INSERT INTO sim_state (k, v) VALUES (?, ?)")) {
            ins.setString(1, key);
            ins.setString(2, value);
            ins.executeUpdate();
        }
    }
}
