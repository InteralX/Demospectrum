package ru.miet.demospectrum.service;

import ru.miet.demospectrum.config.DBConnection;
import ru.miet.demospectrum.model.City;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class MapDataService {

    public List<City> loadCitiesFiltered(int year, double threshold, int regionId) throws SQLException {
        List<City> cities = new ArrayList<>();

        String sql =
                "SELECT DISTINCT c.id, c.name, c.latitude, c.longitude, p.change_percent, p.population " +
                        "FROM cities c " +
                        "JOIN population p ON c.id = p.city_id " +
                        "WHERE c.latitude IS NOT NULL " +
                        "  AND c.longitude IS NOT NULL " +
                        "  AND p.year = ? " +
                        "  AND ABS(p.change_percent) >= ? " +
                        (regionId != -1 ? " AND c.region_id = ? " : "") +
                        "ORDER BY ABS(p.change_percent) DESC " +
                        "LIMIT 100";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setInt(1, year);
            pstmt.setDouble(2, threshold);
            if (regionId != -1) {
                pstmt.setInt(3, regionId);
            }

            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    City city = new City();
                    city.setId(rs.getInt("id"));
                    city.setName(rs.getString("name"));
                    city.setLatitude(rs.getDouble("latitude"));
                    city.setLongitude(rs.getDouble("longitude"));
                    city.setChangePercent(rs.getDouble("change_percent"));
                    city.setPopulation(rs.getLong("population"));
                    cities.add(city);
                }
            }
        }
        return cities;
    }

    public String getAnomalyType(int cityId, int year) throws SQLException {
        String sql = "SELECT is_anomaly, change_percent FROM population WHERE city_id = ? AND year = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, cityId);
            pstmt.setInt(2, year);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    boolean isAnomaly = rs.getBoolean("is_anomaly");
                    double change = rs.getDouble("change_percent");
                    if (!isAnomaly) return "normal";
                    if (change > 0) return "growth";
                    return "decline";
                }
            }
        }
        return "normal";
    }

    public double[] getRegionCenter(int regionId) throws SQLException {
        if (regionId == -1) {
            return new double[]{62.0, 95.0};
        }

        String sql = "SELECT AVG(latitude) as lat, AVG(longitude) as lon FROM cities WHERE region_id = ? AND latitude IS NOT NULL";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, regionId);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return new double[]{rs.getDouble("lat"), rs.getDouble("lon")};
                }
            }
        }
        return new double[]{62.0, 95.0};
    }

    // НОВЫЙ МЕТОД: поиск города по имени без привязки к году
    public List<City> loadAllCitiesForChart() throws SQLException {
        List<City> cities = new ArrayList<>();
        String sql = "SELECT DISTINCT id, name, latitude, longitude FROM cities";

        try (Connection conn = DBConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                City city = new City();
                city.setId(rs.getInt("id"));
                city.setName(rs.getString("name"));
                city.setLatitude(rs.getDouble("latitude"));
                city.setLongitude(rs.getDouble("longitude"));
                cities.add(city);
            }
        }
        return cities;
    }
}