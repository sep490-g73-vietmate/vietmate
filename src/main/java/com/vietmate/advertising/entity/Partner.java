package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * A Traveler registered as an advertiser (table partners). Created and edited by the partner (UC133, UC134 – Tỉnh,
 * W11-4.1); the Admin side only reads it and changes the status.
 */
@Entity
@Table(name = "partners")
public class Partner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "business_name", nullable = false, length = 150)
    private String businessName;

    /** HOTEL, RESTAURANT, TOUR, TRANSPORT, SHOP or OTHER (chk_partners_type). */
    @Enumerated(EnumType.STRING)
    @Column(name = "business_type", nullable = false, length = 30)
    private AdEnums.BusinessType businessType;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "phone_number", nullable = false, length = 20)
    private String phoneNumber;

    @Column(name = "contact_email", nullable = false, length = 100)
    private String contactEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AdEnums.PartnerStatus status = AdEnums.PartnerStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public AdEnums.BusinessType getBusinessType() { return businessType; }
    public void setBusinessType(AdEnums.BusinessType businessType) { this.businessType = businessType; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public AdEnums.PartnerStatus getStatus() { return status; }
    public void setStatus(AdEnums.PartnerStatus status) { this.status = status; }
}
