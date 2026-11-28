package com.example.dispatch.persistence;

import com.example.dispatch.domain.Assignment;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface AssignmentDao {
    String ACTIVE = "ACTIVE", ARRIVED = "ARRIVED", COMPLETED = "COMPLETED", PREEMPTED = "PREEMPTED", CANCELLED = "CANCELLED";

    long insert(Connection c, long incidentId, String unitId, String strategy, int etaS, int distanceM,
                String routeSource, long at) throws SQLException;
    void markArrived(Connection c, long incidentId, String unitId, long at) throws SQLException;
    /** Ends the open (ACTIVE or ARRIVED) assignment of the unit on the incident. */
    void end(Connection c, long incidentId, String unitId, String status, long at) throws SQLException;
    List<Assignment> findByIncident(Connection c, long incidentId) throws SQLException;
    List<Assignment> findOpen(Connection c) throws SQLException;
    int countOpenForUnit(Connection c, String unitId) throws SQLException;
}
