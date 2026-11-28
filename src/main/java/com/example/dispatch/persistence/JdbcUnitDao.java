package com.example.dispatch.persistence;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitStatus;
import com.example.dispatch.domain.UnitType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public final class JdbcUnitDao implements UnitDao {
    private static final String COLS = "id, type, status, lat, lon, home_name, home_lat, home_lon, post_lat, post_lon, "
            + "mutual_aid, incident_id, status_since, updated_at";
    private static final String INSERT = "INSERT INTO units (" + COLS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    @Override
    public void insertBatch(Connection c, Collection<Unit> units) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(INSERT)) {
            for (Unit u : units) { bindInsert(ps, u); ps.addBatch(); }
            ps.executeBatch();
        }
    }

    @Override
    public void insert(Connection c, Unit u) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(INSERT)) {
            bindInsert(ps, u);
            ps.executeUpdate();
        }
    }

    private static void bindInsert(PreparedStatement ps, Unit u) throws SQLException {
        ps.setString(1, u.id);
        ps.setString(2, u.type.name());
        ps.setString(3, u.status.name());
        ps.setDouble(4, u.position.lat());
        ps.setDouble(5, u.position.lon());
        ps.setString(6, u.homeName);
        ps.setDouble(7, u.home.lat());
        ps.setDouble(8, u.home.lon());
        Rows.setDouble(ps, 9, u.post == null ? null : u.post.lat());
        Rows.setDouble(ps, 10, u.post == null ? null : u.post.lon());
        ps.setBoolean(11, u.mutualAid);
        Rows.setLong(ps, 12, u.incidentId);
        ps.setLong(13, u.statusSince);
        ps.setLong(14, u.updatedAt);
    }

    static Unit map(ResultSet rs) throws SQLException {
        Unit u = new Unit(rs.getString("id"), UnitType.valueOf(rs.getString("type")), rs.getString("home_name"),
                new GeoPoint(rs.getDouble("home_lat"), rs.getDouble("home_lon")));
        u.status = UnitStatus.valueOf(rs.getString("status"));
        u.position = new GeoPoint(rs.getDouble("lat"), rs.getDouble("lon"));
        Double plat = Rows.getDouble(rs, "post_lat"), plon = Rows.getDouble(rs, "post_lon");
        u.post = plat == null || plon == null ? null : new GeoPoint(plat, plon);
        u.mutualAid = rs.getBoolean("mutual_aid");
        u.incidentId = Rows.getLong(rs, "incident_id");
        u.statusSince = rs.getLong("status_since");
        u.updatedAt = rs.getLong("updated_at");
        return u;
    }

    @Override
    public List<Unit> findAll(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLS + " FROM units ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            List<Unit> out = new ArrayList<>();
            while (rs.next()) out.add(map(rs));
            return out;
        }
    }

    @Override
    public Optional<Unit> findById(Connection c, String id) throws SQLException {
        return one(c, "SELECT " + COLS + " FROM units WHERE id = ?", id);
    }

    @Override
    public Optional<Unit> lockById(Connection c, String id) throws SQLException {
        return one(c, "SELECT " + COLS + " FROM units WHERE id = ? FOR UPDATE", id);
    }

    private Optional<Unit> one(Connection c, String sql, String id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public void update(Connection c, Unit u) throws SQLException {
        String sql = "UPDATE units SET status=?, lat=?, lon=?, post_lat=?, post_lon=?, incident_id=?, status_since=?, "
                + "updated_at=? WHERE id=?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, u.status.name());
            ps.setDouble(2, u.position.lat());
            ps.setDouble(3, u.position.lon());
            Rows.setDouble(ps, 4, u.post == null ? null : u.post.lat());
            Rows.setDouble(ps, 5, u.post == null ? null : u.post.lon());
            Rows.setLong(ps, 6, u.incidentId);
            ps.setLong(7, u.statusSince);
            ps.setLong(8, u.updatedAt);
            ps.setString(9, u.id);
            if (ps.executeUpdate() != 1) throw new SQLException("unit " + u.id + " not found");
        }
    }

    @Override
    public void updatePositions(Connection c, Collection<Unit> units) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE units SET lat=?, lon=?, updated_at=? WHERE id=?")) {
            for (Unit u : units) {
                ps.setDouble(1, u.position.lat());
                ps.setDouble(2, u.position.lon());
                ps.setLong(3, u.updatedAt);
                ps.setString(4, u.id);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public int countByStatus(Connection c, UnitStatus status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM units WHERE status = ?")) {
            ps.setString(1, status.name());
            try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
        }
    }

    @Override
    public void deleteAll(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM units")) { ps.executeUpdate(); }
    }
}
