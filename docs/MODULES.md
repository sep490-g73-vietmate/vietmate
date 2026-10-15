# VietMate – modules and owners

The code is split into **modules**, one folder per module. Each module has **one owner** who
writes everything in it: controllers, services, repositories, entities, DTOs, templates,
messages and its section of the database script. Two people therefore rarely edit the same file.

## Who owns what

| Module | Owner | Use cases | Tables (`database/vietmate.sql`) | Screens |
|---|---|---|---|---|
| `account` | Long | UC01 – UC13, UC83 | users, travel_profiles, auth_tokens, user_settings, friendships, account_verifications | SCR-02 – SCR-09 |
| `community` | Long | UC51 – UC53 | posts, photos, comments, messages | SCR-25, SCR-26 |
| `itinerary` | Bắc | UC14, UC18 – UC23, UC25, UC26, UC30 – UC32 | trips, itinerary_days, activities, budget_items, booking_files, reminders | SCR-10 – SCR-13, SCR-16 |
| `member` | Bắc | UC33 – UC41, UC82 | trip_members, invitations, invite_suggestions, owner_transfers, owner_transfer_votes, trip_criteria | SCR-17 – SCR-19 |
| `ai` | Tùng | UC15, UC24, UC27, UC29, meal suggestions | – (saves through the itinerary services) | SCR-15 |
| `discovery` | Tùng | UC42 – UC50 | join_requests, favorite_trips | SCR-20 – SCR-24 |
| `groupplan` | Tùng | UC54 – UC57 | activity_suggestions, polls, poll_options, poll_votes, checklist_items, group_notes | SCR-27 – SCR-29 |
| `place` | Tỉnh | UC16, UC17, UC28, UC58 – UC60 | location_shares | SCR-14, SCR-30 |
| `expense` | Tỉnh | UC61 – UC64 | expenses, expense_shares | SCR-31 |
| `admin` | Tỉnh | UC75, UC77 – UC81, UC84 | report_categories, violation_reports | SCR-37 – SCR-42 |
| `history` | Ánh | UC65 – UC74 | companion_reviews, recommended_trips, recommended_feedbacks | SCR-32 – SCR-35 |
| `notification` | Ánh | UC76 | notifications | SCR-36 |
| `common` | Tỉnh: `config`, `security`, `exception`, `mail`, `util` · Long: `web`, `templates/layout`, `static/css`, `static/img` | – | – | SCR-01 |

Ánh also leads testing (Test Plan, unit / integration / system test reports) for every module.
The full list of screens with their URL, module and owner is at **http://localhost:8080/dev/screens**.

## Where the files of a module go

```
src/main/java/com/vietmate/<module>/
    controller/   <Name>Controller      – pages and form handlers (return Thymeleaf views)
    service/      <Name>Service (+ impl) – business rules (GBR-xx), transactions
    repository/   <Entity>Repository    – Spring Data JPA
    entity/       <Entity>              – mapped to the module's tables (database first)
    dto/          <Action><Entity>Request, <Entity>View
    client/       external API clients (ai: GeminiClient, place: PlacesClient, RoutesClient)
    websocket/    STOMP handlers (community: chat, place: live location)
src/main/resources/templates/<module>/<page>.html
src/main/resources/messages/<module>.properties
src/test/java/com/vietmate/<module>/...  – unit tests of the module
```

## Rules

1. **Only the owner edits a module.** Need something from another module? Call its **service**
   (never its repository) and ask the owner to add the method you need.
2. **Shared entities:** `User` belongs to `account`, `Trip` to `itinerary`, `TripMember` to `member`.
   Other modules may reference them in their entities but do not change them.
3. **Pages used by several modules** (e.g. Itinerary Details SCR-12 shows the AI feasibility panel,
   the route map and the activities): the page owner keeps the page; the other owners put their part
   in `templates/<their module>/fragments/*.html` and the page includes it with `th:replace`.
4. **Database:** `database/vietmate.sql` has one section per module (`-- MODULE <name> – owner: X`).
   Edit only your section; a new table also needs a `DROP TABLE IF EXISTS` line at the top.
   After any change, tell the team to re-run the script in MySQL Workbench.
5. **Shared files have one keeper:** `pom.xml`, `application.properties`, `common/config`,
   `common/security` → Tỉnh; `templates/layout`, `static/css`, `static/js/tailwind-config.js` → Long.
   Ask the keeper instead of editing them yourself.
6. **Messages:** user-facing text goes into `messages/<module>.properties` with the SRS message codes
   (MSG01 – MSG09 common; FE-01 MSG10 – 39, FE-02 MSG40 – 69, FE-03 MSG70 – 99).
7. **Git:** work on your `member/<name>` branch, `git pull origin develop` every day, open small Pull
   Requests into `develop`. Commit messages start with the task ID, e.g. `T14: add UC01 Register Account`.
