@echo off
echo Setting up ETL UPS System...

REM Create folders if they don't exist
if not exist src\model mkdir src\model
if not exist src\dao mkdir src\dao
if not exist src\service mkdir src\service

REM Create model files
echo Creating model files...
echo package model; > src\model\User.java
echo public class User { private int userId; private String name; } >> src\model\User.java

echo package model; > src\model\Asset.java
echo public class Asset { private String assetNumber; } >> src\model\Asset.java

REM Create Complaint.java
echo package model; > src\model\Complaint.java
echo import java.time.LocalDate; >> src\model\Complaint.java
echo public class Complaint { >> src\model\Complaint.java
echo     private int complaintId; >> src\model\Complaint.java
echo     private String assetNumber; >> src\model\Complaint.java
echo     private int raisedByUserId; >> src\model\Complaint.java
echo     private LocalDate complaintDate; >> src\model\Complaint.java
echo     private String category; >> src\model\Complaint.java
echo     private String description; >> src\model\Complaint.java
echo     private String status; >> src\model\Complaint.java
echo     private String feedback; >> src\model\Complaint.java
echo     private Integer closedByUserId; >> src\model\Complaint.java
echo     public Complaint(String assetNumber, int raisedByUserId, String category, String description) { >> src\model\Complaint.java
echo         this.assetNumber = assetNumber; >> src\model\Complaint.java
echo         this.raisedByUserId = raisedByUserId; >> src\model\Complaint.java
echo         this.complaintDate = LocalDate.now(); >> src\model\Complaint.java
echo         this.category = category; >> src\model\Complaint.java
echo         this.description = description; >> src\model\Complaint.java
echo         this.status = "OPEN"; >> src\model\Complaint.java
echo     } >> src\model\Complaint.java
echo     public int getComplaintId() { return complaintId; } >> src\model\Complaint.java
echo     public void setComplaintId(int complaintId) { this.complaintId = complaintId; } >> src\model\Complaint.java
echo     public String getAssetNumber() { return assetNumber; } >> src\model\Complaint.java
echo     public int getRaisedByUserId() { return raisedByUserId; } >> src\model\Complaint.java
echo     public LocalDate getComplaintDate() { return complaintDate; } >> src\model\Complaint.java
echo     public String getCategory() { return category; } >> src\model\Complaint.java
echo     public String getStatus() { return status; } >> src\model\Complaint.java
echo     public void setStatus(String status) { this.status = status; } >> src\model\Complaint.java
echo     public String getFeedback() { return feedback; } >> src\model\Complaint.java
echo     public void setFeedback(String feedback) { this.feedback = feedback; } >> src\model\Complaint.java
echo     public Integer getClosedByUserId() { return closedByUserId; } >> src\model\Complaint.java
echo     public void setClosedByUserId(Integer closedByUserId) { this.closedByUserId = closedByUserId; } >> src\model\Complaint.java
echo     @Override >> src\model\Complaint.java
echo     public String toString() { >> src\model\Complaint.java
echo         return String.format("ID: %%d ^| Asset: %%s ^| Category: %%s ^| Status: %%s", complaintId, assetNumber, category, status); >> src\model\Complaint.java
echo     } >> src\model\Complaint.java
echo } >> src\model\Complaint.java

REM Create DAO files
echo Creating DAO files...
echo package dao; > src\dao\DatabaseConnection.java
echo import java.sql.Connection; >> src\dao\DatabaseConnection.java
echo import java.sql.DriverManager; >> src\dao\DatabaseConnection.java
echo import java.sql.SQLException; >> src\dao\DatabaseConnection.java
echo public class DatabaseConnection { >> src\dao\DatabaseConnection.java
echo     private static final String URL = "jdbc:mysql://localhost:3306/etl_ups_db"; >> src\dao\DatabaseConnection.java
echo     private static final String USER = "root"; >> src\dao\DatabaseConnection.java
echo     private static final String PASSWORD = "Mohan2004"; >> src\dao\DatabaseConnection.java
echo     static { >> src\dao\DatabaseConnection.java
echo         try { >> src\dao\DatabaseConnection.java
echo             Class.forName("com.mysql.cj.jdbc.Driver"); >> src\dao\DatabaseConnection.java
echo         } catch (ClassNotFoundException e) { >> src\dao\DatabaseConnection.java
echo             System.err.println("MySQL JDBC Driver not found."); >> src\dao\DatabaseConnection.java
echo         } >> src\dao\DatabaseConnection.java
echo     } >> src\dao\DatabaseConnection.java
echo     public static Connection getConnection() throws SQLException { >> src\dao\DatabaseConnection.java
echo         return DriverManager.getConnection(URL, USER, PASSWORD); >> src\dao\DatabaseConnection.java
echo     } >> src\dao\DatabaseConnection.java
echo } >> src\dao\DatabaseConnection.java

REM Create Service files
echo Creating service files...
echo package service; > src\service\ComplaintService.java
echo import model.Complaint; >> src\service\ComplaintService.java
echo import dao.DatabaseConnection; >> src\service\ComplaintService.java
echo import java.sql.*; >> src\service\ComplaintService.java
echo import java.util.ArrayList; >> src\service\ComplaintService.java
echo import java.util.List; >> src\service\ComplaintService.java
echo public class ComplaintService { >> src\service\ComplaintService.java
echo     public boolean raiseComplaint(String assetNumber, int userId, String category, String description) { >> src\service\ComplaintService.java
echo         String sql = "INSERT INTO complaints (asset_number, raised_by_user_id, complaint_date, category, description, status) VALUES (?, ?, CURDATE(), ?, ?, 'OPEN')"; >> src\service\ComplaintService.java
echo         try (Connection conn = DatabaseConnection.getConnection(); >> src\service\ComplaintService.java
echo              PreparedStatement pstmt = conn.prepareStatement(sql)) { >> src\service\ComplaintService.java
echo             pstmt.setString(1, assetNumber); >> src\service\ComplaintService.java
echo             pstmt.setInt(2, userId); >> src\service\ComplaintService.java
echo             pstmt.setString(3, category); >> src\service\ComplaintService.java
echo             pstmt.setString(4, description); >> src\service\ComplaintService.java
echo             return pstmt.executeUpdate() > 0; >> src\service\ComplaintService.java
echo         } catch (SQLException e) { >> src\service\ComplaintService.java
echo             return false; >> src\service\ComplaintService.java
echo         } >> src\service\ComplaintService.java
echo     } >> src\service\ComplaintService.java
echo     public List^<Complaint^> getOpenComplaints() { >> src\service\ComplaintService.java
echo         List^<Complaint^> list = new ArrayList^<^>(); >> src\service\ComplaintService.java
echo         String sql = "SELECT * FROM complaints WHERE status = 'OPEN'"; >> src\service\ComplaintService.java
echo         try (Connection conn = DatabaseConnection.getConnection(); >> src\service\ComplaintService.java
echo              Statement stmt = conn.createStatement(); >> src\service\ComplaintService.java
echo              ResultSet rs = stmt.executeQuery(sql)) { >> src\service\ComplaintService.java
echo             while (rs.next()) { >> src\service\ComplaintService.java
echo                 Complaint c = new Complaint( >> src\service\ComplaintService.java
echo                     rs.getString("asset_number"), >> src\service\ComplaintService.java
echo                     rs.getInt("raised_by_user_id"), >> src\service\ComplaintService.java
echo                     rs.getString("category"), >> src\service\ComplaintService.java
echo                     rs.getString("description") >> src\service\ComplaintService.java
echo                 ); >> src\service\ComplaintService.java
echo                 c.setComplaintId(rs.getInt("complaint_id")); >> src\service\ComplaintService.java
echo                 c.setStatus(rs.getString("status")); >> src\service\ComplaintService.java
echo                 c.setFeedback(rs.getString("feedback")); >> src\service\ComplaintService.java
echo                 list.add(c); >> src\service\ComplaintService.java
echo             } >> src\service\ComplaintService.java
echo         } catch (SQLException e) { >> src\service\ComplaintService.java
echo             e.printStackTrace(); >> src\service\ComplaintService.java
echo         } >> src\service\ComplaintService.java
echo         return list; >> src\service\ComplaintService.java
echo     } >> src\service\ComplaintService.java
echo     public boolean closeComplaint(int complaintId, int engineerId, String feedback) { >> src\service\ComplaintService.java
echo         String sql = "UPDATE complaints SET status = 'CLOSED', feedback = ?, closed_by_user_id = ? WHERE complaint_id = ? AND status = 'OPEN'"; >> src\service\ComplaintService.java
echo         try (Connection conn = DatabaseConnection.getConnection(); >> src\service\ComplaintService.java
echo              PreparedStatement pstmt = conn.prepareStatement(sql)) { >> src\service\ComplaintService.java
echo             pstmt.setString(1, feedback); >> src\service\ComplaintService.java
echo             pstmt.setInt(2, engineerId); >> src\service\ComplaintService.java
echo             pstmt.setInt(3, complaintId); >> src\service\ComplaintService.java
echo             return pstmt.executeUpdate() > 0; >> src\service\ComplaintService.java
echo         } catch (SQLException e) { >> src\service\ComplaintService.java
echo             return false; >> src\service\ComplaintService.java
echo         } >> src\service\ComplaintService.java
echo     } >> src\service\ComplaintService.java
echo     public List^<Complaint^> getComplaintsByUser(int userId) { >> src\service\ComplaintService.java
echo         List^<Complaint^> list = new ArrayList^<^>(); >> src\service\ComplaintService.java
echo         String sql = "SELECT * FROM complaints WHERE raised_by_user_id = ?"; >> src\service\ComplaintService.java
echo         try (Connection conn = DatabaseConnection.getConnection(); >> src\service\ComplaintService.java
echo              PreparedStatement pstmt = conn.prepareStatement(sql)) { >> src\service\ComplaintService.java
echo             pstmt.setInt(1, userId); >> src\service\ComplaintService.java
echo             ResultSet rs = pstmt.executeQuery(); >> src\service\ComplaintService.java
echo             while (rs.next()) { >> src\service\ComplaintService.java
echo                 Complaint c = new Complaint( >> src\service\ComplaintService.java
echo                     rs.getString("asset_number"), >> src\service\ComplaintService.java
echo                     rs.getInt("raised_by_user_id"), >> src\service\ComplaintService.java
echo                     rs.getString("category"), >> src\service\ComplaintService.java
echo                     rs.getString("description") >> src\service\ComplaintService.java
echo                 ); >> src\service\ComplaintService.java
echo                 c.setComplaintId(rs.getInt("complaint_id")); >> src\service\ComplaintService.java
echo                 c.setStatus(rs.getString("status")); >> src\service\ComplaintService.java
echo                 c.setFeedback(rs.getString("feedback")); >> src\service\ComplaintService.java
echo                 list.add(c); >> src\service\ComplaintService.java
echo             } >> src\service\ComplaintService.java
echo         } catch (SQLException e) { >> src\service\ComplaintService.java
echo             e.printStackTrace(); >> src\service\ComplaintService.java
echo         } >> src\service\ComplaintService.java
echo         return list; >> src\service\ComplaintService.java
echo     } >> src\service\ComplaintService.java
echo } >> src\service\ComplaintService.java

REM Create Main.java
echo Creating Main.java...
echo import service.ComplaintService; > src\Main.java
echo import model.Complaint; >> src\Main.java
echo import dao.DatabaseConnection; >> src\Main.java
echo import java.util.Scanner; >> src\Main.java
echo import java.util.List; >> src\Main.java
echo public class Main { >> src\Main.java
echo     private static ComplaintService service = new ComplaintService(); >> src\Main.java
echo     private static Scanner scanner = new Scanner(System.in); >> src\Main.java
echo     private static int currentUserId = -1; >> src\Main.java
echo     private static String currentUserRole = ""; >> src\Main.java
echo     public static void main(String[] args) { >> src\Main.java
echo         System.out.println("========================================"); >> src\Main.java
echo         System.out.println("ETL UPS Contract Maintenance System"); >> src\Main.java
echo         System.out.println("Contract ID: 4410006102"); >> src\Main.java
echo         System.out.println("========================================"); >> src\Main.java
echo         try { >> src\Main.java
echo             DatabaseConnection.getConnection().close(); >> src\Main.java
echo             System.out.println("? Database connection successful!\n"); >> src\Main.java
echo         } catch (Exception e) { >> src\Main.java
echo             System.err.println("? Database connection failed."); >> src\Main.java
echo         } >> src\Main.java
echo         while (true) { >> src\Main.java
echo             if (currentUserId == -1) { >> src\Main.java
echo                 showLoginMenu(); >> src\Main.java
echo             } else { >> src\Main.java
echo                 showMainMenu(); >> src\Main.java
echo             } >> src\Main.java
echo         } >> src\Main.java
echo     } >> src\Main.java
echo     private static void showLoginMenu() { >> src\Main.java
echo         System.out.println("\n--- LOGIN ---"); >> src\Main.java
echo         System.out.println("1. Login (Enter User ID)"); >> src\Main.java
echo         System.out.println("2. Exit"); >> src\Main.java
echo         System.out.print("Choose: "); >> src\Main.java
echo         int choice = Integer.parseInt(scanner.nextLine()); >> src\Main.java
echo         if (choice == 1) { >> src\Main.java
echo             login(); >> src\Main.java
echo         } else if (choice == 2) { >> src\Main.java
echo             System.exit(0); >> src\Main.java
echo         } >> src\Main.java
echo     } >> src\Main.java
echo     private static void login() { >> src\Main.java
echo         System.out.print("Enter User ID: "); >> src\Main.java
echo         int userId = Integer.parseInt(scanner.nextLine()); >> src\Main.java
echo         currentUserId = userId; >> src\Main.java
echo         currentUserRole = "Coordinator"; >> src\Main.java
echo         if (userId == 4) { >> src\Main.java
echo             currentUserRole = "ServiceEngineer"; >> src\Main.java
echo         } else if (userId == 1) { >> src\Main.java
echo             currentUserRole = "EIC"; >> src\Main.java
echo         } >> src\Main.java
echo         System.out.println("Welcome! You are logged in as: " + currentUserRole); >> src\Main.java
echo     } >> src\Main.java
echo     private static void showMainMenu() { >> src\Main.java
echo         System.out.println("\n--- MAIN MENU ---"); >> src\Main.java
echo         System.out.println("1. Raise Complaint"); >> src\Main.java
echo         System.out.println("2. View My Complaints"); >> src\Main.java
echo         System.out.println("3. View Open Complaints (Engineers Only)"); >> src\Main.java
echo         System.out.println("4. Close Complaint (Engineers Only)"); >> src\Main.java
echo         System.out.println("5. Logout"); >> src\Main.java
echo         System.out.print("Choose: "); >> src\Main.java
echo         int choice = Integer.parseInt(scanner.nextLine()); >> src\Main.java
echo         switch (choice) { >> src\Main.java
echo             case 1: raiseComplaint(); break; >> src\Main.java
echo             case 2: viewMyComplaints(); break; >> src\Main.java
echo             case 3: viewOpenComplaints(); break; >> src\Main.java
echo             case 4: closeComplaint(); break; >> src\Main.java
echo             case 5: >> src\Main.java
echo                 currentUserId = -1; >> src\Main.java
echo                 currentUserRole = ""; >> src\Main.java
echo                 System.out.println("Logged out."); >> src\Main.java
echo                 break; >> src\Main.java
echo             default: System.out.println("Invalid choice."); >> src\Main.java
echo         } >> src\Main.java
echo     } >> src\Main.java
echo     private static void raiseComplaint() { >> src\Main.java
echo         if (currentUserRole.equals("ServiceEngineer")) { >> src\Main.java
echo             System.out.println("Service Engineers cannot raise complaints."); >> src\Main.java
echo             return; >> src\Main.java
echo         } >> src\Main.java
echo         System.out.println("\n--- RAISE COMPLAINT ---"); >> src\Main.java
echo         System.out.print("Enter Asset Number: "); >> src\Main.java
echo         String assetNumber = scanner.nextLine(); >> src\Main.java
echo         String[] categories = { >> src\Main.java
echo             "DC Over voltage", "Inverter Overvoltage", "Inverter Overload trip", >> src\Main.java
echo             "Inverter Limb 1 or Limb2 fault - trip", "CPU fault - trip", >> src\Main.java
echo             "Over temperature trip", "Alternate supply Under voltage", >> src\Main.java
echo             "Alternate supply Over voltage", "Alternate supply frequency out of sync limits", >> src\Main.java
echo             "Static switch transfer to Alternate", "MCB trip", "Input Under voltage", >> src\Main.java
echo             "Input Over voltage", "Battery discharging", "End of discharge", >> src\Main.java
echo             "Inverter Under voltage", "Inverter Overload", "Others" >> src\Main.java
echo         }; >> src\Main.java
echo         System.out.println("\nComplaint Categories:"); >> src\Main.java
echo         for (int i = 0; i < categories.length; i++) { >> src\Main.java
echo             System.out.println((i + 1) + ". " + categories[i]); >> src\Main.java
echo         } >> src\Main.java
echo         System.out.print("Select category number: "); >> src\Main.java
echo         int catIndex = Integer.parseInt(scanner.nextLine()) - 1; >> src\Main.java
echo         if (catIndex < 0 || catIndex >= categories.length) { >> src\Main.java
echo             System.out.println("Invalid category."); >> src\Main.java
echo             return; >> src\Main.java
echo         } >> src\Main.java
echo         System.out.print("Enter complaint description: "); >> src\Main.java
echo         String description = scanner.nextLine(); >> src\Main.java
echo         boolean success = service.raiseComplaint(assetNumber, currentUserId, categories[catIndex], description); >> src\Main.java
echo         if (success) { >> src\Main.java
echo             System.out.println("? Complaint raised successfully!"); >> src\Main.java
echo         } else { >> src\Main.java
echo             System.out.println("? Failed to raise complaint."); >> src\Main.java
echo         } >> src\Main.java
echo     } >> src\Main.java
echo     private static void viewMyComplaints() { >> src\Main.java
echo         System.out.println("\n--- MY COMPLAINTS ---"); >> src\Main.java
echo         List^<Complaint^> myComplaints = service.getComplaintsByUser(currentUserId); >> src\Main.java
echo         if (myComplaints.isEmpty()) { >> src\Main.java
echo             System.out.println("You have not raised any complaints."); >> src\Main.java
echo             return; >> src\Main.java
echo         } >> src\Main.java
echo         for (Complaint c : myComplaints) { >> src\Main.java
echo             System.out.println(c); >> src\Main.java
echo             if (c.getStatus().equals("CLOSED")) { >> src\Main.java
echo                 System.out.println("   Feedback: " + c.getFeedback()); >> src\Main.java
echo             } >> src\Main.java
echo         } >> src\Main.java
echo     } >> src\Main.java
echo     private static void viewOpenComplaints() { >> src\Main.java
echo         if (!currentUserRole.equals("ServiceEngineer")) { >> src\Main.java
echo             System.out.println("Only Service Engineers can view open complaints."); >> src\Main.java
echo             return; >> src\Main.java
echo         } >> src\Main.java
echo         System.out.println("\n--- OPEN COMPLAINTS ---"); >> src\Main.java
echo         List^<Complaint^> openComplaints = service.getOpenComplaints(); >> src\Main.java
echo         if (openComplaints.isEmpty()) { >> src\Main.java
echo             System.out.println("No open complaints."); >> src\Main.java
echo             return; >> src\Main.java
echo         } >> src\Main.java
echo         for (Complaint c : openComplaints) { >> src\Main.java
echo             System.out.println(c); >> src\Main.java
echo         } >> src\Main.java
echo     } >> src\Main.java
echo     private static void closeComplaint() { >> src\Main.java
echo         if (!currentUserRole.equals("ServiceEngineer")) { >> src\Main.java
echo             System.out.println("Only Service Engineers can close complaints."); >> src\Main.java
echo             return; >> src\Main.java
echo         } >> src\Main.java
echo         System.out.println("\n--- CLOSE COMPLAINT ---"); >> src\Main.java
echo         List^<Complaint^> openComplaints = service.getOpenComplaints(); >> src\Main.java
echo         if (openComplaints.isEmpty()) { >> src\Main.java
echo             System.out.println("No open complaints to close."); >> src\Main.java
echo             return; >> src\Main.java
echo         } >> src\Main.java
echo         System.out.print("Enter Complaint ID to close: "); >> src\Main.java
echo         int complaintId = Integer.parseInt(scanner.nextLine()); >> src\Main.java
echo         System.out.print("Enter feedback: "); >> src\Main.java
echo         String feedback = scanner.nextLine(); >> src\Main.java
echo         boolean success = service.closeComplaint(complaintId, currentUserId, feedback); >> src\Main.java
echo         if (success) { >> src\Main.java
echo             System.out.println("? Complaint closed successfully!"); >> src\Main.java
echo         } else { >> src\Main.java
echo             System.out.println("? Failed to close complaint."); >> src\Main.java
echo         } >> src\Main.java
echo     } >> src\Main.java
echo } >> src\Main.java

REM Compile everything
echo.
echo Compiling all files...
javac -cp "lib\mysql-connector-j-9.6.0.jar" -d . src\model\*.java src\dao\*.java src\service\*.java src\Main.java

REM Run the application
echo.
echo Running Main...
java -cp ".;lib\mysql-connector-j-9.6.0.jar" Main

pause