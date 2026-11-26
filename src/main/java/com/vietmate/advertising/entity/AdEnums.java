package com.vietmate.advertising.entity;

/** Status and type columns of the advertising tables, stored as upper-case names (FE-09). */
public final class AdEnums {

    private AdEnums() {
    }

    /** HOME = columns of the home page (nationwide campaigns only); PROVINCE = trip and itinerary pages of a province / city. */
    public enum Placement { HOME, PROVINCE }

    public enum BusinessType { HOTEL, RESTAURANT, TOUR, TRANSPORT, SHOP, OTHER }

    /** BR-26: a LOCKED partner keeps its wallet; its campaigns are suspended. */
    public enum PartnerStatus { ACTIVE, LOCKED }

    /** BR-34: the Admin checks the tax code and the business licence (UC155, UC156). */
    public enum PartnerVerification { PENDING, APPROVED, REJECTED }

    public enum CampaignStatus { PENDING, REJECTED, ACTIVE, PAUSED, SUSPENDED, ENDED, CANCELLED }

    public enum BannerStatus { PENDING, APPROVED, REJECTED, REMOVED }

    public enum TopUpStatus { PENDING, APPROVED, REJECTED, CANCELLED }

    public enum TransactionType { TOP_UP, CLICK_CHARGE, ADJUSTMENT }

    /** Why a click was not charged (BR-31). */
    public enum InvalidReason { NO_IMPRESSION, DUPLICATE, OWN_CLICK, SUSPICIOUS, BOT, NOT_ELIGIBLE }

    public enum DisputeStatus { PENDING, ACCEPTED, REJECTED }

    /** Page on which a banner was shown. */
    public enum AdPage { HOME, TRIP, ITINERARY }
}
