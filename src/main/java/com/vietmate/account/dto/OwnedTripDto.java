package com.vietmate.account.dto;

public class OwnedTripDto {

    private Long id;
    private String title;
    private String status;
    private String destination;

    public OwnedTripDto() {
    }

    public OwnedTripDto(Long id, String title, String status, String destination) {
        this.id = id;
        this.title = title;
        this.status = status;
        this.destination = destination;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDestination() {
        return destination;
    }

    public void setDestination(String destination) {
        this.destination = destination;
    }

    public String getStatusDisplay() {
        if ("ONGOING".equalsIgnoreCase(status)) {
            return "Đang diễn ra";
        } else if ("UPCOMING".equalsIgnoreCase(status)) {
            return "Sắp diễn ra";
        } else if ("DRAFT".equalsIgnoreCase(status)) {
            return "Bản nháp";
        } else if ("COMPLETED".equalsIgnoreCase(status)) {
            return "Đã hoàn thành";
        }
        return status != null ? status : "";
    }
}

