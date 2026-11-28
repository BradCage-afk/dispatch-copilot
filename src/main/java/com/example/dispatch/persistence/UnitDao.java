package com.example.dispatch.persistence;

import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitStatus;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UnitDao {
    void insertBatch(Connection c, Collection<Unit> units) throws SQLException;
    void insert(Connection c, Unit u) throws SQLException;
    List<Unit> findAll(Connection c) throws SQLException;
    Optional<Unit> findById(Connection c, String id) throws SQLException;
    /** Row-locks the unit (SELECT ... FOR UPDATE) for the rest of the transaction. */
    Optional<Unit> lockById(Connection c, String id) throws SQLException;
    void update(Connection c, Unit u) throws SQLException;
    void updatePositions(Connection c, Collection<Unit> units) throws SQLException;
    int countByStatus(Connection c, UnitStatus status) throws SQLException;
    void deleteAll(Connection c) throws SQLException;
}
