package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class JdbcSnapshotDao implements SnapshotDao {
    @Override
    public void insertBatch(Connection c, List<Snapshot> snapshots) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO unit_snapshots (at, unit_id, lat, lon, status) VALUES (?, ?, ?, ?, ?)")) {
            for (Snapshot s : snapshots) {
                ps.setLong(1, s.at());
                ps.setString(2, s.unitId());
                ps.setDouble(3, s.lat());
                ps.setDouble(4, s.lon());
                ps.setString(5, s.status());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public List<Snapshot> findBetween(Connection c, long from, long to) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT at, unit_id, lat, lon, status FROM unit_snapshots WHERE at >= ? AND at <= ? ORDER BY at, unit_id")) {
            ps.setLong(1, from);
            ps.setLong(2, to);
            try (ResultSet rs = ps.executeQuery()) {
                List<Snapshot> out = new ArrayList<>();
                while (rs.next()) out.add(new Snapshot(rs.getLong(1), rs.getString(2), rs.getDouble(3), rs.getDouble(4),
                        rs.getString(5)));
                return out;
            }
        }
    }
}
