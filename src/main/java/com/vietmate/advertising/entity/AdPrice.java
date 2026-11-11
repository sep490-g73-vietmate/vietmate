package com.vietmate.advertising.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Price of one side of the home page from a date on (UC144). Old rows are kept; a banner keeps its approval price. */
@Entity
@Table(name = "ad_prices")
public class AdPrice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "placement", nullable = false, length = 20)
    private AdEnums.Placement placement;

    @Column(name = "fixed_fee_per_cycle", nullable = false, precision = 12, scale = 0)
    private BigDecimal fixedFeePerCycle;

    @Column(name = "cpc_price", nullable = false, precision = 12, scale = 0)
    private BigDecimal cpcPrice;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "created_by")
    private Long createdBy;

    public AdPrice() {
    }

    public AdPrice(AdEnums.Placement placement, BigDecimal fixedFeePerCycle, BigDecimal cpcPrice,
                   LocalDate effectiveFrom, Long createdBy) {
        this.placement = placement;
        this.fixedFeePerCycle = fixedFeePerCycle;
        this.cpcPrice = cpcPrice;
        this.effectiveFrom = effectiveFrom;
        this.createdBy = createdBy;
    }

    public Long getId() { return id; }
    public AdEnums.Placement getPlacement() { return placement; }
    public BigDecimal getFixedFeePerCycle() { return fixedFeePerCycle; }
    public BigDecimal getCpcPrice() { return cpcPrice; }
    public LocalDate getEffectiveFrom() { return effectiveFrom; }
    public Long getCreatedBy() { return createdBy; }
}
