package com.vietmate.advertising.entity;

/** Status and type columns of the advertising tables, stored as upper-case names. */
public final class AdEnums {

    private AdEnums() {
    }

    public enum Placement { LEFT, RIGHT }

    public enum PartnerStatus { ACTIVE, BLOCKED }

    /** Business type of a partner (UC133, chk_partners_type). */
    public enum BusinessType { HOTEL, RESTAURANT, TOUR, TRANSPORT, SHOP, OTHER }

    public enum BannerStatus { PENDING, RUNNING, REJECTED, PAUSED, CANCELLED, ENDED }

    public enum StatementStatus { OPEN, UNPAID, PAID, OVERDUE }

    public enum PaymentStatus { PENDING, APPROVED, REJECTED }
}
