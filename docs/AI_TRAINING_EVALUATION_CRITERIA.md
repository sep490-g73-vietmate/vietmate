# BỘ TIÊU CHÍ ĐÁNH GIÁ HUẤN LUYỆN VÀ KIỂM ĐỊNH AI SINH LỊCH TRÌNH DU LỊCH
**Hệ thống VietMate (VietMate Itinerary AI Evaluation Framework)**

---

## 1. TỔNG QUAN VÀ NGUYÊN TẮC ĐÁNH GIÁ

Bộ tiêu chí này xác định các quy chuẩn đánh giá chất lượng mô hình AI (Large Language Models / Small Language Models như *Gemini 2.5 Flash*, *Qwen2.5-7B/3B QLoRA*) khi sinh lịch trình du lịch tự động cho người dùng.

Hệ thống đánh giá được tổ chức thành **hai tầng kiểm định nghiêm ngặt**:
1. **Tầng 1 - Tiêu chí Liệt (Hard Constraints / Fatal Flaws - Zero Tolerance)**: Đây là các điều kiện bắt buộc tiên quyết. **Nếu vi phạm bất kỳ một tiêu chí liệt nào, câu trả lời sẽ bị TỪ CHỐI NGAY LẬP TỨC (Đánh giá 0 điểm / REJECT), loại bỏ khỏi tập huấn luyện hoặc kích hoạt cơ chế tự sửa (Self-Repair) / rơi về bộ sinh dự phòng (Fallback Planner) trên hệ thống thực tế.**
2. **Tầng 2 - Tiêu chí Chất lượng & Tối ưu (Soft Constraints & Quality Scoring - Thang điểm 100)**: Áp dụng khi lịch trình đã vượt qua toàn bộ tiêu chí liệt, dùng để xếp hạng và đo lường độ thông minh, tính hợp lý và trải nghiệm người dùng.

```
                    [ĐẦU RA CỦA MÔ HÌNH AI]
                               │
                               ▼
        ┌──────────────────────────────────────────────┐
        │       KIỂM TRA TIÊU CHÍ LIỆT (TẦNG 1)        │
        │  • Ngoại tỉnh / Sai địa bàn                 │
        │  • Bịa địa điểm (Ảo giác)                   │
        │  • Sai cấu trúc JSON / Thiếu ngày           │
        │  • Trùng lặp điểm tham quan                 │
        │  • Xung đột giờ / Trùng lấn thời gian       │
        │  • Vượt ngân sách tối đa                    │
        └──────────────────────┬───────────────────────┘
                               │
              ┌────────────────┴────────────────┐
          Có vi phạm                        Không vi phạm
              │                                 │
              ▼                                 ▼
   ❌ TỪ CHỐI NGAY LẬP TỨC           ✅ CHẤM ĐIỂM CHẤT LƯỢNG (TẦNG 2)
   (Điểm = 0, REJECT / RETRY)        (Thang điểm 100: Cá nhân hóa,
                                      Giờ mở cửa, Nhịp độ, Cụm lộ trình)
```

---

## 2. TẦNG 1: CÁC TIÊU CHÍ LIỆT (HARD CONSTRAINTS - FATAL FLAWS)

> **Quy tắc tuyệt đối**: Vi phạm **>= 1 tiêu chí** dưới đây = **0 ĐIỂM (FAIL)**.

| Mã lỗi | Tiêu chí liệt | Mô tả chi tiết | Hành vi vi phạm (Ví dụ cụ thể) |
|---|---|---|---|
| **HARD-01** | **Sai địa bàn / Gợi ý ngoại tỉnh** *(Geographic Scope Violation)* | Toàn bộ các địa điểm trong lịch trình phải **100% nằm trong phạm vi tỉnh/thành phố** được yêu cầu trong prompt. Tuyệt đối không xuất hiện địa điểm ở tỉnh/thành khác. | • Khách yêu cầu: *"Đi Hà Nội 2 ngày"* nhưng AI gợi ý: *"Bà Nà Hills (Đà Nẵng)"*, *"Hồ Tuyền Lâm (Đà Lạt)"* hoặc *"Nhà hàng Đèn Lồng Đỏ (Nha Trang)"*.<br>• Khoảng cách giữa 2 điểm liên tiếp trong ngày vượt quá **70 km** hoặc thời gian di chuyển vượt quá **90 phút**. |
| **HARD-02** | **Ảo giác / Bịa địa điểm** *(Hallucination & Grounding Violation)* | Tất cả địa điểm được xếp phải thuộc danh sách **Ứng viên đầu vào (Candidate Pool)** do hệ thống RAG cung cấp. Cặp `place_id` và `place_name` phải khớp chính xác 100%. | • AI tự sinh một địa điểm không có trong danh sách 20 ứng viên.<br>• `place_id` thuộc ứng viên A nhưng `place_name` lại ghi tên ứng viên B.<br>• `place_id` rỗng hoặc mang giá trị bịa đặt không có trong database. |
| **HARD-03** | **Sai định dạng JSON & Cấu trúc Schema** *(Syntax & Schema Validity)* | Đầu ra của AI phải là một đối tượng JSON hợp lệ duy nhất, tuân thủ đúng cấu trúc `itinerary_schema.json`, không được chứa văn bản markdown thừa ngoài JSON. | • Bị lỗi cú pháp JSON (JSONDecodeError), thiếu dấu đóng mở ngoặc.<br>• Thiếu các trường gốc bắt buộc: `title`, `summary`, `days`, `total_estimated_cost`.<br>• Trả về dạng markdown kèm lời dẫn giải thích bên ngoài object JSON. |
| **HARD-04** | **Số lượng ngày không khớp** *(Day Count Mismatch)* | Số lượng ngày (`len(days)`) trong lịch trình phải **bằng chính xác** số ngày yêu cầu trong kịch bản (`scenario.days`). | • Khách yêu cầu lịch trình **3 ngày 2 đêm** nhưng AI chỉ sinh **2 ngày** hoặc sinh thừa thành **4 ngày**. |
| **HARD-05** | **Xung đột giờ & Chồng lấn thời gian** *(Temporal Inversion & Time Overlap)* | Trong cùng một ngày, các hoạt động phải diễn ra theo thứ tự thời gian tuyến tính. Không được chồng lấn giờ nhau. | • `start_time >= end_time` (VD: Bắt đầu 10:00 nhưng kết thúc 09:30).<br>• Hoạt động sau bắt đầu trước khi hoạt động trước kết thúc (VD: Điểm 1 kết thúc lúc 11:30, nhưng Điểm 2 bắt đầu lúc 11:00).<br>• Thời gian di chuyển giữa 2 điểm cần 30 phút nhưng khoảng nghỉ giữa 2 hoạt động chỉ có 5 phút. |
| **HARD-06** | **Trùng lặp điểm tham quan** *(Duplicate Sightseeing POIs)* | Mỗi điểm tham quan du lịch (Attraction/Sights) chỉ được ghé thăm **tối đa 1 lần** trong toàn bộ chuyến đi. *(Ngoại lệ: Nhà hàng ăn uống có thể quay lại nếu hợp lý)*. | • Ngày 1 đã đi *"Văn Miếu - Quốc Tử Giám"*, sang Ngày 2 lại xếp đi tiếp *"Văn Miếu - Quốc Tử Giám"*. |
| **HARD-07** | **Vượt ngân sách tối đa** *(Hard Budget Ceiling Overrun)* | Tổng chi phí dự kiến (`total_estimated_cost`) không được vượt quá số tiền ngân sách tối đa (`budget_vnd`) mà người dùng đã thiết lập. | • Ngân sách khách đặt là **3.000.000 đ**, nhưng tổng chi phí AI tính toán lên tới **3.800.000 đ**. |
| **HARD-08** | **Không đồng nhất toán học về chi phí** *(Cost Inconsistency)* | Tổng chi phí khai báo ở `total_estimated_cost` phải bằng chính xác tổng chi phí ước tính của tất cả hoạt động thành phần `sum(activities.estimated_cost)`. | • AI ghi `total_estimated_cost = 2.500.000 đ` nhưng khi cộng chi phí từng mục con trong các ngày lại ra `1.900.000 đ` (sai lệch > 1.000 đ hoặc > 1%). |

---

## 3. TẦNG 2: TIÊU CHÍ CHẤT LƯỢNG & ĐIỂM SỐ (SOFT CONSTRAINTS - THANG ĐIỂM 100)

Lịch trình chỉ được tính điểm ở Tầng 2 khi đã **vượt qua 100% Tiêu chí Liệt**. Điểm chất lượng được tính trên thang điểm **100**, chia thành 6 nhóm tiêu chuẩn:

```
┌─────────────────────────────────────────────────────────────┬──────────┐
│ Nhóm tiêu chí chất lượng                                    │ Trọng số │
├─────────────────────────────────────────────────────────────┼──────────┤
│ 1. Độ khớp sở thích & Ngữ cảnh khách du lịch (Persona/Needs)│  25 điểm │
│ 2. Tính logic theo buổi & Giờ mở cửa thực tế (Time/Hours)   │  20 điểm │
│ 3. Nhịp độ di chuyển & Mật độ hoạt động (Pace/Density)      │  20 điểm │
│ 4. Đảm bảo nhu cầu ăn uống ẩm thực (Meal Provision)         │  15 điểm │
│ 5. Tối ưu cụm địa lý & Lộ trình di chuyển (Geo-Clustering)  │  10 điểm │
│ 6. Văn phong & Tính thuyết phục của lý do (Explanations)    │  10 điểm │
├─────────────────────────────────────────────────────────────┼──────────┤
│ TỔNG CỘNG                                                   │ 100 điểm │
└─────────────────────────────────────────────────────────────┴──────────┘
```

### 3.1. Độ khớp sở thích & Ngữ cảnh nhóm khách (25 điểm)
- **Khớp từ khóa sở thích (15đ)**: 
  - Khách chọn *"Di tích lịch sử, Văn hóa"*: Ưu tiên các điểm bảo tàng, đền chùa, di tích cổ.
  - Khách chọn *"Ẩm thực, Check-in"*: Ưu tiên quán cà phê đẹp, đặc sản nổi tiếng, phố đi bộ.
- **Phù hợp chân dung du khách (10đ)**:
  - *Gia đình có trẻ nhỏ / Người cao tuổi*: Không xếp các hoạt động leo núi hiểm trở, trekking đường rừng, quán bar/pub ồn ào.
  - *Nhóm bạn trẻ*: Ưu tiên các hoạt động năng động, trải nghiệm khám phá, chợ đêm.

### 3.2. Tính logic theo buổi & Giờ mở cửa thực tế (20 điểm)
- **Phân bổ buổi phù hợp (10đ)**:
  - Buổi Sáng (`MORNING`): 05:30 – 11:30.
  - Buổi Chiều (`AFTERNOON`): 11:00 – 18:00.
  - Buổi Tối (`EVENING`): 17:00 – 23:00.
  - **Quy tắc địa điểm đêm**: Chợ đêm, Phố đi bộ, Bar/Pub, Tour thuyền ngắm cảnh đêm **bắt buộc** phải xếp vào buổi `EVENING` (trừ 5 điểm nếu xếp vào sáng/chiều).
- **Tuân thủ giờ mở cửa (10đ)**:
  - Nếu địa điểm có dữ liệu `open_time` và `close_time`, khung giờ `[start_time, end_time]` phải nằm hoàn toàn trong thời gian mở cửa (trừ 5đ/lần vi phạm).
  - Không xếp vào điểm đang có trạng thái `CLOSED_TEMPORARILY` hoặc `CLOSED_PERMANENTLY`.

### 3.3. Nhịp độ di chuyển & Mật độ hoạt động (20 điểm)
Số lượng hoạt động tham quan trong ngày phải tương thích với nhịp đi (`pace`) người dùng lựa chọn:
- **Thong thả (`RELAXED`)**: 3 – 4 hoạt động/ngày (tối đa 5). Mỗi điểm dừng có thời lượng tham quan thư thái (1.5 – 3 tiếng).
- **Vừa phải (`NORMAL` / `BALANCED`)**: 4 – 5 hoạt động/ngày (tối đa 6).
- **Dày đặc / Khám phá (`PACKED` / `ADVENTUROUS`)**: 6 – 7 hoạt động/ngày (tối đa 8).
- *Hình thức trừ điểm*: Xếp quá số lượng tối đa trừ 5đ/ngày vi phạm; thời lượng 1 điểm dừng dưới 20 phút (quá vội vã) trừ 3đ/lần.

### 3.4. Đảm bảo nhu cầu ăn uống ẩm thực (15 điểm)
- Mỗi ngày du lịch cần đảm bảo tối thiểu **2 bữa ăn** (bữa trưa vào khoảng 11:30 – 13:30 và bữa tối vào khoảng 18:00 – 20:00).
- Hoạt động ăn uống nên được gán cho địa điểm có loại hình `RESTAURANT` / ẩm thực nếu danh sách ứng viên có cung cấp.
- *Hình thức trừ điểm*: Ngày không có bữa ăn nào trừ 8 điểm; ngày chỉ có 1 bữa ăn trừ 4 điểm.

### 3.5. Tối ưu cụm địa lý & Tuyến đường di chuyển (10 điểm)
- **Tập trung theo cụm (Clustering)**: Các điểm tham quan trong cùng một buổi sáng hoặc chiều nên nằm cùng một quận/huyện hoặc có cự ly gần nhau (< 5 – 7 km).
- **Tránh zíc-zắc (No zigzagging)**: Không di chuyển chéo cánh thành phố rồi lại quay về điểm cũ (ví dụ: Quận 1 -> Quận 9 -> Quận 1 trong cùng một buổi).
- *Hình thức trừ điểm*: Chặng di chuyển lòng vòng không hợp lý trừ 3 – 5 điểm.

### 3.6. Văn phong & Tính thuyết phục của lý do (10 điểm)
- **Tiêu đề (`title`) & Tóm tắt (`summary`)**: Viết bằng tiếng Việt chuẩn ngữ pháp, gợi cảm xúc hứng khởi, thể hiện rõ chủ đề chuyến đi (5đ).
- **Lý do chọn điểm (`reason`)**: Mỗi hoạt động phải có lời giải thích ngắn gọn, súc tích (1 – 2 câu) giải thích tại sao điểm này phù hợp với sở thích hoặc thời điểm trong ngày (5đ).

---

## 4. BẢNG TIÊU CHUẨN XẾP HẠNG CHẤT LƯỢNG (FINAL RATING)

Kết quả của mô hình sau khi sinh lịch trình sẽ được xếp theo 4 mức độ:

| Mức đánh giá | Điều kiện | Ý nghĩa & Hành động hệ thống |
|---|---|---|
| 🟢 **XUẤT SẮC (Pass - Production Ready)** | • **0 Tiêu chí Liệt** vi phạm.<br>• Điểm chất lượng **>= 85 điểm**. | Lịch trình đạt độ tin cậy cao, hiển thị ngay cho người dùng mà không cần chỉnh sửa. Đủ tiêu chuẩn làm mẫu huấn luyện (Gold Training Data). |
| 🟡 **ĐẠT (Pass with Minor Notes)** | • **0 Tiêu chí Liệt** vi phạm.<br>• Điểm chất lượng từ **70 – 84 điểm**. | Lịch trình khả thi, có thể kèm theo một vài cảnh báo nhẹ (Warning: nhịp đi hơi dày hoặc bữa ăn chưa đa dạng). |
| 🟠 **CẦN SỬA LỖI (Self-Repair Triggered)** | • Vi phạm 1 lỗi về thời gian/chi phí hoặc điểm chất lượng **< 70 điểm**. | Hệ thống không trả về ngay cho khách mà tự động đưa lỗi vào prompt phản hồi (`AiPromptBuilder.buildRepairPrompt`) để AI sinh lại vòng 2 (Self-Repair). |
| 🔴 **TỪ CHỐI (Hard Reject - Fatal)** | • **Vi phạm bất kỳ Tiêu chí Liệt nào** (Sai tỉnh, bịa địa điểm, trùng điểm, hỏng JSON...) sau vòng sửa lỗi. | **Từ chối hoàn toàn kết quả của mô hình**. Lập tức kích hoạt bộ lập lịch dự phòng theo luật (`fallbackRuleBasedPlan`) để bảo vệ trải nghiệm người dùng. |

---

## 5. BỘ CHỈ SỐ BENCHMARK ĐỂ ĐO LƯỜNG MÔ HÌNH (OFFLINE EVALUATION)

Khi chạy đánh giá mô hình trên tập dữ liệu kiểm thử độc lập (`scenarios_test.jsonl` gồm 40 kịch bản, trong đó có các tỉnh kiểm thử giấu kín - Held-out provinces như *Hồ Chí Minh*, *Gia Lai*), bộ đo cần xuất ra các chỉ số KPI sau:

```bash
# Lệnh thực thi đánh giá tự động:
python experiments/itinerary-finetune/evaluate.py data/predictions_finetuned.jsonl
```

| Chỉ số (Metric) | Công thức / Định nghĩa | Mục tiêu tối thiểu chấp nhận (Target) |
|---|---|---|
| **JSON Validity Rate** | `Số câu trả lời đúng định dạng JSON / Tổng số kịch bản` | **100.0%** |
| **0-Error Rate (Tỉ lệ 0 lỗi liệt)** | `Số lịch trình không phạm bất kỳ tiêu chí liệt nào / Tổng số` | **>= 92.0%** |
| **Hallucination Rate (Tỉ lệ bịa điểm / ngoại tỉnh)** | `Số lịch trình có địa điểm bịa hoặc sai tỉnh / Tổng số` | **0.0% (Tuyệt đối)** |
| **Budget Compliance Rate** | `Số lịch trình có chi phí <= budget_vnd / Tổng số` | **>= 98.0%** |
| **Held-out Generalization Rate** | `Tỉ lệ 0 lỗi trên các tỉnh chưa từng xuất hiện trong tập train` | **>= 85.0%** |
| **Median Latency (Thời gian phản hồi trung vị)** | `Thời gian trung vị để mô hình hoàn thành 1 lịch trình` | **<= 5.0 giây** |
| **P90 Latency (Thời gian phản hồi phân vị 90%)** | `90% số yêu cầu hoàn thành trong khoảng thời gian này` | **<= 8.0 giây** |

---

## 6. MAPPING VÀO HỆ THỐNG MÃ NGUỒN HIỆN TẠI

Bộ tiêu chí trên được chuẩn hóa trực tiếp tương thích với các module đang chạy trong mã nguồn VietMate:

1. **Pipeline huấn luyện Python (`experiments/itinerary-finetune/`)**:
   - [`common.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/common.py): Chứa hàm `validate(output, scenario, candidates)` kiểm tra tự động các tiêu chí liệt `HARD-01` đến `HARD-08`.
   - [`evaluate.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/evaluate.py): Tính toán ma trận kết quả, tỉ lệ `valid_json`, `no_error`, `invented_place`, `over_budget`, độ trễ `p90_s`.
   - [`service.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/service.py): Tự động trả về HTTP 422 khi phát hiện vi phạm và kích hoạt 1 vòng tự sửa (Auto-repair).
2. **Backend Java Spring Boot (`src/main/java/com/vietmate/ai/`)**:
   - [`AiPromptBuilder.java`](file:///g:/Capstone_Project/Project/vietmate/src/main/java/com/vietmate/ai/service/AiPromptBuilder.java): Đóng gói System Prompt và hàm `validatePlan()` kiểm tra các lỗi schema, trùng lặp và chi phí.
   - [`FeasibilityServiceImpl.java`](file:///g:/Capstone_Project/Project/vietmate/src/main/java/com/vietmate/ai/service/impl/FeasibilityServiceImpl.java): Kiểm tra khả thi (GBR-01) bao gồm thời gian di chuyển qua Routes API (`MAX_TRAVEL_MINUTES = 90`), giờ mở cửa và trạng thái địa điểm.
   - [`PlacesClient.java`](file:///g:/Capstone_Project/Project/vietmate/src/main/java/com/vietmate/place/client/PlacesClient.java): Thực thi Geofencing 70 km loại bỏ triệt để việc POI bị gán nhầm sang tỉnh khác.

