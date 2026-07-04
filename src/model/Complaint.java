package model;

import java.time.LocalDate;

public class Complaint {
    private int complaintId;
    private String assetNumber;
    private int raisedByUserId;
    private LocalDate complaintDate;
    private String category;
    private String description;
    private String status;
    private String feedback;
    private Integer closedByUserId;

    public Complaint(String assetNumber, int raisedByUserId, String category, String description) {
        this.assetNumber = assetNumber;
        this.raisedByUserId = raisedByUserId;
        this.complaintDate = LocalDate.now();
        this.category = category;
        this.description = description;
        this.status = "OPEN";
        this.feedback = "";
        this.closedByUserId = null;
    }

    public int getComplaintId() { return complaintId; }
    public void setComplaintId(int complaintId) { this.complaintId = complaintId; }
    public String getAssetNumber() { return assetNumber; }
    public int getRaisedByUserId() { return raisedByUserId; }
    public LocalDate getComplaintDate() { return complaintDate; }
    public String getCategory() { return category; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getFeedback() { return feedback; }
    public void setFeedback(String feedback) { this.feedback = feedback; }
    public Integer getClosedByUserId() { return closedByUserId; }
    public void setClosedByUserId(Integer closedByUserId) { this.closedByUserId = closedByUserId; }

    @Override
    public String toString() {
        return String.format("ID: %d | Asset: %s | Date: %s | Category: %s | Status: %s",
                complaintId, assetNumber, complaintDate, category, status);
    }
}