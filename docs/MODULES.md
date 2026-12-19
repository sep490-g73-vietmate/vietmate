# VietMate – modules and owners

The code is split into **modules**, one folder per module. Each module has **one keeper**: the person
who knows the module best and reviews every Pull Request that touches it. **Who codes what in a given
week is decided by the weekly report** (sheet `WeekNN`), not by this table: a module can be coded by
several people (column "Coded by").

Use case numbers are the 150 single use cases UC001 – UC150 of the SRS (UC List, 25/10/2026).
Last updated: 19/11/2026 (Bắc codes the whole advertising module with the prepaid wallet model). Before: 18/11/2026 (Tùng codes the AI coins of the user in the `ai` module during iteration 3). Before: 12/11/2026 (Bắc fixes the UI of every module for iteration 2 – Admin left menu, trip-space left menu and smooth navigation, expense page, home page – and the open AI / map items of Tùng: google-genai removal, map tiles through the server, category place search; logic and tests stay with the keepers). Before: 07/11/2026 (supervisor: iteration 3 = advertising, re-testing and small parts outside the main flow; iteration 2 = main flow
and group content; moved to iteration 3: UC066 new-owner vote, history / ratings / recommended trips, JOB-03, WebSocket chat). Update this file in the same Pull Request as any change of
module, keeper or tables.

## Who owns what

| Module | Keeper | Coded by (use cases, iteration) | Tables (`database/vietmate.sql`) |
|---|---|---|---|
| `account` | Long | Long: UC001 – UC005, UC010 – UC013, UC016 (iter 1) · Tỉnh: UC014, UC015 privacy / notification settings, UC019 profile by privacy (iter 1) · Bắc: UC017 submit ID verification (iter 1) | users, travel_profiles, auth_tokens, user_settings, id_verifications |
| `itinerary` | Bắc | Bắc: UC026 – UC040 my itineraries, activities, transport (iter 1); UC046 – UC050 publish, share, copy (iter 2) · AI parts UC041 – UC045 through the `ai` module (Tùng, iter 2) | trips, itinerary_days, activities, budget_items, transports, feasibility_checks |
| `member` | Bắc | Bắc: UC020 – UC022, UC057, UC059, UC060, UC063 – UC065, UC101 – UC107, UC111 (iter 2), UC066 (iter 3); TripPermissionService for every trip module | trip_members, invitations, owner_elections, owner_election_votes, trip_criteria, itinerary_reviews, review_votes |
| `ai` | Tùng | Tùng: UC041, UC042, UC044, UC045, API-01, AI training (iter 2) · JOB-06 nightly place index sync `ai.job.PlaceIndexSyncJob` (03:30, incremental, added by Bắc 12/12 on top of Tùng's re-index service) · UC043 feasibility check with Tỉnh (iter 2) · AI coins of the user (iter 3, decided 18/11: 30 free coins / month, AI itinerary 10, regenerate a part 3, fix suggestions 2, no coins = no AI call, no coin sales; UC / MSG / BR numbers from Bắc when the R3 spec is written) · Bắc (27/11, W12-6.5 / 6.6 / 6.10, Tùng reviews): post-processing after the AI answer – `FinalPlanValidator` + `SightTiming` (no daytime-only sight in the evening, day ends 22:00 / 23:59 late night, full-day places, idle sessions filled with nearby sights), meal / overnight cards as MEAL / STAY priced by `TripCostEstimator`, nearby restaurants / hotels within 2 → 5 km (lodging 5 → 10 km, rural 20 km) chosen only from the list the server offered, "Bỏ chọn", `trips.ai_options` reused by UC042, re-plan proposal kept on the server (BR-04) | – (saves through the itinerary services) · iter 3: a coin table for the AI coins (to add to vietmate.sql) |
| `place` | Tỉnh | Tỉnh: UC031 place search, UC058 trip route (iter 1, coded 29/10 – Tùng reviews), UC061, UC062 live location (iter 2); Google Maps clients API-02 – API-05 · Bắc: map tiles through the server, category search (DEF-16, DEF-17, 12/11), PlaceStatsService for the home page | places, location_shares |
| `discovery` | Tỉnh | Tỉnh: UC006 – UC009, UC023, UC024, UC051 – UC054, UC108 – UC110 public trips, match score, favourites, join requests (iter 2) | join_requests, favorite_trips |
| `community` | Long | Long: UC068 – UC070, UC112, UC113 chat and activity suggestions; posts, comments, album (part of UC071 – UC096) (iter 2) | posts, photos, comments, messages |
| `groupplan` | Long | Long: activity suggestions (iter 2) · Tỉnh: polls, notes, checklist (part of UC071 – UC096, iter 2; Long reviews) | activity_suggestions, polls, poll_options, poll_votes, checklist_items, group_notes |
| `expense` | Tỉnh | Tỉnh: UC097 – UC100, UC114 – UC116 shared expenses and settlement (iter 2) · Tỉnh: UC165 – UC167 split rounds with closing the books, report a wrong expense, split history SCR-58 (W13-2.1) · Bắc: page layout SCR-31 (W10-3.17, 12/11) | expense_splits, expenses, expense_shares, settlements |
| `history` | Bắc | Long: UC055, UC056, UC067, UC117, UC118 trip history, ratings, recommended trips (iter 3; Bắc keeps the module and reviews, decided 11/11) | companion_reviews, recommended_trips |
| `notification` | Long | Tỉnh: NotificationService used by every module (iter 1) · Ánh: notification page UC018 (iter 1) | notifications |
| `admin` | Tỉnh | Tỉnh: UC025, UC120 – UC122, UC126 – UC132 reports, users (iter 2) · Bắc: UC119 overview and analytics tab (iter 2, moved 05/11), UC123 – UC125 ID verification review, JOB-05 (iter 1) · Bắc: Admin layout with the left menu (W10-3.18, 12/11) | report_categories, violation_reports |
| `advertising` | Bắc | Bắc codes all of it (decided 19/11: prepaid wallet + campaigns, Tùng and Tỉnh no longer in this module; Bắc may hand parts back later): UC133 – UC154 – partner profile, wallet and top-ups, campaigns with 1 – 3 banners, display by position and province / city, click charging (BR-26 – BR-33), Admin review of banners and top-ups, campaigns, partners, click disputes, prices, report, JOB-08 – JOB-10 (built 19/11, /partner-profile, /campaigns, /wallet, /ads/click, /admin/advertising) | partners, ad_prices, ad_campaigns, ad_banners, ad_topups, ad_impressions, ad_clicks, ad_click_disputes, ad_wallet_transactions, ad_daily_stats |
| `common` | Tỉnh: `config`, `security`, `exception`, `mail` (API-06), `storage`, `job`, `util` · Long: `web`, `templates/layout`, `static/css`, `static/img` | Tỉnh: security, file storage, error pages (iter 1) · Bắc: SCR-01 landing page links and search box (iter 1, 29/10), home page redone, smooth navigation `static/js/nav.js`, trip-space menu `itinerary/fragments/trip-nav` (W10-3.16, 3.19, 12/11) | – |
| `scheduler` | Tỉnh | Tỉnh: scheduled jobs JOB-02 auto-unpublish, JOB-03 trip reminders, JOB-04 join request expiry (iter 2, R4 IV.4); each job calls one service method of the module that owns the data (JOB-07 is `member.job.OwnerVoteCloseJob` of Bắc, JOB-01 / JOB-05 stay in `common.job` / `account.job`, JOB-06 is `ai.job.PlaceIndexSyncJob`) | – |

Ánh owns no module: Ánh writes the system test cases, runs the system / integration / regression
tests and codes the notification page. Everybody writes the unit tests of the code they write.
The screens (SCR-xx) of each use case are in SRS section I.5.2 (Screen List).

## Where the files of a module go

```
src/main/java/com/vietmate/<module>/
    controller/   <Name>Controller      – pages and form handlers (return Thymeleaf views)
    service/      <Name>Service (+ impl) – business rules (GBR-xx), transactions
    repository/   <Entity>Repository    – Spring Data JPA
    entity/       <Entity>              – mapped to the module's tables (database first)
    dto/          <Action><Entity>Request, <Entity>View
    client/       external API clients (place: PlacesClient, RoutesClient)
    job/          scheduled jobs of the module (JOB-xx)
    websocket/    STOMP handlers (community: chat, place: live location)
src/main/resources/templates/<module>/<page>.html
src/main/resources/messages/<module>.properties
src/test/java/com/vietmate/<module>/...  – unit tests of the module
```

## Rules

1. **Code only what the weekly report gives you.** Before starting a function, pull `develop` and check
   that nobody has done it yet; if the task is not in this week's sheet, ask Bắc first.
2. **Several people in one module:** the keeper reviews the Pull Request. Need something from another
   module? Call its **service** (never its repository) and ask the keeper to add the method you need.
3. **Shared entities:** `User` belongs to `account`, `Trip` to `itinerary`, `TripMember` to `member`.
   Other modules may reference them in their entities but do not change them.
4. **Pages used by several modules** (e.g. Itinerary Details SCR-12 shows the feasibility panel,
   the route map and the activities): the page owner keeps the page; the other people put their part
   in `templates/<their module>/fragments/*.html` and the page includes it with `th:replace`.
5. **Database:** `database/vietmate.sql` has one section per module (`-- MODULE <name> – owner: X`).
   Tỉnh keeps the script; send changes to Tỉnh. After any change, tell the team to re-run, in this order:
   `vietmate.sql`, `seed.sql`, `places_ticket_hours_7dest.sql`, `places_ticket_hours_15dest.sql`,
   `sample_itineraries.sql` (15 sample itineraries, page "Lịch trình mẫu"; safe to run on a server with real data).
   The pictures used by `seed.sql` are in `src/main/resources/seed-uploads/` and are copied to `uploads/` when the
   application starts (`SeedUploadsInstaller`), so no zip has to be sent. A new sample picture goes into that folder.
6. **Shared files have one keeper:** `pom.xml`, `application.properties`, `common/config`,
   `common/security` → Tỉnh; `templates/layout`, `static/css`, `static/js/tailwind-config.js` → Long.
   Ask the keeper instead of editing them yourself.
7. **Messages:** user-facing text goes into `messages/<module>.properties` with the SRS message codes
   (MSG01 – MSG09 common; FE-01 MSG10 – 39, FE-02 MSG40 – 69, FE-03 MSG70 – 99).
8. **Git:** work on your `member/<name>` branch, `git pull origin develop` every day, open small Pull
   Requests into `develop`, run `.\mvnw.cmd test` before pushing (tests that call real services are
   named `*IT` and do not run by default). Commit messages start with the weekly task ID,
   e.g. `W08-2.9: vehicle photo and booking receipt (UC037 - UC039)`.
