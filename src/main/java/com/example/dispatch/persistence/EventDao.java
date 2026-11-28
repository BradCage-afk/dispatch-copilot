package com.example.dispatch.persistence;

import com.example.dispatch.domain.IncidentEvent;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface EventDao {
    long insert(Connection c, long incidentId, long at, String kind, String unitId, String detail) throws SQLException;
    List<IncidentEvent> findByIncident(Connection c, long incidentId) throws SQLException;
    List<IncidentEvent> findBetween(Connection c, long from, long to) throws SQLException;
    long[] timeRange(Connection c) throws SQLException;
}
