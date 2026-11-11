package com.vietmate.advertising.entity;

import jakarta.persistence.*;

/** A Traveler registered as an advertiser (table partners). The Admin side only reads it and changes the status. */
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

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AdEnums.PartnerStatus status = AdEnums.PartnerStatus.ACTIVE;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public AdEnums.PartnerStatus getStatus() { return status; }
    public void setStatus(AdEnums.PartnerStatus status) { this.status = status; }
}
