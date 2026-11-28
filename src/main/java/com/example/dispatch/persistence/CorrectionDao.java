package com.example.dispatch.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface CorrectionDao {
    long insert(Connection c, Correction k) throws SQLException;
    List<Correction> findAll(Connection c) throws SQLException;
    List<Correction> findLocationCorrections(Connection c) throws SQLException;
}
