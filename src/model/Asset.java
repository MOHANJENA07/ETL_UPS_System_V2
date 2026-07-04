package model;

public class Asset {
    private String assetNumber;
    private String location;
    private String department;
    private String zone;
    private String ratings;

    public Asset(String assetNumber, String location, String department, String zone, String ratings) {
        this.assetNumber = assetNumber;
        this.location = location;
        this.department = department;
        this.zone = zone;
        this.ratings = ratings;
    }

    public String getAssetNumber() { return assetNumber; }
    public String getLocation() { return location; }
    public String getDepartment() { return department; }
    public String getZone() { return zone; }
    public String getRatings() { return ratings; }

    @Override
    public String toString() {
        return assetNumber + " - " + location + " (" + department + ")";
    }
}