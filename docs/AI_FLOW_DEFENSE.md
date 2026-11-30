# TÀI LIỆU TỔNG HỢP BẢO VỆ ĐỒ ÁN: LUỒNG AI, RAG & FINE-TUNE — VIETMATE (SEP490-G73)

> **Tài liệu nội bộ chuẩn bị bảo vệ trước Hội đồng.** Toàn bộ thông số, luồng xử lý, trích đoạn code và kết quả đánh giá dưới đây được đối chiếu trực tiếp từ mã nguồn thực tế trong workspace `vietmate` (nhánh `member/tung`, cập nhật `30/11/2026`). Bất kỳ nội dung nào không tồn tại trong code đều được ghi rõ **"Không tìm thấy trong code"** và tổng hợp tại **Mục 7** & **Phụ lục 11.3**.

---

## 1. TỔNG QUAN KIẾN TRÚC AI

### 1.1. Mục tiêu bài toán, người dùng, đầu vào & đầu ra
- **Mục tiêu bài toán**: Xây dựng hệ thống lập lịch trình du lịch cá nhân hóa tại Việt Nam có **cấu trúc JSON nghiêm ngặt**, **không bịa đặt địa điểm** (zero hallucination), tôn trọng giờ mở cửa, khoảng cách địa lý, ngân sách, và các yêu cầu đặc biệt của đoàn khách (UC041 – Tạo lịch trình AI, UC042 – Tạo lại một phần/toàn bộ, UC043 – Kiểm tra tính khả thi, UC044/045 – Gợi ý & áp dụng sửa lỗi).
- **Người dùng**: Khách du lịch đã đăng nhập tài khoản VietMate (`SecurityConfig.java:88-93`); quản trị viên (`ROLE_ADMIN`) có thêm quyền reindex Qdrant qua `/dev/ai/places/reindex` (`SecurityConfig.java:91`).
- **Đầu vào (Input)** (`ItineraryForm.java`, `AiItineraryController.java:65-109`):
  - Điểm đến chính (`destination`), tùy chọn điểm đến thứ 2 (`secondDestination`, `secondDays`) hoặc gợi ý điểm lân cận (`nearbyDay`, 40–130 km).
  - Ngày đi/về (`1–10` ngày, `MAX_AI_DAYS = 10` tại `AiCoinPricing.java:15`), số lượng người (`1–50`), ngân sách/người (`budgetPerPerson`), phong cách di chuyển (`RELAXED` / `BALANCED` / `ADVENTUROUS`), sở thích (`interests`), danh sách mã yêu cầu đặc biệt (`specialRequestCodes` từ `SpecialRequestCatalog`), và ghi chú tự do (`aiPrompt`).
- **Đầu ra (Output)** (`AiItineraryServiceImpl.java:167-345`):
  - Một đối tượng `Trip` lưu hoàn chỉnh trong MySQL (`trips`, `itinerary_days`, `activities`), gồm các điểm tham quan thật đã có tọa độ, các thẻ bữa ăn (`PENDING_MEAL_BREAKFAST/LUNCH/DINNER`) và thẻ nghỉ đêm (`PENDING_LODGING`) cố định khung giờ để người dùng tự chọn quán/khách sạn gần nhất, khoảng chi phí ước tính, và báo cáo khả thi `FeasibilityCheck` (thang 100 điểm).

### 1.2. Sơ đồ luồng End-to-End (Mermaid)

```mermaid
flowchart TD
    U["Người dùng (Web Thymeleaf)"] -->|"POST /itineraries/ai-generate"| CTRL["AiItineraryController\nValidate form + SpecialRequestCatalog"]
    CTRL --> SVC["AiItineraryServiceImpl.generateItinerary\nCheck Xu AI (requireBalance) + Parse ràng buộc + TripLegs.split"]
    SVC --> RAG["PlaceCandidateService (Hybrid RAG)"]

    subgraph RAG_BOX["Tầng Truy Xuất & Xếp Hạng (RAG)"]
        RW["RagQueryRewriter\nTách nhiễu + Rewrite sight/meal query"]
        QD["Qdrant Cloud (vietmate_places)\ngemini-embedding-001 (768d, Cosine)"]
        DB["MySQL (places)\nLọc tỉnh + loại đóng cửa"]
        BM25["VietnameseBm25Index\nplaces_import.json (3,811 điểm)"]
        API["Geoapify Places API\n(Chỉ gọi khi thiếu < 6 điểm)"]
        FUSE["Hybrid Fusion (0.45 Vec + 0.35 BM25 + 0.20 RRF)\n+ MMR Diversity + Corridor + Cafe Cap"]
        RW --> QD & DB & BM25
        QD & DB & BM25 --> FUSE
        API -.->|"Fallback khi thưa"| FUSE
    end

    RAG --> FILTER["Lọc sights-only (v3)\nBỏ quán ăn/khách sạn trước khi gửi LLM"]
    FILTER --> PROMPT["AiPromptBuilder\nSYSTEM_PROMPT + buildUserPrompt"]
    PROMPT --> CLIENT["AiModelClient (180s Deadline)"]

    subgraph LLM_BOX["Tầng Sinh Lịch Trình (LLM Routing + Fallback)"]
        L1["1. Python service.py (nếu cấu hình AI_SERVICE_URL)"]
        L2["2. Ollama Local/Colab T4\nvietmate-itinerary (Qwen2.5-7B QLoRA v3, stream=true)"]
        L3["3. OpenRouter\ngoogle/gemini-2.5-flash-lite"]
        L4["4. Gemini Direct API\ngemini-3.8-flash -> 3.5-flash-lite"]
        L5["5. GroundedFallbackPlan\n(3 tầng: Real tours -> Drafts -> Nearest-neighbor)"]
        L1 -->|"Lỗi/Không cấu hình"| L2
        L2 -->|"Lỗi/Timeout 130s"| L3
        L3 -->|"Lỗi"| L4
        L4 -->|"Lỗi"| L5
    end

    CLIENT --> REPAIR{"Lỗi nghiêm trọng?\n(JSON/Thiếu ngày/Bịa ID)\n& < 40% timeout"}
    REPAIR -->|"Có (tối đa 1 vòng)"| CLIENT
    REPAIR -->|"Không"| POST

    subgraph POST["5 Tầng Hậu Xử Lý Xác Định (Java)"]
        P1["1. UserPromptConstraints.enforceOnPlan"]
        P2["2. PlanQualityGuard.enforce (Strict Grounding)"]
        P3["3. SpecialRequestCatalog.enforceOnPlan"]
        P4["4. FixedSlotScheduleHelper (Chèn bữa ăn/khách sạn cố định)"]
        P5["5. RoutesClient giãn giờ + applySpecialRequestPostRules + FinalPlanValidator"]
        P1 --> P2 --> P3 --> P4 --> P5
    end

    POST --> SAVE["Lưu MySQL (Trip/Day/Activity)\nTrừ Xu (chỉ khi usedRealAi=true)"]
    SAVE --> FEAS["FeasibilityServiceImpl.check (UC043)\nScore = 100 - 15*err - 5*warn"]
    FEAS --> U
```

### 1.3. Bảng liệt kê Model, Dịch vụ & Thư viện

| Thành phần | Tên / Phiên bản | Vai trò trong hệ thống | Dẫn chứng |
| :--- | :--- | :--- | :--- |
| **Backend Framework** | Spring Boot `4.1.1`, Java `21` | Core web, security, JPA, `RestClient` HTTP | `pom.xml:8,30` |
| **Database** | MySQL (`mysql-connector-j`) | Lưu `places`, `trips`, `itinerary_days`, `activities`, `feasibility_checks`, ví Xu AI | `pom.xml:83`, `application.properties` |
| **JSON** | Jackson (`jackson-databind`, `jsr310`) | Parse/serialize JSON giữa Java, Qdrant, Ollama, OpenRouter | `pom.xml:99-110` |
| **LLM Fine-tuned (Chính)** | `Qwen2.5-7B-Instruct` + QLoRA **v3** (`Q4_K_M`, ~4.7 GB) | Sinh lịch trình `sights-only` JSON gọn qua Ollama | `ai/training/finetune_qlora.ipynb:42,204`, `application.properties:51` |
| **LLM Fallback Cloud** | OpenRouter (`google/gemini-2.5-flash-lite`) & Gemini Direct (`gemini-3.8-flash` / `3.5-flash-lite`) | Dự phòng tự động khi Ollama quá tải/rớt mạng; Teacher model sinh draft | `AiModelClient.java:57-61`, `application.properties:53-54`, `ai/gemini.py:17-18` |
| **Embedding Model** | `gemini-embedding-001` (cắt `768` chiều, L2-normalize) | Tạo vector ngữ nghĩa cho địa điểm và truy vấn RAG | `EmbeddingService.java:28,88-98`, `ai/gemini.py:182-211` |
| **Vector Database** | Qdrant Cloud (collection `vietmate_places`, `Cosine`) | Lưu trữ & tìm kiếm vector kèm payload filter | `application.properties:39-41`, `QdrantClient.java:47` |
| **Maps & Routing** | Geoapify Places & Routing API (timeout `10s`) | Geocode tọa độ, tìm quán ăn/khách sạn quanh điểm, tính phút di chuyển | `application.properties:35-36`, `FeasibilityServiceImpl.java:295-307` |
| **Fine-tune Stack** | `unsloth`, `trl` (`SFTTrainer`), `bitsandbytes` (Colab T4) | Huấn luyện QLoRA 4-bit và xuất GGUF `q4_k_m` | `ai/training/finetune_qlora.ipynb:27,73,103` |
| **Python Runtime** | Python Standard Library (`http.server`, `urllib`, `json`) | `ai/service.py`, `ai/rag/*`, `ai/training/*`, `ai/evaluation/*` (0 dependency ngoài) | `ai/service.py:16-17` |

*(Ghi chú kỹ thuật: Dự án **không dùng** Spring AI hay LangChain4j — toàn bộ HTTP client gọi Qdrant/Ollama/OpenRouter/Gemini đều tự viết bằng `RestClient` để kiểm soát chính xác streaming NDJSON, deadline tổng 180s, và logic fallback.)*

### 1.4. Bản đồ file (File Map)

| Tầng | File chính | Trách nhiệm |
| :--- | :--- | :--- |
| **Web / API** | `src/main/java/com/vietmate/ai/controller/AiItineraryController.java` | Nhận request UC041–UC045, kiểm tra form & phân quyền |
| **Điều phối** | `src/main/java/com/vietmate/ai/service/impl/AiItineraryServiceImpl.java` | Điều phối toàn bộ pipeline tạo/tạo lại/chọn quán ăn-khách sạn |
| **RAG (Java)** | `PlaceCandidateService.java`, `PlaceEmbeddingService.java`, `EmbeddingService.java`, `QdrantClient.java`, `RagQueryRewriter.java`, `VietnameseBm25Index.java`, `VietnameseTextNormalizer.java`, `PlaceMetadataExtractor.java` | Truy xuất Hybrid (Qdrant + MySQL + BM25 + Geoapify), lọc đóng cửa, lọc tỉnh Huế, MMR, Corridor, Cache 30 phút |
| **Prompt & LLM** | `AiPromptBuilder.java`, `AiModelClient.java`, `CandidatePlace.java`, `UserPromptConstraints.java`, `TrainDraftFallbackCatalog.java` | Dựng prompt v3, gọi Ollama/OpenRouter/Gemini, tự sửa 1 vòng, fallback 3 tầng |
| **Hậu xử lý & Luật** | `AiInputSafetyGuard.java`, `PlanQualityGuard.java`, `FixedSlotScheduleHelper.java`, `FinalPlanValidator.java`, `SightTiming.java`, `SpecialRequestCatalog.java`, `TripLegs.java` | Chống Prompt Injection & kiểm duyệt G9, Grounding guard, chèn bữa ăn/khách sạn cố định, nghỉ trưa bảo tàng, chợ phiên, 31 mã yêu cầu đặc biệt |
| **Khả thi (UC043)** | `FeasibilityRules.java`, `FeasibilityServiceImpl.java` | Chấm điểm khả thi `100 - 15*err - 5*warn` và lưu lịch sử `feasibility_checks` |
| **Ví Xu AI** | `AiCoinPricing.java`, `AiCoinServiceImpl.java` | Kiểm tra số dư, khóa dòng DB (`FOR UPDATE`), trừ Xu khi dùng AI thật |
| **Python RAG & Ingest** | `ai/rag/index_places.py`, `ai/rag/retrieval.py`, `ai/rag/import_ticket_hours_xlsx.py`, `ai/rag/enrich_places.py` | Đồng bộ MySQL → Qdrant theo `content_hash`, nhập dữ liệu vé/giờ 7 tỉnh |
| **Python Fine-tune & Eval** | `ai/common.py`, `ai/gemini.py`, `ai/itinerary_schema.json`, `ai/training/*`, `ai/evaluation/evaluate.py`, `ai/colab_ollama_t4_server.ipynb` | Tạo kịch bản, sinh draft, duyệt, xuất `train_data.jsonl`, train QLoRA, triển khai T4, chấm 60 ca test |

---

## 2. LUỒNG XỬ LÝ MỘT REQUEST (THEO THỨ TỰ THỰC THI)

Luồng thực thi thực tế khi người dùng bấm **"Tạo lịch trình với AI"** (`POST /itineraries/ai-generate`):

1. **Bước 1 — Nhận Input & Validate Form (`AiItineraryController.java:65-109`)**:
   - **Input**: `ItineraryForm` (điểm đến, ngày đi/về, số người, ngân sách, `specialRequestCodes`, `aiPrompt`).
   - **Xử lý**: Spring Security xác thực user (`SecurityConfig.java:88-93`); controller kiểm tra số ngày `1..10`, số đêm hợp lệ (`days` hoặc `days-1`), `partySize` `1..50`, gọi `AiInputSafetyGuard.validateItineraryInputs(...)` (chống Prompt Injection & kiểm duyệt nội dung độc hại G9) và `SpecialRequestCatalog.validateAndNormalize(...)` để chặn mã không hợp lệ hoặc mâu thuẫn cứng (`BLOCK`: `budget_saving + budget_luxury`).
   - **Lỗi**: Nếu sai, trả lại trang form `itinerary/new-itinerary` kèm thông báo lỗi, không trừ Xu.

2. **Bước 2 — Kiểm tra Ví Xu & Phân tách ràng buộc (`AiItineraryServiceImpl.java:167-198`)**:
   - Tính chi phí Xu: `10 Xu` (1–3 ngày) hoặc `15 Xu` (4–10 ngày) (`AiCoinPricing.java:17-18`). Gọi `aiCoinService.requireBalance(userId, coinCost)` — **chỉ kiểm tra, chưa trừ Xu** để tránh trừ oan nếu AI lỗi.
   - Parse ràng buộc thời gian & từ khóa cấm từ văn bản tự do qua `UserPromptConstraints.parse(...)` (`UserPromptConstraints.java:28`).
   - Chia chặng nhiều điểm đến qua `TripLegs.split(...)` (`TripLegs.java:27-78`) nếu có điểm đến thứ 2 hoặc `nearbyDay` (tự chọn điểm nổi tiếng cách 40–130 km).

3. **Bước 3 — Truy xuất ứng viên Hybrid RAG (`PlaceCandidateService.java:121-295`)**:
   - `RagQueryRewriter.rewrite(...)` tách bỏ câu lệnh thời gian/ngân sách và từ bị phủ định (`không đi`, `tránh`), sinh riêng `sightQuery` và `mealQuery`.
   - Kiểm tra `ragCache` (LRU 256 entry, TTL 30 phút). Nếu miss:
     - Gọi song song 2 `CompletableFuture` tìm Qdrant (`sightQuery` top `2k` và `mealQuery` top `3 * restaurantTarget`), join thêm `opening_hours`, `latitude`, `longitude`, `business_status` từ MySQL (`loadDbMetaByIds`).
     - Bổ sung từ MySQL (`LIMIT 120`, lọc `business_status NOT IN ('CLOSED_PERMANENTLY', 'CLOSED_TEMPORARILY')`) và `VietnameseBm25Index` trên `places_import.json`.
     - Chỉ gọi Geoapify Places API nếu số điểm tham quan curated `< 6` hoặc quán ăn `< 3`.
   - Loại bỏ mọi điểm nằm trong danh sách đóng cửa (`mergeExcludedWithClosed`, cache 5 phút từ MySQL) và điểm trùng tọa độ `< 40m`.
   - Xếp hạng bằng Hybrid Fusion (`0.45 * vec + 0.35 * bm25 + 0.20 * RRF`) + `SpecialRequestCatalog.computeRagPreferenceBoost` + MMR đa dạng loại hình + giữ cụm hành lang ngoại thành (Corridor) + giới hạn tối đa 1 quán cafe → trả `26` ứng viên (`DEFAULT_CANDIDATE_COUNT`).

4. **Bước 4 — Lọc `sights-only` & Dựng Prompt (`AiItineraryServiceImpl.java:2393-2404`, `AiPromptBuilder.java:23-60`)**:
   - Bổ sung tọa độ song song tối đa `20` điểm qua Geoapify (`withCoordinates`).
   - **Tối ưu v3 (`AiItineraryServiceImpl.java:2397-2400`)**: Lọc bỏ `isRestaurant()` và `isLodging()` khỏi `aiPromptCandidates` trước khi gửi cho LLM (vì backend tự chèn thẻ ăn/ngủ sau), giúp cắt ~61% token đầu vào.
   - `AiPromptBuilder.buildUserPrompt(...)` dựng JSON ứng viên gọn qua `CandidatePlace.toPromptMap()` (mỗi điểm chỉ gồm `place_id`, `name`, `type`, `area`, `open_hours`, `evening_ok`, `ticket_price_vnd`, `description <= 65 chars`).

5. **Bước 5 — Gọi LLM theo chuỗi Routing + Self-Repair (`AiModelClient.java:240-305, 418-462`)**:
   - Đặt `DEADLINE` tổng `180s` (`ThreadLocal`). Thứ tự gọi:
     1. Python `service.py` (nếu `AI_SERVICE_URL` có giá trị, tối đa 2 lần thử).
     2. Ollama `vietmate-itinerary` (v3) qua `/api/chat` (`stream: true`, `format: "json"`, `temperature: 0.2`, cấp tối đa `OLLAMA_SHARE_SECONDS = 130s` nếu có cloud fallback).
     3. OpenRouter (`google/gemini-2.5-flash-lite`, `temperature: 0.25`).
     4. Gemini Direct (`gemini-3.8-flash` → `gemini-3.5-flash-lite`, `temperature: 0.4`).
   - Chạy `autoNormalizePlan(...)` (<1ms) + `validatePlan(...)`. Nếu còn lỗi nghiêm trọng (`json:`, thiếu ngày, ngày rỗng, hoặc **bịa địa điểm không khớp candidate**) **VÀ** thời gian lượt 1 `< 40%` timeout (`< 72s`), chạy thêm **tối đa 1 vòng Self-Repair** (`[user, model, user(repairPrompt)]`).
   - Nếu toàn bộ LLM đều thất bại/timeout → `usedRealAi = false`, fallback sang `AiPromptBuilder.buildGroundedFallbackPlan(...)` (3 tầng: tour thật `>=561.json` → draft `<561.json` → heuristic nearest-neighbor).

```java
// AiModelClient.java:278-291 — Self-repair 1 vòng khi có lỗi nghiêm trọng và còn đủ thời gian
List<String> critical = criticalValidationIssues(normalized, candidates, days);
if (!critical.isEmpty() && elapsedFirstMs < (timeoutSeconds * 400L)) {
    log.info("AI itinerary first pass ({} ms) had {} critical validation issue(s): {}; running 1 self-repair round", ...);
    String repairedRaw = chatWithRetry(
            List.of(new ChatMessage("user", userPrompt),
                    new ChatMessage("model", firstRaw),
                    new ChatMessage("user", buildRepairPrompt(critical))),
            maxPredict, Math.min(8192, numCtx + 1024), ollamaFailed[0], null);
}
```

6. **Bước 6 — 5 Tầng Hậu Xử Lý Xác Định (`AiItineraryServiceImpl.java:2418-2425, 306-328, 1798-1814`)**:
   - `UserPromptConstraints.enforceOnPlan`: cắt hoạt động ngoài khung giờ khách yêu cầu, bỏ từ khóa cấm.
   - `PlanQualityGuard.enforce`: **Strict Grounding Guard** (thay/xóa mọi điểm không có trong candidate pool), chống lặp, giới hạn 1 cafe (`<= 45p`), cấm xếp điểm ban ngày vào buổi tối.
   - `SpecialRequestCatalog.enforceOnPlan`: thực thi ràng buộc xe lăn, tránh bậc thang liên tiếp, say xe (`<= 15km`), tránh nắng trưa `11:00–15:00`, ngắm bình minh/hoàng hôn, nhắc trang phục tâm linh.
   - `FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots`: chèn cố định khung `07:30–08:30` (ăn sáng), `12:00–13:00` hoặc `12:00–14:00` (ăn trưa), `18:30–19:30` (ăn tối), `21:00–22:00` (nghỉ đêm), tự lấp buổi trống bằng điểm gần `<= 5–10 km`.
   - `alignDayActivitiesForTravelTime` (gọi Geoapify `RoutesClient` song song theo ngày để giãn giờ di chuyển thực tế) → `applySpecialRequestPostRules` → `FinalPlanValidator.validateDay` (chặn đóng cửa, chợ phiên sai thứ, nghỉ trưa bảo tàng, quá 22:00/23:59) → `applyCardCosts` (gán ngân sách ước tính cho thẻ pending).

7. **Bước 7 — Lưu DB, Trừ Xu & Kiểm Tra Khả Thi UC043 (`AiItineraryServiceImpl.java:331-344`)**:
   - Lưu `Trip`, `ItineraryDay`, `Activity`, `trip.aiOptions` vào MySQL.
   - Chỉ gọi `aiCoinService.spend(...)` (khóa dòng `FOR UPDATE` + `idempotencyKey`) **khi `usedRealAi == true`**.
   - Gọi `feasibilityService.check(saved.getId(), userId, FeasibilityTriggerType.AI_GENERATE)` để tính điểm khả thi, lưu vào bảng `feasibility_checks` và cache JSON cảnh báo lên `trips.feasibility_warnings`.

---

## 3. RAG (CHI TIẾT)

### 3.1. Nguồn dữ liệu
- **Nguồn chính**: **3,811 địa điểm** trong `database/places/places_import.json` (thu thập từ CSDL Du lịch Quốc gia `csdl.vietnamtourism.gov.vn` ngày 28/10/2026 gồm 3,715 bản ghi trải rộng 34 tỉnh sau sáp nhập 2025, cộng thêm địa điểm curated mới).
  - Phân bổ loại: `RESTAURANT` (2,625 — ~68.9%), `NATURE` (393), `RELIGIOUS_SITE` (199), `HISTORIC_SITE` (167), `CULTURE` (151), `ATTRACTION` (90), `BEACH` (83), `MUSEUM` (35), `TOURIST_AREA` (35), `PARK` (21), `MARKET` (9), `SPORTS` (3).
  - Độ phủ trường: `name`/`province`/`place_type` 100%; `summary` 3,044; `open_time`/`close_time` 314; `latitude`/`longitude` 182 (trong file JSON; trên MySQL đã bổ sung thêm qua Geoapify & SQL 30/11); `ticket_price` 180.
- **Dữ liệu kiểm chứng thủ công 7 điểm đến trọng điểm** (`ai/rag/ticket_hours_7dest_xong.csv`, `database/places_ticket_hours_7dest.sql`): **211 địa điểm** đã xác minh giá vé, giờ mở/đóng cửa, nghỉ trưa, ngày họp chợ và tọa độ (Đà Lạt 31, Hà Nội 30, Ninh Bình 30, Huế 30, Đà Nẵng–Hội An 30, Hà Giang 30, Phú Quốc 30), đánh dấu `VNT-DEST-955` (*Công viên Châu Á*) là `CLOSED_TEMPORARILY` (`import_ticket_hours_xlsx.py:257`).

### 3.2. Chunking (Chiến lược chia đoạn)
- **(a) Làm gì**: **Dự án không dùng text chunking** (không chia nhỏ văn bản theo `chunk_size`/`overlap`). Mỗi bản ghi địa điểm trong `places` là đúng **1 document = 1 vector** (`PlaceEmbeddingService.java:1240-1248`, `ai/rag/index_places.py:109-115`), ghép theo mẫu: `"{name}. Loại: {place_type}. Tỉnh/thành: {province}. Địa chỉ: {address}. Mô tả: {description}"`. Ảnh (`images`) chỉ dùng hiển thị UI, không embed.
- **(b) Vì sao chọn cách này**: Dữ liệu địa điểm là bản ghi có cấu trúc ngắn gọn (tên, loại, địa chỉ, tóm tắt 1–3 câu), mỗi điểm là một thực thể nguyên tử gắn với 1 `google_place_id` và 1 cặp tọa độ `(lat, lng)`.
- **(c) Phương án thay thế & lý do không chọn**: Chia nhỏ mô tả dài thành nhiều chunk (512 token, overlap 50) sẽ làm một địa điểm xuất hiện lặp lại nhiều lần trong top-k kết quả tìm kiếm, gây tốn bước deduplication và tăng chi phí embedding không cần thiết.

### 3.3. Embedding
- **(a) Làm gì**: Dùng **`gemini-embedding-001`** (`EmbeddingService.java:28,88-98`, `ai/gemini.py:182-211`), gọi qua OpenRouter (`google/gemini-embedding-001`, ưu tiên vì không bị giới hạn RPM) hoặc fallback Gemini Direct (`:batchEmbedContents`, giới hạn 80 text/65s). Vector đầu ra được **rút gọn Matryoshka từ 3072 xuống 768 chiều** và **chuẩn hóa L2 (`normalize`)** (`EmbeddingService.java:329-340`). Dùng đúng `task_type`: `RETRIEVAL_DOCUMENT` khi index và `RETRIEVAL_QUERY` khi tìm kiếm.
- **(b) Vì sao chọn cách này**: Hỗ trợ tiếng Việt vượt trội so với model nhỏ; 768 chiều giảm 75% bộ nhớ Qdrant so với 3072 chiều mà giữ gần như nguyên vẹn độ chính xác; chạy qua API nên backend Spring Boot không cần GPU để encode query.
- **(c) Phương án thay thế & lý do không chọn**: Nhóm đã benchmark 3 model local trên 1,090 địa điểm (`Report-5.4` sheet `Chỉ số offline`): `paraphrase-multilingual-MiniLM-L12-v2` (Hit@5 chỉ `8.3%`), `intfloat/multilingual-e5-base` (Hit@5 `62.5%`), và `BAAI/bge-m3` (Hit@5 `66.7%`, nặng ~2.2 GB RAM khi self-host). `gemini-embedding-001` cho chất lượng tiếng Việt tốt hơn mà không tốn RAM máy chủ Java.

### 3.4. Vector Store (Qdrant)
- **(a) Làm gì**: Dùng **Qdrant Cloud**, collection `vietmate_places`, độ đo tương đồng **`Cosine`** (`QdrantClient.java:47`). Tạo sẵn **10 payload indexes** (`PlaceEmbeddingService.java:1226-1235`): 7 `keyword` (`province`, `city_district`, `place_type`, `category`, `price_tier`, `open_hours`, `inferred_attributes`) và 3 `float` (`latitude`, `longitude`, `ticket_price`). Cập nhật tăng dần (incremental) dựa trên mã băm SHA-256 `content_hash` (`PlaceEmbeddingService.java:212-278`, `ai/rag/index_places.py:211-225`).
- **(b) Vì sao chọn cách này**: Hỗ trợ **Pre-filtering** mạnh (lọc cứng theo tỉnh, loại, bán kính bounding-box, giá vé, `must_not` loại nhà hàng/điểm leo dốc) ngay trong bước quét đồ thị HNSW; có Free Tier Cloud giúp cả nhóm dùng chung 1 index.
- **(c) Phương án thay thế & lý do không chọn**: FAISS (chỉ in-memory, không hỗ trợ metadata filtering phong phú và khó đồng bộ giữa các máy thành viên), pgvector (dự án dùng MySQL, không dùng PostgreSQL).

### 3.5. Retrieval, Hybrid Search, Rerank & MMR
- **Query Rewriting (`RagQueryRewriter.java:20-148`)**: Loại bỏ từ nhiễu lịch trình và mệnh đề phủ định (`không đi`, `tránh`) để vector/BM25 không tìm nhầm từ bị phủ định; tách thành `sightQuery` và `mealQuery`.
- **Chuẩn hóa tiếng Việt (`VietnameseTextNormalizer.java:24-285`)**: Chuẩn hóa NFC + vị trí dấu thanh, mở rộng 21 từ viết tắt (`kdl`, `vqg`, `bt`, `hn`, `dn`, `pq`...) và 50+ alias địa danh, hỗ trợ cả tên tỉnh trước & sau sáp nhập 2025 (`PlaceEmbeddingService.java:407-447`).
- **Pre-filter cứng**: Lọc tỉnh (có hỗ trợ huyện/thị xã Huế như `Hương Thuỷ`, `Hương Trà`, `Phú Vang` tại `PlaceCandidateService.java:1451-1452`), lọc bán kính mặc định `18–95 km` (trần cứng `110 km`), lọc `business_status` đóng cửa (`CLOSED_PERMANENTLY`/`CLOSED_TEMPORARILY`), lọc `SpecialRequestCatalog.passesRagPreFilter` (xe lăn bỏ leo dốc, say xe bỏ đèo, tiết kiệm bỏ vé >500k, dị ứng hải sản bỏ quán hải sản).
- **Hybrid Fusion + Rerank (`VietnameseBm25Index.java:179-195`, `PlaceCandidateService.java:1029-1337`)**:
  - BM25 (`K1 = 1.5`, `B = 0.75`, tên địa điểm trọng số 3x, bigram 4x).
  - Công thức gộp: `hybrid = 0.45 * calibratedVector + 0.35 * normalizedBm25 + 0.20 * RRF(k=60)`.
  - Cộng điểm sở thích (`[-0.25, +0.30]`), rating (`+0.04`), ưu tiên có tọa độ (`+0.14`).
  - **MMR Diversity & Corridor**: Phạt trùng loại hình (`-0.055 * (sameType - 1)` khi `>= 2`), phạt trộn 2 hành lang ngoại thành khác hướng (`-0.45`, ví dụ không trộn Ba Vì + Mỹ Đức trong chuyến 2 ngày Hà Nội), thưởng gần cụm (`geoWeight * exp(-distKm / geoScaleKm)`), giới hạn tối đa **1 quán cafe**, cuối cùng trả **26 ứng viên** (`DEFAULT_CANDIDATE_COUNT = 26`).
  - **Caching**: Cache embedding query (`512` entry, 30 phút) và cache kết quả RAG (`256` entry, 30 phút).

### 3.6. Dựng Prompt & Cắt Context
- **System Prompt thống nhất 100% giữa Python & Java** (`AiPromptBuilder.java:23-36`, `ai/common.py:25-39`):
  > *"Bạn là trợ lý lập lịch trình du lịch của VietMate. Chỉ dùng các địa điểm tham quan trong danh sách ứng viên, ghi đúng place_id và place_name của địa điểm đó (các khung bữa ăn và khách sạn nghỉ đêm sẽ do hệ thống tự chèn sau). Chia mỗi ngày thành buổi MORNING, AFTERNOON, EVENING (nếu khách yêu cầu bắt đầu muộn hoặc kết thúc sớm thì chỉ xếp hoạt động trong đúng khung giờ khách muốn); không xếp một điểm tham quan hai lần. Giờ kết thúc của mỗi hoạt động phải sau giờ bắt đầu và các hoạt động trong cùng ngày không được chồng giờ nhau. Tôn trọng giờ mở cửa, chỉ xếp điểm có evening_ok=true hoặc phù hợp buổi tối vào EVENING, và tuân thủ mọi yêu cầu riêng của khách. Mỗi ngày chỉ di chuyển giữa tối đa 2 khu vực (area). estimated_cost là tiền vé tham quan bằng VND cho cả nhóm (lấy ticket_price_vnd nhân số người; miễn phí ghi 0); tổng không vượt ngân sách. Viết summary tối đa 1 câu ngắn (<= 100 ký tự), mỗi reason tối đa 10 từ (<= 65 ký tự), notes để []. Chỉ trả về một đối tượng JSON đúng cấu trúc: `{"title", "summary", "days": [{"day", "theme", "activities": [{"session", "start_time", "end_time", "place_id", "place_name", "estimated_cost", "reason"}]}], "total_estimated_cost", "notes"}`. Không viết gì ngoài JSON."*
- **Cắt giới hạn token/context**:
  - `AiModelClient.selectPromptCandidates`: giới hạn số ứng viên gửi LLM ở `max(12, days * 5 + 5)` (`AiModelClient.java:593-605`).
  - `CandidatePlace.toPromptMap()`: cắt `description <= 65` ký tự, `address <= 55` ký tự (`CandidatePlace.java:72-96`).
  - `num_ctx` động: `min(8192, 2048 + maxPredict)` với `maxPredict = min(5000, 400 + days * 480)` (`AiModelClient.java:578-586`).
  - **Lịch sử hội thoại**: **Dự án không dùng** multi-turn chat history phía người dùng (mỗi lần tạo/tạo lại là 1 request độc lập; chỉ có 1 vòng self-repair nội bộ 3 tin nhắn `[user, model, user]`).

### 3.7. Chống Hallucination (4 lớp phòng thủ thực tế trong code)
1. **Lớp 1 — Closed-World Prompting**: Ép chỉ chọn `place_id` và `place_name` trong danh sách JSON ứng viên (`AiPromptBuilder.java:24-25`).
2. **Lớp 2 — Post-LLM Validation + Self-Repair**: `AiPromptBuilder.validatePlan` (`:271-419`) kiểm tra từng `place_id` có thuộc `candidates` không; nếu bịa địa điểm → `AiModelClient` kích hoạt 1 vòng self-repair gửi rõ danh sách lỗi.
3. **Lớp 3 — Strict Grounding Guard (`PlanQualityGuard.java:240-257`)**: Nếu sau self-repair LLM vẫn trả về địa điểm không tồn tại trong candidate pool, code Java **cưỡng bức thay thế** bằng ứng viên thật gần nhất hoặc xóa bỏ — đảm bảo 0% địa điểm bịa lọt ra màn hình người dùng.
4. **Lớp 4 — No-Fabrication Metadata (`PlaceMetadataExtractor.java`)**: Dữ liệu thiếu trong DB (`rating`, `ticket_price`, `open_hours`) giữ nguyên `null`, không bao giờ tự bịa số mặc định; thuộc tính suy luận gắn cờ `attribute_source = "INFERRED"`.

### 3.8. Quy trình Ingest & Cập nhật dữ liệu
- **Từ Excel 7 tỉnh → JSON & SQL**: `python ai/rag/import_ticket_hours_xlsx.py ticket_hours_7dest.xlsx` (`ai/rag/import_ticket_hours_xlsx.py:8-9`).
- **Đồng bộ MySQL → Qdrant (Python CLI)**: `python ai/rag/index_places.py [--per-minute 90] [--sights-only] [--force-embed]` (`ai/rag/index_places.py:7`). Chỉ embed các điểm mới hoặc đổi `content_hash` (batch 100 qua OpenRouter mất vài chục giây cho ~70 điểm mới; refresh payload batch 200 mất vài giây).
- **Đồng bộ MySQL → Qdrant (Java Admin endpoint)**: `POST /dev/ai/places/reindex` (`PlaceSearchDevController.java`, yêu cầu `ROLE_ADMIN`), chạy nền bằng Virtual Thread `qdrant-indexer` (`PlaceEmbeddingService.java:189`).

---

## 4. FINE-TUNE (CHI TIẾT)

### 4.1. Mục tiêu Fine-tune & Lý do không chỉ dùng Prompt/RAG
- **(a) Làm gì**: Fine-tune `Qwen2.5-7B-Instruct` bằng **QLoRA (SFT)** để chuyên biệt hóa khả năng sinh JSON lịch trình du lịch Việt Nam tuân thủ đồng thời cấu trúc schema, khung giờ, gom cụm khu vực, giá vé và phong cách `sights-only` ngắn gọn.
- **(b) Vì sao không chỉ dùng Prompt/RAG**: Kết quả đo thực tế trên cùng 60 kịch bản test (`ai/docs/so-sanh-chi-tiet-cac-phien-ban-ai.md:35-52`): mô hình gốc `Qwen2.5-7B-Instruct` (dù đã có đủ RAG + System Prompt) chỉ đạt **3.3% (2/60)** vượt cổng cứng `G1–G10` (`52/60` ca sai khung buổi, `15/60` ca lệch tên/ID, `24/60` ca cộng sai tổng tiền). Sau khi fine-tune **v3**, tỉ lệ vượt cổng cứng nhảy vọt lên **95.0% (57/60)** và **100.0% (30/30)** trên tỉnh chưa từng học! Đồng thời, tự host model 7B Q4 qua Ollama giúp **0 đồng chi phí token API** khi vận hành lâu dài và làm chủ dữ liệu.
- **(c) Phương án thay thế & lý do không chọn**:
  - *Chỉ dùng Gemini/OpenRouter cloud API*: Phụ thuộc quota/chi phí API bên thứ 3, khó kiểm soát format gọn ổn định và không giải quyết bài toán tự chủ mô hình của đồ án.
  - *Full Fine-tuning*: Cần > 60 GB VRAM (A100), không khả thi trên Google Colab T4 16 GB miễn phí.
  - *DPO / RLHF*: **Không tìm thấy trong code** — bài toán ưu tiên tuân thủ cấu trúc & ràng buộc cứng (SFT trên mẫu 0 lỗi hiệu quả và đơn giản hơn nhiều).

### 4.2. Base Model, Phương pháp & Thư viện
- **Base model**: `unsloth/Qwen2.5-7B-Instruct-bnb-4bit` (4-bit NF4 quantization) (`ai/training/finetune_qlora.ipynb:42`).
  - *Lý do chọn Qwen2.5-7B*: Hỗ trợ tiếng Việt và sinh JSON tốt nhất trong nhóm 7B, vừa khít VRAM 16 GB của Colab T4 ở 4-bit, giữ nguyên cùng base model xuyên suốt `Base → v1 → v2 → v3` giúp đối sánh khoa học công bằng.
  - *Vì sao không chọn Llama-3.1-8B / Gemma-2-9B / Qwen3*: Llama tokenizer tiếng Việt tốn nhiều token hơn (~30–40%); Gemma-2-9B nặng hơn T4; Qwen3 mặc định bật `<think>` dễ phá cấu trúc JSON nếu cấu hình lệch giữa train và Ollama.
- **Phương pháp**: **QLoRA** (Quantized Low-Rank Adaptation) + **SFT** (Supervised Fine-Tuning) với `train_on_responses_only` (chỉ tính cross-entropy loss trên phần trả lời `<|im_start|>assistant\n`, không học thuộc prompt đầu vào) (`ai/training/finetune_qlora.ipynb:114`).
- **Thư viện**: `unsloth` + `trl` (`SFTTrainer`, `SFTConfig`) (`ai/training/finetune_qlora.ipynb:27,73,103`).

### 4.3. Dataset, Quy trình tạo mẫu & Chống Data Leakage
- **Quy trình 4 bước (`ai/training/`)**:
  1. `make_scenarios.py`: Sinh kịch bản từ 5 nhóm khách × 12 sở thích × 3 tốc độ × 3 mức ngân sách (`603` kịch bản trong `ai/data/scenarios_train.jsonl`, `60` kịch bản trong `ai/data/scenarios_test.jsonl`).
  2. `generate_drafts.py`: Dùng Teacher model (`google/gemini-2.5-flash-lite`) sinh draft `sights-only` (tối đa 1 vòng repair nếu có lỗi `validate()`) → `348` file trong `ai/data/drafts/train/` (`299` `APPROVED` 0 lỗi, `49` `PENDING` bị loại).
  3. `review.py` + script tự động đồng bộ giá vé/giờ mở cửa 7 tỉnh (30/11): Rà soát và đảm bảo **0/299 mẫu train có lỗi `validate()`**.
  4. `export_train.py`: Chuyển sang định dạng hội thoại ChatML `{"scenario_id", "messages": [system, user, assistant]}`, chuẩn hóa `sights-only` + nén gọn `title <= 95`, `summary <= 110`, `theme <= 55`, `reason <= 65`, `notes: []` → giảm input **-61.0%** (`8,138 → 3,174` ký tự) và output **-50.9%** (`3,174 → 1,559` ký tự).
- **Tỉ lệ chia Train / Val / Test & Chống Data Leakage**:
  - **Train**: `269` mẫu (90% của `299` mẫu trong `train_data.jsonl`).
  - **Validation (theo dõi overfitting)**: `30` mẫu (`test_size = 0.1, seed = 42` tại `finetune_qlora.ipynb:94`).
  - **Test độc lập**: `60` kịch bản (`test_data.jsonl`, mã `501–560`), trong đó **30 ca thuộc 2 tỉnh Held-out hoàn toàn (`Gia Lai`: 19 ca, `TP. Hồ Chí Minh`: 11 ca)** — **0 mẫu nào** của 2 tỉnh này được đưa vào tập train (`make_scenarios.py:82-99`; 13 tour thực tế của 2 tỉnh này cũng được tách riêng ra `ai/data/real_tours_heldout_reference.jsonl`).

### 4.4. Bảng Siêu Tham Số Huấn Luyện (Model v3)

| Siêu tham số | Giá trị thực tế (v3) | Dẫn chứng | Lý do chọn |
| :--- | :---: | :--- | :--- |
| `BASE_MODEL` | `unsloth/Qwen2.5-7B-Instruct-bnb-4bit` | `finetune_qlora.ipynb:42` | Cân bằng tốt nhất giữa tiếng Việt, JSON và VRAM T4 |
| `LORA_R` / `lora_alpha` | `16` / `16` (`dropout = 0`) | `finetune_qlora.ipynb:46,76` | Đủ sức chứa học schema & luật lịch trình, tránh overfit tập ~300 mẫu |
| `target_modules` | `q,k,v,o,gate,up,down_proj` (7 linear) | `finetune_qlora.ipynb:77` | Áp LoRA lên cả Attention và MLP theo chuẩn QLoRA (40.37M params = `0.53%`) |
| `MAX_SEQ` | `4096` *(v1/v2 từng dùng `6144`)* | `finetune_qlora.ipynb:43` | Max mẫu v3 là 7,471 ký tự (~3,100 token) → 4096 đủ 100%, tiết kiệm ~33% VRAM |
| `EPOCHS` | `3` | `finetune_qlora.ipynb:44` | Đủ hội tụ trên 269 mẫu train mà không học vẹt; chọn checkpoint theo `eval_loss` |
| `LR` & Scheduler | `2e-4`, `cosine`, `warmup_ratio = 0.05` | `finetune_qlora.ipynb:45,109-110` | Chuẩn QLoRA cho 7B, giảm dần ổn định ở cuối epoch 3 |
| Batch size | `per_device = 1`, `grad_accum = 8` (effective = `8`; Unsloth packing tự điều chỉnh `5`) | `finetune_qlora.ipynb:108-109` | Vừa VRAM T4 16 GB với `MAX_SEQ = 4096` |
| `optim` & `weight_decay` | `adamw_8bit`, `weight_decay = 0.01` | `finetune_qlora.ipynb:112` | Tiết kiệm VRAM trạng thái optimizer và chống overfit |
| `seed` | `42` | `finetune_qlora.ipynb:78,94,112` | Tái lập được thí nghiệm (reproducibility) |
| `load_best_model_at_end` | `True` (`metric_for_best_model = "eval_loss"`) | `finetune_qlora.ipynb:111` | Tự động giữ checkpoint có `eval_loss` thấp nhất |
| Export GGUF | `quantization_method = "q4_k_m"` (~4.7 GB) | `finetune_qlora.ipynb:204` | Chạy nhanh trên Ollama, suy giảm chất lượng không đáng kể so với FP16 |

### 4.5. Hạ tầng & Triển khai vào luồng chạy thật
- **Hạ tầng train**: Google Colab GPU **Tesla T4 (16 GB VRAM)** miễn phí (chi phí GPU: **0 VNĐ**; thời gian train v3 ~1 giờ 25 phút cho 99 steps; lưu checkpoint & adapter lên Google Drive `MyDrive/vietmate-itinerary-v3/`). *(Lưu ý: log `train_loss`/`eval_loss` cuối cùng không lưu trong cell output của `finetune_qlora.ipynb` — cần ghi chú lại từ ảnh chụp Colab: Epoch 1 `val_loss=0.2704`, Epoch 2 `val_loss=0.2313`.)*
- **Triển khai runtime**:
  - Đóng gói GGUF `Q4_K_M` + `Modelfile` (`temperature 0.2`, `num_ctx 4096`, `num_gpu 99`), nạp vào Ollama dưới tên `vietmate-itinerary-v3` và alias `vietmate-itinerary`.
  - Hỗ trợ 2 chế độ chạy: (1) Ollama trên máy có GPU/CPU qua `ngrok http 11434 --host-header=localhost:11434`, hoặc (2) Google Colab T4 server qua `ai/colab_ollama_t4_server.ipynb` + Cloudflare Tunnel (`OLLAMA_FLASH_ATTENTION=1`, `OLLAMA_KV_CACHE_TYPE=q8_0`, `OLLAMA_KEEP_ALIVE=24h`).
  - Spring Boot kết nối trực tiếp thông qua `OLLAMA_URL` và `AI_OLLAMA_MODEL=vietmate-itinerary` (`application.properties:50-51`).

---

## 5. TIÊU CHÍ (CRITERIA) MÀ HỆ THỐNG ÁP DỤNG

| Nhóm tiêu chí | Tên tiêu chí / Quy tắc | Giá trị cụ thể | Nơi cấu hình / Code | Cách xử lý & Lý do |
| :--- | :--- | :--- | :--- | :--- |
| **RAG — Độ tương đồng** | Hiệu chỉnh Cosine & ngưỡng sàn | `COSINE_FLOOR=0.50`, `COSINE_SPAN=0.30`, `DEFAULT_MIN_SCORE=0.25` | `PlaceEmbeddingService.java:51-55` | Trải phẳng điểm cosine tiếng Việt vốn cụm ở 0.5–0.8 để dễ kết hợp BM25 |
| **RAG — Hybrid** | Trọng số kết hợp Vector + BM25 + RRF | `0.45 * Vec + 0.35 * BM25 + 0.20 * RRF(k=60)` | `VietnameseBm25Index.java:179-195` | Vừa hiểu ngữ nghĩa (Qdrant), vừa bắt chuẩn danh từ riêng tiếng Việt (BM25) |
| **RAG — Phạm vi & Đóng cửa** | Bán kính tối đa, chống trùng điểm, chặn đóng cửa | `<= 110 km`, trùng `< 40m`, chặn `CLOSED_PERMANENTLY`/`CLOSED_TEMPORARILY` & text đóng cửa | `PlaceCandidateService.java:939-949,1380-1410,1627-1648` | Tránh địa điểm ngoài tỉnh, trùng tọa độ, hoặc địa điểm đã dừng hoạt động (vd Công viên Châu Á) |
| **RAG — Đa dạng** | Giới hạn quán cafe & hành lang ngoại thành | Tối đa `1` cafe (chỉ khi nhắc); ngoại thành ngoài `22 km` tối đa `1` hướng (<4N) hoặc `2` hướng (>=4N) | `PlaceCandidateService.java:1063-1069,1170-1286` | Tránh lịch toàn quán cafe hoặc trộn 2 huyện ngược hướng trong 1 chuyến ngắn |
| **LLM Routing** | Thứ tự chọn model & ngân sách thời gian | `service.py` → `Ollama (130s)` → `OpenRouter` → `Gemini` → `FallbackPlan` (tổng `180s`) | `AiModelClient.java:63-68,418-462` | Ưu tiên model tự fine-tune miễn phí, luôn có lưới an toàn Cloud + Fallback |
| **Self-Repair** | Điều kiện chạy lại LLM vòng 2 | Có lỗi `json:`/`days:`/bịa ID **VÀ** `elapsed < 40% timeout` (`<72s`), tối đa `1` vòng | `AiModelClient.java:278-302,650-691` | Chỉ sửa lỗi nghiêm trọng khi còn đủ thời gian, tránh treo request |
| **Cổng loại cứng (G1–G11)** | 11 tiêu chí Reject (= 0 điểm nếu vi phạm) | G1 tỉnh/50km, G2 bịa ID/tên, G3 JSON, G4 số ngày, G5 chồng giờ/buổi, G6 trùng điểm, G7 vượt NS/thiếu vé, G8 lệch tổng tiền `> max(1000, 2%)`, G9 thuần phong, G10 giờ mở cửa, G11 đổi phần không yêu cầu | `AiPromptBuilder.java:271-419`, `ai/common.py:200-325`, `Report-5.4` | Cổng chất lượng tuyệt đối: đạt KPI production khi tỷ lệ qua cổng `>= 92%` (`v3` đạt `95.0%`) |
| **Chất lượng mềm (Q1–Q6)** | Thang 10 điểm có trọng số (uncapped deduction) | Q1 Sở thích (`25%`), Q2 Thời điểm (`20%`), Q3 Nhịp độ/Di chuyển (`20%`), Q4 Bữa ăn (`15%`), Q5 Cụm khu vực ≤2 area/ngày (`10%`), Q6 Văn phong (`10%`) | `Report-5.4` sheet `60 Kịch bản đánh giá AI` | Xếp loại: `>= 8.5` Xuất sắc, `>= 7.0` Đạt, `< 7.0` Cần sửa, vi phạm G = Từ chối (`0đ`) |
| **Yêu cầu đặc biệt** | **31 mã** chọn nhanh (6 nhóm) & 3 luật xung đột (`1 BLOCK`, `2 WARN`) | Chặn `budget_saving + budget_luxury`; **100% mã còn lại đều có xử lý thật** ở Prompt + RAG + `enforceOnPlan` | `SpecialRequestCatalog.java:22-860` | Đã loại bỏ toàn bộ 10 mục chưa có xử lý cứng (`pets`, `halal`, `allergy_peanut`, `no_spicy`, `public_transit`, `motorbike`, `car`, `taxi_ridehail`, `budget_medium`, `food_lover`) |
| **An toàn đầu vào (G9)** | Chống Prompt Injection & Kiểm duyệt nội dung độc hại | Chặn token điều khiển (`<\|im_start\|>`, `[INST]`), mẫu tiêm lệnh EN/VI, ma túy/vũ khí/bạo lực/mại dâm/tự hại/tục tĩu; giới hạn `<= 1000` ký tự | `AiInputSafetyGuard.java:18-120`, `AiItineraryController.java:91,183`, `AiItineraryServiceImpl.java:168,351` | Bảo vệ 2 tầng (Controller + Service) trước khi chạm RAG/LLM/Xu |
| **Khả thi (UC043, BR-01)** | Điểm khả thi lịch trình sau tạo & sau sửa tay | `max(0, 100 - 15*errors - 5*warnings)`; 5 Error (`TIME_OVERLAP`, `TRAVEL_TIME`, `OPENING_HOURS`, `PLACE_CLOSED`, `OVER_BUDGET`), 5 Warning, 1 Info (`MAPS_UNAVAILABLE = 0đ`) | `FeasibilityRules.java:50-51,263-265` | Cảnh báo minh bạch cho người dùng theo đúng thời gian di chuyển Geoapify |

---

## 6. CẤU HÌNH & THAM SỐ

| Tham số | Giá trị mặc định | File chứa | Ảnh hưởng đến kết quả |
| :--- | :---: | :--- | :--- |
| `vietmate.ai.timeout-seconds` | `180` (giây) | `application.properties:55` | Hạn mức tổng cho cả request (Ollama + repair + fallback) |
| `OLLAMA_SHARE_SECONDS` | `130` (giây) | `AiModelClient.java:65` | Thời gian tối đa cấp cho Ollama trước khi fallback Cloud |
| `temperature` (Ollama / OpenRouter / Gemini) | `0.2` / `0.25` / `0.4` | `AiModelClient.java:709`, `colab_ollama_t4_server.ipynb:80` | Nhiệt độ thấp giúp JSON ổn định, ít bịa ID |
| `top_p` | **Không cấu hình tường minh** (dùng mặc định của model/API) | Không tìm thấy trong code | Chỉ dùng `min_p 0.1` trong `Modelfile` của Unsloth |
| `num_ctx` (Ollama) | `min(8192, 2048 + maxPredict)` (Colab Modelfile: `4096`) | `AiModelClient.java:584-586`, `colab_ollama_t4_server.ipynb:81` | Cửa sổ ngữ cảnh vừa đủ cho v3, tiết kiệm VRAM |
| `num_predict` (Ollama) | `min(5000, 400 + days * 480)` (Eval notebook: `1500`) | `AiModelClient.java:578-582`, `finetune_qlora.ipynb:168` | Chặn model sinh lan man, giảm độ trễ |
| `DEFAULT_CANDIDATE_COUNT` / `RESTAURANT_QUOTA` | `26` / `3` | `PlaceCandidateService.java:45-46` | Số ứng viên RAG lấy ra trước khi lọc `sights-only` |
| `RAG_CACHE_TTL_MS` / `MAX_SIZE` | `30 phút` / `256` entry | `PlaceCandidateService.java:55-56` | Giảm độ trễ RAG ấm xuống `0.15 ms` |
| `QUERY_CACHE_TTL_MS` / `MAX_SIZE` | `30 phút` / `512` entry | `EmbeddingService.java:68-69` | Tránh gọi lại API embedding cho truy vấn lặp |
| `CLOSED_IDS_TTL_MS` | `5 phút` | `PlaceCandidateService.java:1583` | Đồng bộ nhanh danh sách điểm đóng cửa từ MySQL |
| BM25 `K1` / `B` | `1.5` / `0.75` | `VietnameseBm25Index.java:20-21`, `ai/rag/retrieval.py:92` | Chuẩn Okapi BM25 cân bằng tần suất từ và độ dài mô tả |
| `MAX_HOP_KM` | `25 km` (validator); `110 km` (bán kính tỉnh) | `ai/common.py:21`, `PlaceCandidateService.java:1409` | Chặn nhảy cóc xa bất hợp lý giữa 2 điểm liên tiếp |
| `MAX_ATTEMPTS` (LLM retry) | `2` (Ollama `1` nếu có cloud fallback); OpenRouter embed `5` | `AiModelClient.java:63,430`, `EmbeddingService.java:39` | Chống lỗi mạng thoáng qua mà không vượt deadline |
| `textsPerMinute` (Gemini Embed) | `80` text / `65s` (OpenRouter không throttle) | `EmbeddingService.java:40,296-300` | Tránh HTTP 429 trên Gemini Free Tier |
| `MAX_AI_DAYS` / Coin cost | `10` ngày; `10 Xu` (1–3N), `15 Xu` (4–10N), `5 Xu` (regen phần), `3 Xu` (gợi ý sửa) | `AiCoinPricing.java:15-20` | Chống spam AI và kiểm soát chi phí hệ thống |


---

## 7. GIỚI HẠN & RỦI RO (ĐÁNH GIÁ THẲNG THẮN)

### 7.1. Giới hạn kỹ thuật
- **Độ trễ trên phần cứng yếu (CPU vs GPU)**:
  - Trên **GPU T4 Colab**, model `v3` mất trung vị **`27.2s`** (P90 **`31.0s`**) — nhanh gấp 2.5× so với `v2` (`67.4s` / `90.6s`), nhưng vẫn chưa đạt ngưỡng real-time `<= 5s` ghi trong `Report-5.4`.
  - Khi chạy Ollama trên **100% CPU** (không có card đồ họa rời), tốc độ chỉ đạt ~3–5 token/giây (~100–150s/lịch trình), dễ chạm ngưỡng `OLLAMA_SHARE_SECONDS = 130s` và rơi sang Cloud fallback.
- **Độ ổn định hạ tầng miễn phí**: Google Colab T4 miễn phí có thể ngắt phiên sau vài giờ; Cloudflare Quick Tunnel (`trycloudflare.com`) đổi URL mỗi lần khởi động lại.
- **Throughput đồng thời**: `OLLAMA_NUM_PARALLEL = 1` (`colab_ollama_t4_server.ipynb:117`) → xử lý tuần tự từng request AI một trên 1 GPU T4.
- **Context window & Ngôn ngữ**: `MAX_SEQ = 4096` đủ cho chuyến 1–5 ngày, nhưng chuyến dài 8–10 ngày cần gửi nhiều ứng viên (`max(12, days*5+5)` lên tới 55 điểm) có thể bị nén context hoặc giảm chất lượng. Hệ thống chỉ tối ưu cho **tiếng Việt** và **địa điểm du lịch Việt Nam** (`VietnameseTextNormalizer`, `VietnameseBm25Index`).

### 7.2. Giới hạn chất lượng & Dữ liệu
- **Độ phủ dữ liệu không đồng đều giữa các tỉnh**: Trong 3,811 bản ghi `places_import.json`, mới có **211 địa điểm ở 7 điểm đến trọng điểm** (Hà Nội, Ninh Bình, Hà Giang, Huế, Đà Nẵng–Hội An, Đà Lạt, Phú Quốc) được kiểm chứng thủ công đầy đủ giá vé, giờ mở cửa, nghỉ trưa và tọa độ (`ticket_hours_7dest_xong.csv`). Các tỉnh khác vẫn có bản ghi thiếu `open_time` hoặc `ticket_price` (được giữ `null` để không bịa đặt).
- **Dữ liệu có thể cũ theo thời gian**: Giá vé, giờ mở cửa hoặc tình trạng đóng cửa (`CLOSED_TEMPORARILY`) thay đổi thực tế ngoài đời nếu không chạy lại quy trình cập nhật `index_places.py` / `import_ticket_hours_xlsx.py`.
- **Thiên lệch phân phối loại hình trong DB gốc**: `2,625 / 3,811` (~68.9%) bản ghi là `RESTAURANT`, phải lọc cứng qua `must_not` ở Qdrant (`PlaceEmbeddingService.java:339-343`) và lọc `sights-only` trước khi gửi LLM.
- **3 ca vẫn trượt cổng cứng trên tập test offline (không qua hậu xử lý Java)**: `#518` (lệch giờ đóng cửa Chùa Thiên Mụ 30p), `#534` (lệch tên 1 điểm ở Cần Thơ), `#544` (cộng nhầm tổng tiền ở Đà Nẵng); và 7/60 ca còn cảnh báo mềm `Q5_AREA_MOVES`.

### 7.3. Bảo mật & Riêng tư
- **Prompt Injection & Kiểm duyệt nội dung độc hại (`AiInputSafetyGuard.java:18-120`)**:
  - Đã triển khai lớp phòng thủ 2 tầng tại cả Controller (`AiItineraryController.java:91,183`) và Service (`AiItineraryServiceImpl.java:168,351`) cho mọi trường văn bản tự do (`title`, `destination`, `secondDestination`, `description`, `interests`, `aiPrompt`, `note`).
  - Chặn: (1) ChatML/role delimiters (`<|im_start|>`, `[INST]`, `<<SYS>>`, `### system:`), (2) mẫu Prompt Injection tiếng Anh & tiếng Việt (`ignore previous instructions`, `bỏ qua mọi hướng dẫn trước đó`, `in ra system prompt`, `jailbreak`...), (3) nội dung vi phạm pháp luật/thuần phong mỹ tục G9 (ma túy, vũ khí/bạo lực, mại dâm, đánh bạc trái phép, tự hại, chửi thề nặng), và (4) giới hạn độ dài `<= 1,000` ký tự.
  - *Giới hạn còn lại*: Cơ chế hiện dùng rule/regex xác định (cực nhanh < 1 ms, không tốn API) — vẫn có thể bị lách bởi biến thể diễn đạt quá tinh vi (cần bổ sung model classifier chuyên dụng ở quy mô lớn).
- **API Key & Bí mật**: Được tách ra file `.env` (không commit lên git, nạp qua `spring.config.import=optional:file:.env[.properties]`). Tuy nhiên, trên môi trường demo cần đảm bảo không lộ `.env` khi chia sẻ màn hình.
- **Dữ liệu cá nhân (PII) & Phân quyền**: Không gửi email/số điện thoại/CCCD của người dùng lên LLM (chỉ gửi `destination`, `days`, `partySize`, `budget`, `interests`, `specialRequestCodes`, `aiPrompt`). Mọi endpoint AI yêu cầu đăng nhập; endpoint sửa/tạo lại yêu cầu quyền chủ chuyến (`permissionService.requireOwner`); `/dev/ai/**` yêu cầu `ROLE_ADMIN` (`SecurityConfig.java:88-93`).

### 7.4. Những gì code CHƯA làm được hoặc làm chưa tốt
1. **Chưa truyền `specialRequestCodes` ăn uống (`vegetarian`, `allergy_seafood`, `local_food`) xuống `findNearbyMealOptions`** khi người dùng bấm chọn quán ăn trên thẻ `PENDING_MEAL_*`.
2. **Chưa có monitoring/metrics tập trung** (Prometheus/Grafana cho token usage, tỷ lệ fallback Cloud vs Ollama, độ trễ P95 trên production — hiện chỉ ghi SLF4J log).
3. **Chưa có lưu log `train_loss`/`eval_loss` của v3 trong `finetune_qlora.ipynb`** (các cell output đang trống).
4. **Tệp `ai/data/eval_results.json`** mới lưu kết quả `evaluate.py` cho `Base/v1/v2` (chưa ghi đè thêm khóa `v3` vào file JSON đó; kết quả `v3` đã được tổng hợp đầy đủ trong `Report-5.4` v1.6 và `so-sanh-chi-tiet-cac-phien-ban-ai.md`).

---

## 8. ĐÁNH GIÁ & KẾT QUẢ

### 8.1. Đánh giá Retrieval (RAG)
1. **Benchmark Hybrid RAG 28 câu truy vấn tiếng Việt (`RagBenchmarkEvaluationTest.java:34-435`, corpus thật 3,811 địa điểm)**:

| Chỉ số Retrieval (28 queries, 16+ điểm đến) | Legacy Baseline | Upgraded Hybrid RAG (BM25 + Meta + Rerank + Cache) | Cải thiện |
| :--- | :---: | :---: | :---: |
| **Hit@5** | 32.14% (9/28) | **96.43% (27/28)** | **+64.29%** |
| **Hit@10** | 42.86% (12/28) | **100.00% (28/28)** | **+57.14%** |
| **MRR@10** | 0.2168 | **0.7825** | **×3.61** |
| **Avg Distinct Categories@10** | 1.96 | **5.00** | **×2.55** |
| **Constraint Violations** | 2 queries | **0 queries** | **Triệt tiêu 100%** |
| **Avg Latency (Cold / Warm Cache)** | 1.865 ms / N/A | **38.299 ms / 0.1462 ms** | **100% cache hit (28/28)** |

2. **Benchmark Embedding Model trên Qdrant (`Report-5.4` sheet `Chỉ số offline`, 1,090 địa điểm)**:
   - `paraphrase-multilingual-MiniLM-L12-v2`: Hit@1 `8.3%`, Hit@5 `8.3%`, Hit@10 `25.0%`, MRR@10 `0.107`, Recall@10 `73.8%`, `15.3 ms`.
   - `intfloat/multilingual-e5-base`: Hit@1 `33.3%`, Hit@5 `62.5%`, Hit@10 `62.5%`, MRR@10 `0.428`, Recall@10 `82.2%`, `20.0 ms`.
   - `BAAI/bge-m3`: Hit@1 `33.3%`, Hit@5 `66.7%`, Hit@10 `75.0%`, MRR@10 `0.493`, Recall@10 `66.7%`, `24.6 ms`.
   - Production chọn **`gemini-embedding-001` (768d, L2-norm)** để đạt chất lượng tiếng Việt cao hơn mà không tốn RAM tự host model.

### 8.2. Đánh giá Generation (4 Thế hệ Mô hình trên 60 Kịch bản Độc lập `501–560`)
*(Nguồn: `ai/docs/so-sanh-chi-tiet-cac-phien-ban-ai.md`, `ai/docs/Report-5.4_AI_Scoring_Criteria_VietMate_v1.3.xlsx` v1.6. Lưu ý: Dự án chấm theo bộ tiêu chí Rule-based G1–G11 & Q1–Q6, **không dùng BLEU/ROUGE/LLM-as-judge** vì lịch trình là dữ liệu có cấu trúc JSON, độ đúng nghiệp vụ quan trọng hơn độ trùng lặp n-gram văn bản.)*

| Chỉ số (`N = 60`: 30 Seen + 30 Held-out Gia Lai & TP.HCM) | Base (`0` mẫu) | `v1` (`151` mẫu) | `v2` (`239` mẫu) | **`v3` (`299` mẫu)** | Mục tiêu `Report-5.4` |
| :--- | :---: | :---: | :---: | :---: | :---: |
| **JSON hợp lệ (`valid_json`)** | 98.3% | 100.0% | 100.0% | **100.0% (60/60)** | 100.0% (ĐẠT) |
| **Vượt Cổng cứng G1–G10 (Chung)** | 3.3% (2/60) | 50.0% (30/60) | 63.3% (38/60) | **95.0% (57/60)** | **≥ 92.0% (ĐẠT)** |
| **Vượt Cổng cứng G1–G10 (Held-out)** | 0.0% (0/30) | 40.0% (12/30) | 63.3% (19/30) | **100.0% (30/30)** | **≥ 85.0% (ĐẠT)** |
| **0 lỗi tuyệt đối `validate()` (cả Q2/Q5)** | 0.0% (0/60) | 28.3% (17/60) | 23.3% (14/60) | **81.7% (49/60)** | +58.4% vs `v2` |
| **0 lỗi `validate()` trên Held-out** | 0.0% (0/30) | 20.0% (6/30) | 23.3% (7/30) | **83.3% (25/30)** | +60.0% vs `v2` |
| **Điểm TB 60 ca / Ca qua cổng (thang 10)** | 0.29 / 8.72 | 4.59 / 9.19 | 6.14 / 9.70 | **9.44 / 9.93** | **≥ 7.00 (ĐẠT)** |
| **Bịa ID (`G2_INVENTED`) / Trùng điểm (`G6`) / Vượt NS (`G7`)** | 1 / 3 / 0 | 2 / 1 / 10 | 2 / 6 / 11 | **0 / 0 / 0** | **0 (ĐẠT)** |
| **Lệch tổng tiền (`G8`) / Đổi khu vực (`Q5.2`)** | 24 / 41 | 24 / 32 | 13 / 40 | **1 / 7** | Giảm 92% / 82.5% |
| **Chặng nhảy 0 phút / < 20 phút (`Q3.3`)** | 8.8% | 13.7% | 0.0% | **0.0% (0/185)** | **0.0% (ĐẠT)** |
| **Độ trễ GPU T4 (`median_s` / `p90_s`)** | 50.5s / 64.4s | 49.6s / 66.4s | 67.4s / 90.6s | **27.2s / 31.0s** | **Nhanh gấp 2.5×** |

### 8.3. Unit Tests tự động (Java)
- Toàn bộ module `com.vietmate.ai.**.*Test` đạt **134/134 tests PASS** (`0` failures, `0` errors), bao gồm `AiInputSafetyGuardTest` (Prompt Injection & Content Moderation), `PlaceCandidateServiceTest` (bộ lọc tỉnh Huế & chặn địa điểm đóng cửa), `SpecialRequestCatalogTest` (31 mã được hậu thuẫn code thật), `FinalPlanValidatorTest`, và `RagBenchmarkEvaluationTest`.

---

## 9. CÂU HỎI PHẢN BIỆN DỰ KIẾN CỦA HỘI ĐỒNG (32 CÂU)

### Nhóm A — Kiến trúc: RAG vs Fine-tune & Lựa chọn công nghệ

**Câu 1: RAG khác Fine-tune ở điểm nào? Vì sao VietMate phải dùng CẢ HAI thay vì chỉ chọn một?**
- *Trả lời*: **RAG** (Retrieval-Augmented Generation) nạp *tri thức động, cập nhật liên tục* (3,811 địa điểm, giá vé, giờ mở cửa, trạng thái đóng cửa) vào ngữ cảnh lúc chạy; còn **Fine-tune (QLoRA)** dạy *hành vi và định dạng đầu ra* (tuân thủ JSON schema, không lặp điểm, gom cụm khu vực, tính vé, văn phong ngắn gọn). Chứng minh thực tế: Base model có đủ RAG nhưng chưa fine-tune chỉ vượt cổng cứng **3.3% (2/60)**; ngược lại nếu chỉ fine-tune mà không có RAG thì khi địa điểm đóng cửa hoặc đổi giá vé phải train lại model. Kết hợp cả hai đưa tỷ lệ vượt cổng cứng lên **95.0% (57/60)** (`so-sanh-chi-tiet-cac-phien-ban-ai.md:37-40`).

**Câu 2: Vì sao AI chỉ sinh điểm tham quan (`sights-only`) mà không sinh luôn quán ăn, khách sạn và giờ di chuyển?**
- *Trả lời*: Vì LLM mạnh về hiểu ngữ nghĩa sở thích và gom cụm địa lý, nhưng yếu về tính toán số học chính xác và khoảng cách đường bộ (`Base/v1` sai tổng tiền tới `40%`, dính nhảy `0 phút` di chuyển `13.7%`). Khi tách sang kiến trúc **v3 `sights-only`** (`AiItineraryServiceImpl.java:2397-2400`, `FixedSlotScheduleHelper.java`), code Java lo phần xác định (chèn khung ăn sáng/trưa/tối/khách sạn, tính đường đi Geoapify), giúp cắt **>50% token**, giảm độ trễ **2.5×** (`67.4s → 27.2s`), và triệt tiêu lỗi trùng điểm (`6 → 0`), vượt ngân sách (`11 → 0`), bịa ID (`2 → 0`).

**Câu 3: Vì sao chọn `Qwen2.5-7B-Instruct` mà không chọn `Llama-3.1-8B`, `Gemma-2-9B` hay `Qwen3`?**
- *Trả lời*: `Qwen2.5-7B-Instruct` hỗ trợ tiếng Việt và JSON cực ổn định ở mức 7B, chạy vừa vặn trên 1 GPU T4 16 GB ở 4-bit (`finetune_qlora.ipynb:42`). `Llama-3.1-8B` có tokenizer kém tiếng Việt (~tốn thêm 30–40% token); `Gemma-2-9B` nặng VRAM hơn trên T4; `Qwen3` mặc định bật chế độ `<think>` dễ phá cấu trúc JSON. Giữ nguyên 1 base model xuyên suốt `Base → v1 → v2 → v3` cũng giúp đối sánh khoa học công bằng.

**Câu 4: Vì sao chọn Qdrant làm Vector DB thay vì FAISS hoặc pgvector?**
- *Trả lời*: Qdrant hỗ trợ **metadata pre-filtering** rất mạnh (`must`, `must_not`, `range` bounding-box `lat/lng`, `ticket_price` tại `QdrantClient.java:171-215`, `PlaceEmbeddingService.java:329-374`) và có Qdrant Cloud miễn phí để cả nhóm dùng chung index `vietmate_places`. FAISS chỉ là thư viện in-memory không có lọc metadata mạnh; còn pgvector yêu cầu PostgreSQL trong khi hệ thống dùng MySQL.

**Câu 5: Vì sao chọn `gemini-embedding-001` (768 chiều) thay vì self-host `BAAI/bge-m3` hay `MiniLM`?**
- *Trả lời*: Nhóm đã đo trên 1,090 địa điểm (`Report-5.4` sheet `Chỉ số offline`): `MiniLM-L12-v2` chỉ đạt Hit@5 `8.3%`, `multilingual-e5-base` `62.5%`, `bge-m3` `66.7%` nhưng tốn >2 GB RAM khi self-host. `gemini-embedding-001` cắt Matryoshka còn `768` chiều + L2-normalize (`EmbeddingService.java:28,329-340`) cho chất lượng tiếng Việt tốt hơn, tiết kiệm 75% dung lượng vector so với 3072d, và chạy qua API nên server Spring Boot nhẹ nhàng.

**Câu 6: Vì sao dự án không dùng LangChain4j hay Spring AI?**
- *Trả lời*: Luồng AI của VietMate cần kiểm soát rất sâu ở mức giao thức: streaming NDJSON từ Ollama để tránh Cloudflare 524 timeout, quản lý `ThreadLocal<Long> DEADLINE = 180s` chia ngân sách thời gian giữa Ollama (`130s`) và Cloud fallback, kèm self-repair 1 vòng (`AiModelClient.java:63-68,720-796`). Tự viết trực tiếp bằng Spring `RestClient` giúp code gọn, 0 phụ thuộc nặng và kiểm soát 100% lỗi mạng/timeout.

### Nhóm B — Hallucination & Kiểm định chất lượng

**Câu 7: Làm sao đảm bảo hệ thống không bịa đặt (hallucinate) địa điểm? Đo bằng cách nào?**
- *Trả lời*: Áp dụng **4 lớp phòng thủ**: (1) Prompt đóng chỉ dùng `place_id` trong ứng viên (`AiPromptBuilder.java:24`), (2) `validatePlan` bắt mọi `not a candidate` và kích hoạt 1 vòng self-repair (`AiModelClient.java:278-291`), (3) **Strict Grounding Guard** trong `PlanQualityGuard.java:240-257` tự động thay thế hoặc xóa mọi điểm không khớp candidate pool trước khi lưu DB, (4) `PlaceMetadataExtractor` không bao giờ tự bịa `rating`/`ticket_price` khi DB thiếu. Đo bằng chỉ số `G2_INVENTED_ID` trên 60 kịch bản test: `v3` đạt **0.0% (0/60)** (`so-sanh-chi-tiet-cac-phien-ban-ai.md:45`).

**Câu 8: Vì sao ở `v3` vẫn còn 1 ca lệch tên (`#534`), 1 ca lệch giờ (`#518`), 1 ca cộng sai tiền (`#544`)?**
- *Trả lời*: Đó là kết quả chấm **raw output offline** của LLM (trước khi qua tầng hậu xử lý Java). Trên luồng chạy thật: `#518` (Chùa Thiên Mụ `17:00–18:30` vs đóng `18:00`) bị `FinalPlanValidator` tự kẹp về `18:00`; `#534` bị `PlanQualityGuard` chuẩn hóa tên theo đúng ID trong DB; `#544` (`720k != 480k`) được backend Java tự cộng lại tổng chi phí từ từng hoạt động, không tin số cộng nhẩm của LLM.

**Câu 9: Làm sao đảm bảo AI không xếp các địa điểm đã đóng cửa hoặc ngừng hoạt động (như Công viên Châu Á)?**
- *Trả lời*: `PlaceCandidateService.java` lọc bỏ trên **cả 4 nguồn**: SQL `WHERE business_status NOT IN ('CLOSED_PERMANENTLY','CLOSED_TEMPORARILY')` (`:644`), `DbPlaceMeta` cho Qdrant (`:803`), `fromPlaceSummary` cho Places API (`:848`), cache `loadClosedPlaceIds()` (TTL 5 phút) gộp vào `excluded` để chặn luôn bản ghi trong `places_import.json` (`:1581-1625`), và `isClosedText()` kiểm tra chuỗi đóng cửa trong `openHours`/`name` (`:1636-1648`). Đã kiểm chứng bằng unit test `retrieveCandidatesExcludesPermanentlyAndTemporarilyClosedPlaces` (`PlaceCandidateServiceTest.java:220`).

**Câu 10: Vì sao không dùng BLEU, ROUGE hay LLM-as-judge để đánh giá?**
- *Trả lời*: Đầu ra là lịch trình JSON có ràng buộc địa lý, thời gian, ngân sách và ID địa điểm — hai lịch trình hoàn toàn khác câu chữ vẫn có thể đều đúng 100%, nên BLEU/ROUGE (so khớp n-gram bề mặt) không đo được chất lượng thực tế. Nhóm dùng bộ chấm tự động xác định `G1–G11` & `Q1–Q6` (`ai/common.py:200-325`, `Report-5.4`) để đo chính xác 100% và tái lập được.

### Nhóm C — Dữ liệu, Chunking, Top-k & Retrieval

**Câu 11: Dữ liệu địa điểm lấy từ đâu? Có vấn đề bản quyền hay quyền riêng tư không?**
- *Trả lời*: 3,715 địa điểm gốc thu thập từ CSDL công khai của Cục Du lịch Quốc gia Việt Nam (`csdl.vietnamtourism.gov.vn`, `database/places/README.md`), sau đó kiểm chứng thủ công 211 điểm trọng điểm ở 7 tỉnh từ nguồn công khai (`ticket_hours_7dest_xong.csv`). Hoàn toàn là thông tin địa điểm du lịch công cộng, **không chứa dữ liệu cá nhân (PII)** và phục vụ mục đích nghiên cứu học thuật đồ án tốt nghiệp.

**Câu 12: Vì sao không dùng Chunking trong RAG?**
- *Trả lời*: Mỗi địa điểm là một thực thể nguyên tử ngắn gọn (tên, loại, tỉnh, địa chỉ, tóm tắt 1–3 câu) gắn liền 1 `google_place_id` và 1 tọa độ (`PlaceEmbeddingService.java:1240-1248`). Chia chunk sẽ làm một địa điểm bị phân mảnh thành nhiều vector trùng lặp trong top-k.

**Câu 13: Vì sao chọn `DEFAULT_CANDIDATE_COUNT = 26`, `K1 = 1.5`, `B = 0.75`, trọng số `0.45 / 0.35 / 0.20`? Đã benchmark chưa?**
- *Trả lời*: `26` ứng viên (`PlaceCandidateService.java:45`) đảm bảo đủ điểm cho chuyến 3–5 ngày sau khi lọc `sights-only` và loại trùng, nhưng vẫn nằm gọn trong `MAX_SEQ = 4096`. `K1=1.5, B=0.75` là tham số chuẩn Okapi BM25; RRF `k=60` là hằng số chuẩn Cormack et al. Đã kiểm chứng thực nghiệm qua `RagBenchmarkEvaluationTest` (28 truy vấn tiếng Việt): Hit@5 tăng từ `32.14%` lên **`96.43%`**, MRR@10 từ `0.2168` lên **`0.7825`**, và Hybrid BM25+Meta (`96.43%`) vượt Dense Char-Ngram (`89.29%`).

**Câu 14: Vì sao phải dùng Hybrid Search (Qdrant + BM25) thay vì chỉ dùng Vector Search?**
- *Trả lời*: Vector search hiểu tốt ý định ngữ nghĩa (ví dụ *"yên tĩnh nghỉ dưỡng"*), nhưng đôi khi bỏ sót danh từ riêng tiếng Việt ngắn, viết tắt (`kdl ba na dn`, `bt`), hoặc từ khóa chính xác. Kết hợp thêm `VietnameseBm25Index` (trọng số tên 3x, bigram 4x) và chuẩn hóa viết tắt `VietnameseTextNormalizer` giúp Hit@10 đạt **100% (28/28)** và vẫn hoạt động ổn định kể cả khi Qdrant Cloud mất kết nối.

**Câu 15: Hệ thống xử lý vấn đề sáp nhập tỉnh thành Việt Nam 2025 (ví dụ Đà Lạt / Lâm Đồng, Hội An / Đà Nẵng, Phú Quốc / An Giang, Hà Giang / Tuyên Quang) như thế nào?**
- *Trả lời*: Xử lý đồng bộ ở cả 3 nơi: `PlaceEmbeddingService.DESTINATION_TO_PROVINCES` (`:407-447`), `PlaceCandidateService.allowedProvinceTokens` (`:1443-1471`, bao gồm cả các huyện/thị xã của Huế như `Hương Thuỷ`, `Hương Trà`, `Phú Vang`), và `ai/rag/retrieval.py` (`DEST_ALIASES`, 28 ánh xạ). Nhờ đó dù người dùng nhập tên cũ hay tên mới đều truy xuất đúng địa điểm.

**Câu 16: Tại sao lại có cơ chế MMR Diversity và Exurban Corridor trong RAG?**
- *Trả lời*: Nếu chỉ lấy top-k theo điểm tương đồng thuần túy, kết quả dễ bị dồn toàn chùa hoặc toàn quán cafe, hoặc trộn 2 điểm ngoại thành ngược hướng nhau (như Ba Vì ở phía Tây và Chùa Hương ở phía Nam Hà Nội cách nhau >70 km). `selectDiverseAndClose` (`PlaceCandidateService.java:1170-1286`) phạt trùng loại hình (`-0.055`), phạt trộn >1 hành lang ngoại thành (`-0.45`), và giới hạn tối đa 1 quán cafe.

### Nhóm D — Fine-tuning: Overfitting, Data Leakage & Catastrophic Forgetting

**Câu 17: Tập train chỉ có 299 mẫu, liệu có bị Overfitting không? Hệ thống chống Overfitting bằng cách nào?**
- *Trả lời*: Với LoRA chỉ train `0.53%` tham số (`40.37M / 7.65B`, `LORA_R = 16`), 299 mẫu chất lượng cao 0 lỗi đã đủ để học cấu trúc đầu ra. Chống overfit bằng 5 cách: (1) `train_on_responses_only` không học thuộc prompt, (2) chỉ train `3 epochs` với `cosine` LR decay và `weight_decay = 0.01`, (3) tách 10% validation (`30` mẫu) và bật `load_best_model_at_end = True` theo `eval_loss` (`finetune_qlora.ipynb:94,111`), (4) `rnd.shuffle(picked)` xáo trộn thứ tự ứng viên để không học vị trí (`ai/common.py:154`), (5) kiểm chứng bằng 30 ca **Held-out** đạt **100% (30/30)** vượt cổng cứng — chứng minh không bị học vẹt.

**Câu 18: Làm sao chứng minh không bị Data Leakage giữa tập train và tập test?**
- *Trả lời*: `make_scenarios.py:82-99` tách cứng 2 tỉnh **`Gia Lai` (19 ca)** và **`TP. Hồ Chí Minh` (11 ca)** làm **Held-out** — 0 mẫu nào của 2 tỉnh này tồn tại trong `train_data.jsonl` (kể cả 13 tour thực tế của 2 tỉnh này cũng tách riêng ra `real_tours_heldout_reference.jsonl`, và khi mở rộng v3 ta chỉ bổ sung Ninh Bình, giữ nguyên TP.HCM ngoài tập train). Kết quả trên 30 ca Held-out (`100%` qua cổng cứng, `83.3%` 0 lỗi) ngang bằng thậm chí cao hơn tập Seen (`90%` qua cổng cứng, `80%` 0 lỗi).

**Câu 19: Hiện tượng Catastrophic Forgetting (quên kiến thức gốc) được kiểm soát thế nào?**
- *Trả lời*: Dùng **QLoRA** (đóng băng 100% trọng số gốc 4-bit của `Qwen2.5-7B-Instruct`, chỉ cập nhật 2 ma trận hạng thấp `r=16` chiếm 0.53% tham số) thay vì full fine-tuning, kèm learning rate vừa phải `2e-4` và `3 epochs`. Model vẫn giữ nguyên năng lực tiếng Việt của Qwen2.5 trong khi chuyên biệt hóa cho JSON lịch trình.

**Câu 20: Dữ liệu train sinh từ Gemini (`generate_drafts.py`) có phải là Knowledge Distillation không? Có bị kế thừa lỗi của Gemini không?**
- *Trả lời*: Đúng, đây là **Knowledge Distillation** từ Teacher (`google/gemini-2.5-flash-lite`) sang Student (`Qwen2.5-7B` local). Để không kế thừa lỗi của Teacher, mọi draft đều qua 3 chốt chặn: (1) `common.validate()` + 1 vòng repair trong `generate_drafts.py`, (2) script đồng bộ giá vé/giờ mở cửa thật 30/11 và loại bỏ toàn bộ `49` draft `PENDING` còn lỗi (chỉ xuất đúng `299/299` mẫu đạt 0 lỗi), (3) chuẩn hóa `strip_meals_and_hotels` + `compact_text` trong `export_train.py`.

### Nhóm E — Chi phí, Độ trễ, Vận hành & Bảo mật

**Câu 21: Chi phí huấn luyện và vận hành thực tế của hệ thống là bao nhiêu?**
- *Trả lời*: Huấn luyện trên **Google Colab T4 miễn phí** (`0 VNĐ`). Khi vận hành với Ollama tự host model `v3` (`Q4_K_M`, 4.7 GB), chi phí token LLM là **0 VNĐ**. Chi phí API duy nhất nếu có là OpenRouter/Gemini khi làm fallback hoặc embedding query mới (đã giảm mạnh nhờ LRU cache 30 phút cho cả embedding và RAG). Hệ thống có thêm cơ chế **Ví Xu AI** (`AiCoinServiceImpl`, 10–15 Xu/lượt) để chống spam.

**Câu 22: Độ trễ trung vị `27.2s` trên T4 (và ~100–150s trên CPU) có chấp nhận được với người dùng không? Hướng tối ưu?**
- *Trả lời*: Trong `Report-5.4`, mục tiêu lý tưởng là `<= 5s`, nên đây là điểm yếu nhóm thẳng thắn thừa nhận. Tuy nhiên ở bài toán lập lịch trình 1–5 ngày, chờ 15–30s trên GPU (có màn hình loading) là mức chấp nhận được ngoài thực tế (đã giảm **2.5×** so với `67.4s` của `v2`). Nếu cần chạy nhanh trên máy CPU không có GPU, nhóm đã sẵn sàng phương án train bản **`Qwen2.5-3B-Instruct` v3** (~2 GB, nhanh gấp 2.5–3× trên CPU) hoặc triển khai trên máy có GPU rời RTX 3060+/vLLM.

**Câu 23: Nếu có 50 người dùng bấm tạo lịch trình cùng lúc thì sao?**
- *Trả lời*: Hiện tại 1 instance Ollama trên Colab T4 đặt `OLLAMA_NUM_PARALLEL = 1` (`colab_ollama_t4_server.ipynb:117`), nên 50 request đồng thời sẽ xếp hàng và các request sau sẽ chạm ngưỡng `OLLAMA_SHARE_SECONDS = 130s` rồi **tự động chuyển sang OpenRouter / Gemini Cloud** để không bị treo. Để scale production thật cần thay Ollama đơn luồng bằng **vLLM** (continuous batching) trên server GPU chuyên dụng + Redis cache thay cho `ConcurrentHashMap` trong RAM.

**Câu 24: Hệ thống xử lý Prompt Injection và nội dung độc hại trong ô ghi chú tự do (`aiPrompt`) thế nào?**
- *Trả lời*: Áp dụng phòng thủ nhiều tầng: (1) **`AiInputSafetyGuard`** (`AiInputSafetyGuard.java:18-120`) kiểm tra ngay ở cả Controller (`AiItineraryController.java:91,183`) và Service (`AiItineraryServiceImpl.java:168,351`), chặn lập tức token điều khiển ChatML (`<|im_start|>`, `[INST]`), mẫu tiêm lệnh EN/VI (`ignore previous instructions`, `bỏ qua mọi hướng dẫn trước đó`, `in ra system prompt`), và từ khóa vi phạm pháp luật/thuần phong mỹ tục G9 (ma túy, vũ khí, bạo lực, mại dâm, tự hại, chửi thề nặng) trước khi gọi RAG/LLM hay trừ Xu (đã có `AiInputSafetyGuardTest` kiểm chứng); (2) ở đầu ra, `AiModelClient` ép `format: "json"` + `PlanQualityGuard` loại sạch mọi địa điểm không thuộc candidate pool + Thymeleaf `th:text` escape HTML chống XSS.

**Câu 25: Hệ thống xử lý tranh chấp đồng thời (race condition) khi trừ Xu AI thế nào?**
- *Trả lời*: `AiCoinServiceImpl.spend` dùng khóa bi quan DB (`walletRepository.findByUserIdForUpdate(userId)` — `SELECT ... FOR UPDATE`) kết hợp `idempotencyKey` (`txRepository.existsByIdempotencyKey`) để không bao giờ trừ đúp Xu (`AiCoinServiceImpl.java:104-122`). Ngoài ra, chỉ trừ Xu **sau khi `usedRealAi == true`**; nếu lỗi phải dùng `GroundedFallbackPlan` thì người dùng không mất Xu (`AiItineraryServiceImpl.java:336-340`).

### Nhóm F — Đóng góp cá nhân & Hướng cải tiến

**Câu 26: Phần nào là do bạn tự thiết kế/lập trình, phần nào dùng thư viện/model có sẵn?**
- *Trả lời*:
  - **Dùng có sẵn**: Base model `Qwen2.5-7B-Instruct`, `gemini-embedding-001`, `unsloth`/`trl` (QLoRA), Qdrant Cloud, Ollama, Geoapify Maps API, Spring Boot.
  - **Tự thiết kế & lập trình**: Toàn bộ kiến trúc lai **RAG + Fine-tune `sights-only` + 5 tầng hậu xử lý Java** (61 file trong `com.vietmate.ai`), `AiInputSafetyGuard` (Prompt Injection & Content Moderation), bộ `VietnameseTextNormalizer` + `VietnameseBm25Index` + Hybrid RRF/MMR/Corridor, `AiModelClient` routing/streaming/self-repair, `SpecialRequestCatalog` (31 mã + 3 luật xung đột), `FixedSlotScheduleHelper`, `FinalPlanValidator`, `FeasibilityRules` (UC043), pipeline tạo/lọc/chuẩn hóa 299 mẫu train v3, 211 bản ghi dữ liệu thực tế 7 tỉnh, và 134 unit tests + benchmark 28 RAG / 60 AI scenarios.

**Câu 27: Hạn chế lớn nhất của hệ thống là gì? Nếu có thêm 1 tháng bạn sẽ làm gì?**
- *Trả lời*: 3 hạn chế lớn nhất: (1) mới có 7/34 tỉnh được xác minh đầy đủ giá vé & giờ mở cửa, (2) độ trễ vẫn ~27s trên T4 (chưa dưới 5s) và `OLLAMA_NUM_PARALLEL=1`, (3) `AiInputSafetyGuard` hiện chạy bằng rule/regex xác định và chưa nối `specialRequestCodes` ăn uống xuống `findNearbyMealOptions`. Nếu có thêm 1 tháng sẽ: (a) triển khai vLLM + thử nghiệm bản 3B tối ưu tốc độ < 5s, (b) nối bộ lọc chay/dị ứng hải sản xuống API gợi ý quán ăn, (c) bổ sung model classifier kiểm duyệt nâng cao & mở rộng dữ liệu chuẩn cho đủ 15–20 tỉnh du lịch trọng điểm.

### Nhóm G — Các câu "bẫy" của hội đồng

**Câu 28 (Bẫy): Nếu dữ liệu địa điểm thay đổi (một điểm đột ngột đóng cửa hoặc đổi giá vé) thì phải train lại model không?**
- *Trả lời*: **KHÔNG cần train lại model.** Giá vé, giờ mở cửa và `business_status` nằm trong MySQL & Qdrant (tầng RAG). Khi cập nhật `business_status = 'CLOSED_TEMPORARILY'` trong MySQL, `PlaceCandidateService.loadClosedPlaceIds()` (cache 5 phút) tự động loại địa điểm đó khỏi mọi lịch trình mới; chạy `python ai/rag/index_places.py` sẽ chỉ cập nhật payload cho bản ghi có `content_hash` thay đổi trong vài giây.

**Câu 29 (Bẫy): Nếu người dùng nhập điểm đến ngoài Việt Nam (ví dụ "Tokyo", "Paris") hoặc câu hỏi ngoài phạm vi ("viết code Java giúp tôi") thì sao?**
- *Trả lời*: Ở luồng tạo lịch trình, form yêu cầu điểm đến & ngày đi/về rõ ràng; nếu nhập điểm không có trong DB/Qdrant (`Tokyo`), `PlaceCandidateService` sẽ trả về ít/không có ứng viên nội địa và `AiModelClient` vẫn ép trả JSON theo schema lịch trình hoặc rơi vào thông báo không đủ dữ liệu ứng viên. Tuy nhiên **chưa có bộ phân loại intent chuyên biệt** để lịch sự từ chối các tỉnh ngoài Việt Nam ngay ở bước validate form — đây là điểm nhóm sẽ bổ sung kiểm tra danh sách tỉnh Việt Nam ở tầng Controller.

**Câu 30 (Bẫy): Nếu cả Ollama lẫn OpenRouter/Gemini API cùng sập hoặc hết quota trong lúc người dùng bấm tạo lịch thì sao?**
- *Trả lời*: Hệ thống **không bao giờ crash hay trả trang trắng**. `AiItineraryServiceImpl.planLeg` bắt `AiServiceException` và chuyển sang **`AiPromptBuilder.buildGroundedFallbackPlan`** (3 tầng: tour thật đã kiểm chứng `>=561.json` → draft `<561.json` trong `TrainDraftFallbackCatalog` → thuật toán nearest-neighbor trên ứng viên thật), đặt `usedRealAi = false` nên **không trừ Xu của người dùng** (`AiItineraryServiceImpl.java:2405-2416, 336-340`), vẫn chạy đủ 5 tầng hậu xử lý và trả về lịch trình hợp lệ.

**Câu 31 (Bẫy): Nếu hai nguồn dữ liệu mâu thuẫn nhau (ví dụ `places_import.json` nói điểm đang mở, còn MySQL nói `CLOSED_TEMPORARILY`; hoặc Qdrant thiếu tọa độ nhưng MySQL có) thì hệ thống tin nguồn nào?**
- *Trả lời*: Hệ thống thiết kế **MySQL là nguồn chân lý ưu tiên cao nhất (Source of Truth)**: (1) `loadDbMetaByIds` luôn lấy `opening_hours`, `latitude`, `longitude`, `business_status` mới nhất từ MySQL để đè lên kết quả Qdrant (`PlaceCandidateService.java:799-838`), (2) `mergeExcludedWithClosed` lấy danh sách ID đóng cửa từ MySQL để chặn cả bản ghi còn sót trong `places_import.json` (`:1581-1625`), (3) với trạng thái đóng cửa/giờ di chuyển khi chấm khả thi UC043, `FeasibilityServiceImpl` đối chiếu thêm trực tiếp với Geoapify Maps API.

**Câu 32 (Bẫy): Tại sao ở `SpecialRequestCatalog` bạn lại bỏ 10 mục như "Đi cùng thú cưng", "Món Halal", "Dị ứng đậu phộng", "Phương tiện công cộng", "Xe máy/Ô tô"?**
- *Trả lời*: Vì nguyên tắc trung thực kỹ thuật: CSDL hiện tại không có cột `pet_friendly`, chứng nhận Halal ở 7 tỉnh, thành phần món ăn, tuyến xe buýt hay dữ liệu đường hẹp/bãi đỗ ô tô. Thay vì giữ các checkbox chỉ để làm cảnh trong prompt, nhóm đã loại bỏ toàn bộ 10 mục chưa có xử lý cứng để **100% trong 31 mã còn lại** của `SpecialRequestCatalog` đều có xử lý thực sự ở tầng RAG/hậu xử lý và được kiểm chứng bằng unit test (`SpecialRequestCatalog.java:726-845`, `SpecialRequestCatalogTest.java:32-46`).

---

## 10. TÓM TẮT "CHEAT SHEET" 1 TRANG (HỌC THUỘC TRƯỚC GIỜ BẢO VỆ)

### Các con số & tên kỹ thuật bắt buộc nhớ
- **Stack**: Spring Boot `4.1.1` / Java `21` + MySQL + Qdrant Cloud (`vietmate_places`, `Cosine`) + Ollama (`Q4_K_M`, 4.7 GB) + Geoapify Maps.
- **RAG**: `3,811` địa điểm (`211` điểm kiểm chứng đủ vé/giờ ở **7 tỉnh**: Hà Nội, Ninh Bình, Hà Giang, Huế, Đà Nẵng, Đà Lạt, Phú Quốc); **không chunking** (1 place = 1 vector); `gemini-embedding-001` (`768d`, L2-norm); Hybrid `0.45 Vec + 0.35 BM25 (K1=1.5, B=0.75) + 0.20 RRF(k=60)`; **26 ứng viên**; cache 30 phút.
  - **Kết quả RAG (28 queries)**: Hit@5 `32.14% → 96.43%`, Hit@10 `100%`, MRR@10 `0.2168 → 0.7825`, `0` vi phạm ràng buộc, warm latency `0.15 ms`.
- **Fine-tune v3**: `Qwen2.5-7B-Instruct-bnb-4bit` + **QLoRA** (`r=16`, `alpha=16`, 7 linear modules, `0.53%` params, `LR=2e-4`, `3 epochs`, `MAX_SEQ=4096`, `adamw_8bit`, `train_on_responses_only`) trên Colab T4 miễn phí.
  - **Dataset**: `299` mẫu train sạch **0 lỗi** (`269` train / `30` val) + `60` test độc lập (`30` Seen + `30` Held-out: **Gia Lai 19, TP.HCM 11**).
  - **Tối ưu v3 (`sights-only` + JSON gọn)**: Input `-61%`, Output `-54%`, tốc độ nhanh gấp **2.5×** (`67.4s → 27.2s`, P90 `90.6s → 31.0s`).
  - **Kết quả Generation (60 ca)**: Vượt cổng cứng `Base 3.3% → v1 50.0% → v2 63.3% → v3 95.0% (57/60)` **(vượt KPI ≥ 92%)**; Held-out **`100.0% (30/30)`**; Điểm TB **`9.44/10`**; Bịa ID / Trùng điểm / Vượt NS = **`0 / 0 / 0`**.
- **An toàn & Vận hành**: `AiInputSafetyGuard` (chống Prompt Injection + kiểm duyệt G9), timeout `180s` (Ollama `130s` + Cloud fallback + 3-tier GroundedFallbackPlan), `1` vòng self-repair, `5` tầng hậu xử lý Java, UC043 `100 - 15*err - 5*warn`, chỉ trừ Xu (`10–15 Xu`) khi dùng AI thật, **134/134** AI unit tests PASS.

### Câu trả lời 30 giây cho 5 câu hỏi khó nhất
1. **Vì sao dùng cả RAG và Fine-tune?** → *"RAG cung cấp dữ liệu sống (3,811 địa điểm, giá vé, đóng cửa) để không phải train lại khi dữ liệu đổi; Fine-tune QLoRA dạy model tuân thủ JSON & luật lập lịch. Base có RAG chỉ qua cổng cứng 3.3%, thêm Fine-tune v3 lên 95.0% và 100% trên tỉnh mới Held-out."*
2. **Làm sao chống Hallucination?** → *"4 lớp: Prompt đóng chỉ dùng ID ứng viên → `validatePlan` bắt lỗi + 1 vòng self-repair → `PlanQualityGuard` cưỡng bức thay/xóa mọi điểm ngoài pool → `PlaceMetadataExtractor` không bịa trường thiếu. Thực đo trên 60 ca test v3 đạt 0/60 ca bịa ID."*
3. **299 mẫu có bị Overfit / Data Leakage không?** → *"LoRA chỉ train 0.53% tham số, bật `train_on_responses_only`, 3 epochs chọn checkpoint theo `eval_loss`. Hai tỉnh Gia Lai (19 ca) và TP.HCM (11 ca) bị tách cứng 0 mẫu trong tập train, nhưng v3 vẫn đạt 30/30 (100%) vượt cổng cứng trên 2 tỉnh Held-out này."*
4. **Sao không để AI tự chọn quán ăn/khách sạn luôn?** → *"Ở v2, bắt AI 7B lo cả quán ăn/khách sạn làm tăng gấp đôi token, chậm 67.4s và gây 40 ca nhảy khu vực, 11 ca vượt ngân sách. Sang v3 tách sang `sights-only` để AI tập trung chọn điểm tham quan, còn Java `FixedSlotScheduleHelper` chèn khung ăn/ngủ theo vị trí thật — tốc độ nhanh gấp 2.5× và vượt cổng cứng tăng từ 63.3% lên 95.0%."*
5. **Nếu Ollama/API lỗi lúc demo thì sao?** → *"Hệ thống có 4 tầng routing (Ollama → OpenRouter → Gemini Direct → GroundedFallbackPlan 3 tầng), tổng deadline 180s. Kể cả khi mất toàn bộ LLM, app vẫn trả lịch trình thật từ dữ liệu curated và tự động không trừ Xu người dùng."*

---

## 11. PHỤ LỤC

### 11.1. Bảng thuật ngữ (giải thích dễ hiểu)
- **RAG (Retrieval-Augmented Generation)**: Kỹ thuật truy xuất dữ liệu thật từ CSDL/Vector DB trước, rồi nhét vào prompt để LLM dựa vào đó trả lời thay vì tự nhớ.
- **Embedding**: Biểu diễn văn bản thành một vector số thực (ở đây 768 số) sao cho hai câu cùng nghĩa có vector gần nhau về góc (`Cosine similarity`).
- **Chunking**: Chia tài liệu dài thành các đoạn nhỏ trước khi tạo embedding (dự án không dùng vì mỗi địa điểm vốn đã là 1 bản ghi ngắn độc lập).
- **BM25**: Thuật toán tìm kiếm từ khóa thống kê (giống Google search cổ điển), rất mạnh trong việc khớp đúng tên riêng/từ viết tắt tiếng Việt.
- **RRF (Reciprocal Rank Fusion)**: Công thức gộp bảng xếp hạng từ nhiều nguồn (`1 / (60 + rank)`) mà không bị lệch thang điểm giữa Vector và BM25.
- **MMR (Maximal Marginal Relevance)**: Kỹ thuật chọn kết quả vừa liên quan vừa đa dạng, tránh trả về toàn một loại địa điểm giống nhau.
- **QLoRA (Quantized Low-Rank Adaptation)**: Phương pháp fine-tune tiết kiệm VRAM bằng cách nén model gốc xuống 4-bit và chỉ huấn luyện thêm các ma trận nhỏ (0.53% tham số).
- **SFT (Supervised Fine-Tuning)**: Huấn luyện có giám sát trên các cặp `(Input prompt, Output JSON mẫu chuẩn)`.
- **GGUF (`Q4_K_M`)**: Định dạng file nén trọng số 4-bit chuẩn để chạy model LLM cục bộ trên Ollama / `llama.cpp`.
- **Hallucination (Ảo giác AI)**: Hiện tượng LLM tự bịa ra tên địa điểm, `place_id` hoặc thông tin không có thật.
- **Held-out set**: Tập tỉnh/dữ liệu hoàn toàn bị giấu khỏi quá trình huấn luyện để kiểm tra xem model có thực sự "hiểu luật" thay vì học thuộc lòng hay không.

### 11.2. Danh sách file nguồn chính đã đọc & đối chiếu
- **Java (`src/main/java/com/vietmate/ai/` & config)**: `pom.xml`, `src/main/resources/application.properties`, `.env.example`, `SecurityConfig.java`, `AiItineraryController.java`, `ItineraryController.java`, `AiItineraryServiceImpl.java`, `PlaceCandidateService.java`, `PlaceEmbeddingService.java`, `EmbeddingService.java`, `QdrantClient.java`, `RagQueryRewriter.java`, `VietnameseBm25Index.java`, `VietnameseTextNormalizer.java`, `PlaceMetadataExtractor.java`, `PlaceDocument.java`, `AiPromptBuilder.java`, `AiModelClient.java`, `CandidatePlace.java`, `UserPromptConstraints.java`, `PlanQualityGuard.java`, `FixedSlotScheduleHelper.java`, `FinalPlanValidator.java`, `SightTiming.java`, `SpecialRequestCatalog.java`, `TripLegs.java`, `FeasibilityRules.java`, `FeasibilityServiceImpl.java`, `AiCoinPricing.java`, `AiCoinServiceImpl.java`, `RagBenchmarkEvaluationTest.java`, `PlaceCandidateServiceTest.java`, `SpecialRequestCatalogTest.java`.
- **Python & Data (`ai/`, `database/places/`)**: `ai/common.py`, `ai/gemini.py`, `ai/service.py`, `ai/itinerary_schema.json`, `ai/rag/index_places.py`, `ai/rag/retrieval.py`, `ai/rag/enrich_places.py`, `ai/rag/apply_place_data.py`, `ai/rag/import_ticket_hours_xlsx.py`, `ai/rag/ticket_hours_7dest_xong.csv`, `ai/training/make_scenarios.py`, `ai/training/generate_drafts.py`, `ai/training/review.py`, `ai/training/export_train.py`, `ai/training/finetune_qlora.ipynb`, `ai/colab_ollama_t4_server.ipynb`, `ai/evaluation/evaluate.py`, `ai/evaluation/baseline_gemini.py`, `ai/evaluation/run_17_cases.py`, `ai/docs/so-sanh-chi-tiet-cac-phien-ban-ai.md`, `ai/docs/Report-5.4_AI_Scoring_Criteria_VietMate_v1.3.xlsx`, `database/places/places_import.json`.

### 11.3. Danh sách mục "Không tìm thấy trong code / cần bổ sung trước ngày bảo vệ"
1. **Log `train_loss` / `eval_loss` đầy đủ 3 epochs của Model v3**: Các cell output trong `finetune_qlora.ipynb` đang rỗng — cần chép thêm bảng loss từ `checkpoint-99/trainer_state.json` trên Google Drive (hiện đã biết từ ảnh chụp Colab: Epoch 1 `0.2697 / 0.2704`, Epoch 2 `0.2071 / 0.2313`, tổng `99` steps).
2. **Cập nhật khóa `predictions_finetuned_v3.jsonl` vào `ai/data/eval_results.json`**: Hiện `eval_results.json` mới chứa `Base/v1/v2` (chạy lại `python ai/evaluation/evaluate.py ...` nếu muốn đồng bộ thêm file JSON này).
3. **File `requirements.txt` cho Python**: Không tồn tại (chỉ cần giải thích ngắn với hội đồng là toàn bộ script Python dùng 100% Standard Library, riêng notebook Colab cài `unsloth`).
4. **Cấu hình `top_p`**: Không đặt tường minh trong code (chỉ đặt `temperature` và `min_p 0.1` trong `Modelfile`).
5. **Kiểm tra bộ lọc Prompt Injection & Validate tỉnh Việt Nam ở Controller**: Nếu hội đồng hỏi sâu về bảo mật input tự do (`aiPrompt`) hoặc nhập điểm đến nước ngoài, chuẩn bị sẵn câu trả lời thừa nhận hạn chế và hướng bổ sung ở Mục 7.3 & Câu 24/29.
