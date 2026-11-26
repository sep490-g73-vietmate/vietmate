/**
 * Advertising module (FE-09, BF-05, UC133 – UC156, BR-26 – BR-34). Owner and coder: Bắc (19/11/2026).
 * Prepaid wallet model: an ID-verified Traveler registers a partner profile with a tax code and a business licence
 * (PartnerService) that the Admin approves (UC155, UC156, BR-34), tops up the wallet by bank
 * transfer approved by the Admin (WalletService), runs campaigns with 1 – 3 banners (CampaignService); banners are picked by
 * AdSelector / AdDisplayService (5 slots per position and province / city) and every valid click is charged from the wallet
 * in one transaction through WalletLedger; the Admin side is AdvertisingAdminService; jobs JOB-08 – JOB-10.
 * Tables: partners, ad_prices, ad_campaigns, ad_banners, ad_topups, ad_impressions, ad_clicks, ad_click_disputes,
 * ad_wallet_transactions, ad_daily_stats.
 */
package com.vietmate.advertising;
