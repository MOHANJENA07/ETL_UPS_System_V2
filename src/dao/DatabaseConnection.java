package dao;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class DatabaseConnection {
    // CHANGE THESE VALUES TO MATCH YOUR MySQL SETUP
    private static final String URL = "jdbc:mysql://localhost:3306/etl_ups_db";
    private static final String USER = "root";
    private static final String PASSWORD = "Mohan2004";  // Update with your MySQL password
    
    static {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            System.out.println("✅ MySQL JDBC Driver loaded successfully!");
        } catch (ClassNotFoundException e) {
            System.err.println("❌ MySQL JDBC Driver not found. Check if JAR is in lib/ folder.");
            e.printStackTrace();
        }
    }
    
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASSWORD);
    }
    
    public static void main(String[] args) {
        try {
            Connection conn = getConnection();
            System.out.println("✅ Database connected successfully!");
            conn.close();
        } catch (SQLException e) {
            System.err.println("❌ Connection failed: " + e.getMessage());
            System.err.println("Check if MySQL is running and credentials are correct.");
        }
    }
}