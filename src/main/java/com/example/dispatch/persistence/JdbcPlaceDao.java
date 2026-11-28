package com.example.dispatch.persistence;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Place;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class JdbcPlaceDao implements PlaceDao {
    private static final String SEP = "|";

    @Override
    public void insertBatch(Connection c, List<Place> places) throws SQLException {
        String sql = "INSERT INTO places (id, name, kind, lat, lon, aliases) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (Place p : places) {
                ps.setString(1, p.id());
                ps.setString(2, p.name());
                ps.setString(3, p.kind());
                ps.setDouble(4, p.point().lat());
                ps.setDouble(5, p.point().lon());
                ps.setString(6, String.join(SEP, p.aliases()));
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public List<Place> findAll(Connection c) throws SQLException {
        List<Place> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT id, name, kind, lat, lon, aliases FROM places ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String aliases = rs.getString("aliases");
                out.add(new Place(rs.getString("id"), rs.getString("name"), rs.getString("kind"),
                        new GeoPoint(rs.getDouble("lat"), rs.getDouble("lon")),
                        aliases.isEmpty() ? List.of() : Arrays.asList(aliases.split("\\|"))));
            }
        }
        return out;
    }

    @Override
    public int count(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM places"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
