package com.vietmate.ai.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_wallets")
public class AiWallet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(name = "balance", nullable = false)
    private Integer balance = 0;

    @Column(name = "lifetime_earned", nullable = false)
    private Integer lifetimeEarned = 0;

    @Column(name = "lifetime_spent", nullable = false)
    private Integer lifetimeSpent = 0;

    @Column(name = "last_checkin_on")
    private LocalDate lastCheckinOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Integer getBalance() { return balance; }
    public void setBalance(Integer balance) { this.balance = balance; }
    public Integer getLifetimeEarned() { return lifetimeEarned; }
    public void setLifetimeEarned(Integer lifetimeEarned) { this.lifetimeEarned = lifetimeEarned; }
    public Integer getLifetimeSpent() { return lifetimeSpent; }
    public void setLifetimeSpent(Integer lifetimeSpent) { this.lifetimeSpent = lifetimeSpent; }
    public LocalDate getLastCheckinOn() { return lastCheckinOn; }
    public void setLastCheckinOn(LocalDate lastCheckinOn) { this.lastCheckinOn = lastCheckinOn; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
