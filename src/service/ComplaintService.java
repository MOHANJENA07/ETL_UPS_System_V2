package service;

import model.Complaint;
import dao.DatabaseConnection;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class ComplaintService {
    
    public boolean raiseComplaint(String assetNumber, int userId, String category, String description) {
        String sql = "INSERT INTO complaints (asset_number, raised_by_user_id, complaint_date, category, description, status) VALUES (?, ?, CURDATE(), ?, ?, 'OPEN')";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setString(1, assetNumber);
            pstmt.setInt(2, userId);
            pstmt.setString(3, category);
            pstmt.setString(4, description);
            
            return pstmt.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("Error raising complaint: " + e.getMessage());
            return false;
        }
    }
    
    public List<Complaint> getOpenComplaints() {
        List<Complaint> list = new ArrayList<>();
        String sql = "SELECT * FROM complaints WHERE status = 'OPEN'";
        
        try (Connection conn = DatabaseConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            
            while (rs.next()) {
                Complaint c = new Complaint(
                    rs.getString("asset_number"),
                    rs.getInt("raised_by_user_id"),
                    rs.getString("category"),
                    rs.getString("description")
                );
                c.setComplaintId(rs.getInt("complaint_id"));
                c.setStatus(rs.getString("status"));
                c.setFeedback(rs.getString("feedback"));
                list.add(c);
            }
        } catch (SQLException e) {
            System.err.println("Error fetching complaints: " + e.getMessage());
        }
        return list;
    }
    
    public boolean closeComplaint(int complaintId, int engineerId, String feedback) {
        String sql = "UPDATE complaints SET status = 'CLOSED', feedback = ?, closed_by_user_id = ? WHERE complaint_id = ? AND status = 'OPEN'";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setString(1, feedback);
            pstmt.setInt(2, engineerId);
            pstmt.setInt(3, complaintId);
            
            return pstmt.executeUpdate() > 0;
        } catch (SQLException e) {
            System.err.println("Error closing complaint: " + e.getMessage());
            return false;
        }
    }
    
    public List<Complaint> getComplaintsByUser(int userId) {
        List<Complaint> list = new ArrayList<>();
        String sql = "SELECT * FROM complaints WHERE raised_by_user_id = ?";
        
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setInt(1, userId);
            ResultSet rs = pstmt.executeQuery();
            
            while (rs.next()) {
                Complaint c = new Complaint(
                    rs.getString("asset_number"),
                    rs.getInt("raised_by_user_id"),
                    rs.getString("category"),
                    rs.getString("description")
                );
                c.setComplaintId(rs.getInt("complaint_id"));
                c.setStatus(rs.getString("status"));
                c.setFeedback(rs.getString("feedback"));
                list.add(c);
            }
        } catch (SQLException e) {
            System.err.println("Error fetching user complaints: " + e.getMessage());
        }
        return list;
    }
}