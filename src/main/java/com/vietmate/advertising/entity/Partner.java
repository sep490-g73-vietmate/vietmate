package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Partner profile of an ID-verified Traveler with its prepaid advertising wallet (table partners, UC133, UC134, BR-26, BR-27);
 * tax code + business licence checked by the Admin (UC155, UC156, BR-34).
 * The balance changes only through {@link com.vietmate.advertising.service.impl.WalletLedger}.
 */
@Entity
@Table(name = "partners")
public class Partner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "business_name", nullable = false, length = 150)
    private String businessName;

    @Enumerated(EnumType.STRING)
    @Column(name = "business_type", nullable = false, length = 30)
    private AdEnums.BusinessType businessType;

    @Column(name = "tax_code", nullable = false, length = 14)
    private String taxCode;

    /** Business licence under private/partner-licences (BR-34). */
    @Column(name = "licence_path", nullable = false, length = 300)
    private String licencePath;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 20)
    private AdEnums.PartnerVerification verificationStatus = AdEnums.PartnerVerification.PENDING;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "phone_number", nullable = false, length = 20)
    private String phoneNumber;

    @Column(name = "contact_email", nullable = false, length = 100)
    private String contactEmail;

    @Column(name = "wallet_balance", nullable = false, precision = 12, scale = 0)
    private BigDecimal walletBalance = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AdEnums.PartnerStatus status = AdEnums.PartnerStatus.ACTIVE;

    @Column(name = "locked_reason", length = 500)
    private String lockedReason;

    @Column(name = "low_balance_alerted_on")
    private LocalDate lowBalanceAlertedOn;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    public boolean isActive() {
        return status == AdEnums.PartnerStatus.ACTIVE;
    }

    /** BR-34: only a partner whose documents were approved may top up and create campaigns. */
    public boolean isApproved() {
        return verificationStatus == AdEnums.PartnerVerification.APPROVED;
    }

    /** Back to the Admin's queue after a document change or a new submission after a rejection. */
    public void resubmit() {
        verificationStatus = AdEnums.PartnerVerification.PENDING;
        reviewedBy = null;
        reviewedAt = null;
        rejectReason = null;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public AdEnums.BusinessType getBusinessType() { return businessType; }
    public void setBusinessType(AdEnums.BusinessType businessType) { this.businessType = businessType; }
    public String getTaxCode() { return taxCode; }
    public void setTaxCode(String taxCode) { this.taxCode = taxCode; }
    public String getLicencePath() { return licencePath; }
    public void setLicencePath(String licencePath) { this.licencePath = licencePath; }
    public AdEnums.PartnerVerification getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(AdEnums.PartnerVerification verificationStatus) { this.verificationStatus = verificationStatus; }
    public Long getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    public BigDecimal getWalletBalance() { return walletBalance; }
    public void setWalletBalance(BigDecimal walletBalance) { this.walletBalance = walletBalance; }
    public AdEnums.PartnerStatus getStatus() { return status; }
    public void setStatus(AdEnums.PartnerStatus status) { this.status = status; }
    public String getLockedReason() { return lockedReason; }
    public void setLockedReason(String lockedReason) { this.lockedReason = lockedReason; }
    public LocalDate getLowBalanceAlertedOn() { return lowBalanceAlertedOn; }
    public void setLowBalanceAlertedOn(LocalDate lowBalanceAlertedOn) { this.lowBalanceAlertedOn = lowBalanceAlertedOn; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
