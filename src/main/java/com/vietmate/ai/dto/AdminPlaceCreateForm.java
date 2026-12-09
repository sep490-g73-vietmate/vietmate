package com.vietmate.ai.dto;

import java.math.BigDecimal;

/**
 * Form payload for Admin "Thêm địa điểm mới" based on VietMate's curated place Excel template.
 */
public class AdminPlaceCreateForm {

    private String name;
    private String province;
    private String address;
    private String placeType;
    private BigDecimal ticketAdult;
    private BigDecimal ticketChild;
    private String openTime;
    private String closeTime;
    private String openDays;
    private String visitMinutes;
    private String visitWindow;
    private String indoorOutdoor;
    private String sunView;
    private String dressCode;
    private String highlights;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private String sourceUrl;
    private String note;
    private boolean syncNow = true;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getProvince() { return province; }
    public void setProvince(String province) { this.province = province; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPlaceType() { return placeType; }
    public void setPlaceType(String placeType) { this.placeType = placeType; }
    public BigDecimal getTicketAdult() { return ticketAdult; }
    public void setTicketAdult(BigDecimal ticketAdult) { this.ticketAdult = ticketAdult; }
    public BigDecimal getTicketChild() { return ticketChild; }
    public void setTicketChild(BigDecimal ticketChild) { this.ticketChild = ticketChild; }
    public String getOpenTime() { return openTime; }
    public void setOpenTime(String openTime) { this.openTime = openTime; }
    public String getCloseTime() { return closeTime; }
    public void setCloseTime(String closeTime) { this.closeTime = closeTime; }
    public String getOpenDays() { return openDays; }
    public void setOpenDays(String openDays) { this.openDays = openDays; }
    public String getVisitMinutes() { return visitMinutes; }
    public void setVisitMinutes(String visitMinutes) { this.visitMinutes = visitMinutes; }
    public String getVisitWindow() { return visitWindow; }
    public void setVisitWindow(String visitWindow) { this.visitWindow = visitWindow; }
    public String getIndoorOutdoor() { return indoorOutdoor; }
    public void setIndoorOutdoor(String indoorOutdoor) { this.indoorOutdoor = indoorOutdoor; }
    public String getSunView() { return sunView; }
    public void setSunView(String sunView) { this.sunView = sunView; }
    public String getDressCode() { return dressCode; }
    public void setDressCode(String dressCode) { this.dressCode = dressCode; }
    public String getHighlights() { return highlights; }
    public void setHighlights(String highlights) { this.highlights = highlights; }
    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }
    public String getSourceUrl() { return sourceUrl; }
    public void setSourceUrl(String sourceUrl) { this.sourceUrl = sourceUrl; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public boolean isSyncNow() { return syncNow; }
    public void setSyncNow(boolean syncNow) { this.syncNow = syncNow; }
}
