package com.example.dispatch.persistence;

import com.example.dispatch.domain.Place;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public interface PlaceDao {
    void insertBatch(Connection c, List<Place> places) throws SQLException;
    List<Place> findAll(Connection c) throws SQLException;
    int count(Connection c) throws SQLException;
}
