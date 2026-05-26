package org.example;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;
import java.util.logging.Logger;

public class Program {

    private static final Logger logger = Logger.getLogger(Program.class.getName());
    private static final String DB_URL = "jdbc:sqlite:base.db";
    private static final LocalDate TODAY = LocalDate.now();

    public static void main(String[] args) {

        Map<String, ColorEntity> cleanMap = new HashMap<>();
        Map<String, ColorEntity> dirtyMap = new HashMap<>();

        try (Connection conn = DriverManager.getConnection(DB_URL)) {
            logger.info("Подключение к БД успешно");
            loadActiveRecords(conn, "reference_clean", cleanMap);
            loadActiveRecords(conn, "reference_dirty", dirtyMap);
        } catch (SQLException e) {
            logger.severe("Ошибка подключения: " + e.getMessage());
            return;
        }

        // База
        for (ColorEntity cleanEntity : new ArrayList<>(cleanMap.values())) {
            String code = cleanEntity.code;

            if (dirtyMap.containsKey(code)) {
                ColorEntity dirty = dirtyMap.get(code);
                // имя + код
                if (cleanEntity.name.equals(dirty.name)) {
                    logger.info("[MATCH]     " + cleanEntity.toShortString());
                    dirtyMap.remove(code);
                } else {
                    // тот же код, другое имя
                    logger.info("[CHANGE]    " + code);
                    // закрыть + добавить новую
                    DatabaseHelper.closeVersion("reference_dirty", code, TODAY.minusDays(1));
                    DatabaseHelper.insertEntity(cleanEntity, "reference_dirty");
                    dirtyMap.remove(code);
                }
            } else {
                // если нет то добавляем
                logger.info("[ADD DIRTY]    " + cleanEntity.toShortString());
                DatabaseHelper.insertEntity(cleanEntity, "reference_dirty");
            }
        }
        // остатки из dirt
        for (ColorEntity dirty : new ArrayList<>(dirtyMap.values())) {
            logger.info("[ADD CLEAN]    " + dirty.toShortString());
            DatabaseHelper.insertEntity(dirty, "reference_clean");
        }

        logger.info("=== Синхронизация завершена ===");
    }

    private static void loadActiveRecords(Connection conn, String tableName,
                                          Map<String, ColorEntity> map) throws SQLException {

        String sql = "SELECT code, name, date_from, date_to " +
                "FROM " + tableName + " " +
                "WHERE date_from <= date('now') " +
                "  AND (date_to IS NULL OR date_to >= date('now'))";

        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            while (rs.next()) {
                ColorEntity e = new ColorEntity();
                e.code = rs.getString("code");
                e.name = rs.getString("name");
                String df = rs.getString("date_from");
                String dt = rs.getString("date_to");

                if (df != null)
                    e.dateFrom = LocalDate.parse(df);
                if (dt != null)
                    e.dateTo = LocalDate.parse(dt);

                map.put(e.code, e);
            }
        }
    }
}

class DatabaseHelper {

    private static final Logger logger = Logger.getLogger(DatabaseHelper.class.getName());
    private static final String DB_URL = "jdbc:sqlite:base.db";

    public static void insertEntity(ColorEntity e, String table) {
        String sql = "INSERT INTO " + table + " (code, name, date_from, date_to) VALUES (?, ?, ?, ?)";
        try (Connection conn = DriverManager.getConnection(DB_URL);
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, e.code);
            ps.setString(2, e.name);
            ps.setString(3, str(e.dateFrom));
            ps.setString(4, str(e.dateTo));
            ps.executeUpdate();
            log("INSERT", table, e);
        } catch (SQLException ex) {
            logger.severe("[INSERT ERROR] " + ex.getMessage());
        }
    }

    public static void closeVersion(String table, String code, LocalDate closeDate) {
        String sql = "UPDATE " + table
                + " SET date_to = ? WHERE code = ? AND (date_to IS NULL OR date_to >= date('now'))";
        try (Connection conn = DriverManager.getConnection(DB_URL);
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, str(closeDate));
            ps.setString(2, code);
            int rows = ps.executeUpdate();
            if (rows > 0) {
                logger.info("  [CLOSE]    code=" + code);
            }
        } catch (SQLException ex) {
            logger.severe("[CLOSE ERROR] " + ex.getMessage());
        }
    }

    private static String str(LocalDate d) {
        return d != null ? d.toString() : null;
    }

    private static void log(String op, String table, ColorEntity e) {
        logger.info(String.format("  [%-12s] %-20s ← code=%-6s name=%s", op, table, e.code, e.name));
    }
}

class ColorEntity {
    String code;
    String name;
    LocalDate dateFrom;
    LocalDate dateTo;

    public String toShortString() {
        return String.format("code=%-6s name=%-20s [%s → %s]",
                code, name, dateFrom, dateTo);
    }

    @Override
    public String toString() {
        return "ColorEntity{code='" + code + "', name='" + name +
                "', dateFrom=" + dateFrom + ", dateTo=" + dateTo + '}';
    }
}