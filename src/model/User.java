package model;

public class User {
    private int userId;
    private String name;
    private String role;
    private String zone;

    public User(int userId, String name, String role, String zone) {
        this.userId = userId;
        this.name = name;
        this.role = role;
        this.zone = zone;
    }

    public int getUserId() { return userId; }
    public String getName() { return name; }
    public String getRole() { return role; }
    public String getZone() { return zone; }

    @Override
    public String toString() {
        return name + " (" + role + ")";
    }
}