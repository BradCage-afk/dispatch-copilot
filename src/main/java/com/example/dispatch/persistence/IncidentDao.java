package com.example.dispatch.persistence;

import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.PriorityFactor;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Incident aggregate: incidents, their priority factors and their (deduplicated) reports. */
public interface IncidentDao {
    long insert(Connection c, Incident i) throws SQLException;
    /** JDBC batch insert, used to seed simulated history. */
    void insertBatch(Connection c, List<Incident> incidents) throws SQLException;
    long count(Connection c) throws SQLException;
    void update(Connection c, Incident i) throws SQLException;
    Optional<Incident> findById(Connection c, long id) throws SQLException;
    Optional<Incident> findBySourceKey(Connection c, String key) throws SQLException;
    List<Incident> findOpenByPriority(Connection c) throws SQLException;
    List<Incident> findCreatedBetween(Connection c, long from, long to) throws SQLException;
    /** Live (non-history) incidents that were open at some point in [from, to]. */
    List<Incident> findOverlapping(Connection c, long from, long to) throws SQLException;
    Page<Incident> history(Connection c, HistoryFilter f) throws SQLException;

    void replaceFactors(Connection c, long incidentId, List<PriorityFactor> factors) throws SQLException;
    List<PriorityFactor> findFactors(Connection c, long incidentId) throws SQLException;

    long insertReport(Connection c, long incidentId, String text, String language, double lat, double lon,
                      boolean primary, long at) throws SQLException;
    List<Report> findReports(Connection c, long incidentId) throws SQLException;

    Map<String, Object> summary(Connection c) throws SQLException;
}
