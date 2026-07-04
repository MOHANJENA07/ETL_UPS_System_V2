import service.ComplaintService;
import model.Complaint;
import dao.DatabaseConnection;
import java.util.Scanner;
import java.util.List;

public class Main {
    private static ComplaintService service = new ComplaintService();
    private static Scanner scanner = new Scanner(System.in);
    private static int currentUserId = -1;
    private static String currentUserRole = "";
    
    public static void main(String[] args) {
        System.out.println("========================================");
        System.out.println("ETL UPS Contract Maintenance System");
        System.out.println("Contract ID: 4410006102");
        System.out.println("========================================");
        
        // Test database connection on startup
        try {
            DatabaseConnection.getConnection().close();
            System.out.println("✅ Database connection successful!\n");
        } catch (Exception e) {
            System.err.println("⚠️ Database connection failed. Make sure MySQL is running.");
            System.err.println("Proceeding with in-memory mode (limited functionality).\n");
        }
        
        while (true) {
            if (currentUserId == -1) {
                showLoginMenu();
            } else {
                showMainMenu();
            }
        }
    }
    
    private static void showLoginMenu() {
        System.out.println("\n--- LOGIN ---");
        System.out.println("1. Login (Enter User ID)");
        System.out.println("2. Exit");
        System.out.print("Choose: ");
        
        int choice = Integer.parseInt(scanner.nextLine());
        
        if (choice == 1) {
            login();
        } else if (choice == 2) {
            System.exit(0);
        }
    }
    
    private static void login() {
        System.out.print("Enter User ID: ");
        int userId = Integer.parseInt(scanner.nextLine());
        
        // For demo purposes, we'll accept any valid user ID
        // In real system, you would validate against database
        currentUserId = userId;
        currentUserRole = "Coordinator"; // Default role for demo
        
        if (userId == 4) {
            currentUserRole = "ServiceEngineer";
        } else if (userId == 1) {
            currentUserRole = "EIC";
        }
        
        System.out.println("Welcome! You are logged in as: " + currentUserRole);
    }
    
    private static void showMainMenu() {
        System.out.println("\n--- MAIN MENU ---");
        System.out.println("1. Raise Complaint");
        System.out.println("2. View My Complaints");
        System.out.println("3. View Open Complaints (Engineers Only)");
        System.out.println("4. Close Complaint (Engineers Only)");
        System.out.println("5. Logout");
        System.out.print("Choose: ");
        
        int choice = Integer.parseInt(scanner.nextLine());
        
        switch (choice) {
            case 1:
                raiseComplaint();
                break;
            case 2:
                viewMyComplaints();
                break;
            case 3:
                viewOpenComplaints();
                break;
            case 4:
                closeComplaint();
                break;
            case 5:
                currentUserId = -1;
                currentUserRole = "";
                System.out.println("Logged out.");
                break;
            default:
                System.out.println("Invalid choice.");
        }
    }
    
    private static void raiseComplaint() {
        if (currentUserRole.equals("ServiceEngineer")) {
            System.out.println("Service Engineers cannot raise complaints.");
            return;
        }
        
        System.out.println("\n--- RAISE COMPLAINT ---");
        System.out.print("Enter Asset Number (e.g., 08091632-33): ");
        String assetNumber = scanner.nextLine();
        
        String[] categories = {
            "DC Over voltage", "Inverter Overvoltage", "Inverter Overload trip",
            "Inverter Limb 1 or Limb2 fault - trip", "CPU fault - trip",
            "Over temperature trip", "Alternate supply Under voltage",
            "Alternate supply Over voltage", "Alternate supply frequency out of sync limits",
            "Static switch transfer to Alternate", "MCB trip", "Input Under voltage",
            "Input Over voltage", "Battery discharging", "End of discharge",
            "Inverter Under voltage", "Inverter Overload", "Others"
        };
        
        System.out.println("\nComplaint Categories:");
        for (int i = 0; i < categories.length; i++) {
            System.out.println((i + 1) + ". " + categories[i]);
        }
        
        System.out.print("Select category number: ");
        int catIndex = Integer.parseInt(scanner.nextLine()) - 1;
        
        if (catIndex < 0 || catIndex >= categories.length) {
            System.out.println("Invalid category.");
            return;
        }
        
        System.out.print("Enter complaint description: ");
        String description = scanner.nextLine();
        
        boolean success = service.raiseComplaint(assetNumber, currentUserId,
                categories[catIndex], description);
        
        if (success) {
            System.out.println("✅ Complaint raised successfully!");
        } else {
            System.out.println("❌ Failed to raise complaint.");
        }
    }
    
    private static void viewMyComplaints() {
        System.out.println("\n--- MY COMPLAINTS ---");
        List<Complaint> myComplaints = service.getComplaintsByUser(currentUserId);
        
        if (myComplaints.isEmpty()) {
            System.out.println("You have not raised any complaints.");
            return;
        }
        
        for (Complaint c : myComplaints) {
            System.out.println(c);
            if (c.getStatus().equals("CLOSED")) {
                System.out.println("   Feedback: " + c.getFeedback());
            }
        }
    }
    
    private static void viewOpenComplaints() {
        if (!currentUserRole.equals("ServiceEngineer")) {
            System.out.println("Only Service Engineers can view open complaints.");
            return;
        }
        
        System.out.println("\n--- OPEN COMPLAINTS ---");
        List<Complaint> openComplaints = service.getOpenComplaints();
        
        if (openComplaints.isEmpty()) {
            System.out.println("No open complaints.");
            return;
        }
        
        for (Complaint c : openComplaints) {
            System.out.println(c);
        }
    }
    
    private static void closeComplaint() {
        if (!currentUserRole.equals("ServiceEngineer")) {
            System.out.println("Only Service Engineers can close complaints.");
            return;
        }
        
        List<Complaint> openComplaints = service.getOpenComplaints();
        if (openComplaints.isEmpty()) {
            System.out.println("No open complaints to close.");
            return;
        }
        
        System.out.println("\n--- CLOSE COMPLAINT ---");
        for (Complaint c : openComplaints) {
            System.out.println(c);
        }
        
        System.out.print("Enter Complaint ID to close: ");
        int complaintId = Integer.parseInt(scanner.nextLine());
        
        System.out.print("Enter feedback: ");
        String feedback = scanner.nextLine();
        
        boolean success = service.closeComplaint(complaintId, currentUserId, feedback);
        if (success) {
            System.out.println("✅ Complaint closed successfully!");
        } else {
            System.out.println("❌ Failed to close complaint. Check ID and permissions.");
        }
    }
}