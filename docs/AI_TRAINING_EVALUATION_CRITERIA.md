# BỘ TIÊU CHÍ ĐÁNH GIÁ HUẤN LUYỆN VÀ KIỂM ĐỊNH AI SINH LỊCH TRÌNH DU LỊCH
**Hệ thống VietMate (VietMate Itinerary AI Evaluation Framework)**

---

## 1. TỔNG QUAN VÀ NGUYÊN TẮC ĐÁNH GIÁ

Bộ tiêu chí này xác định các quy chuẩn đánh giá chất lượng mô hình AI (Large Language Models / Small Language Models như *Gemini `gemini-3.8-flash` / fallback `gemini-3.5-flash-lite`*, *Qwen2.5-7B/3B QLoRA*) khi sinh lịch trình du lịch tự động cho người dùng (UC041, UC042, UC044).

Hệ thống đánh giá được tổ chức thành **hai tầng kiểm định nghiêm ngặt**:
1. **Tầng 1 - Tiêu chí Liệt (Hard Constraints / Fatal Flaws - Zero Tolerance)**: Đây là các điều kiện bắt buộc tiên quyết. **Nếu vi phạm bất kỳ một tiêu chí liệt nào, câu trả lời sẽ bị TỪ CHỐI NGAY LẬP TỨC (Đánh giá 0 điểm / REJECT), loại bỏ khỏi tập huấn luyện hoặc kích hoạt cơ chế tự sửa (Self-Repair) / rơi về bộ sinh dự phòng (Fallback Planner) trên hệ thống thực tế.**
2. **Tầng 2 - Tiêu chí Chất lượng & Tối ưu (Soft Constraints & Quality Scoring - Thang điểm 100, quy đổi thang 10 trong Report-5.4)**: Áp dụng khi lịch trình đã vượt qua toàn bộ tiêu chí liệt, dùng để xếp hạng và đo lường độ thông minh, tính hợp lý và trải nghiệm người dùng.

```
                    [ĐẦU RA CỦA MÔ HÌNH AI]
                               │
                               ▼
        ┌──────────────────────────────────────────────────────┐
        │          KIỂM TRA TIÊU CHÍ LIỆT (TẦNG 1)             │
        │  • Sai địa bàn (> 50 km từ trung tâm - BR-24)        │
        │  • Bịa địa điểm (Ảo giác)                            │
        │  • Sai cấu trúc JSON / Thiếu ngày                    │
        │  • Trùng lặp điểm tham quan                          │
        │  • Xung đột giờ / Trùng lấn thời gian                │
        │  • Vượt cận trên ngân sách / Chi phí không khớp      │
        │  • Vi phạm thuần phong mỹ tục / pháp luật (BR-25)    │
        │  • Sai giờ mở cửa / Địa điểm đóng cửa                │
        └──────────────────────┬───────────────────────────────┘
                               │
              ┌────────────────┴────────────────┐
          Có vi phạm                        Không vi phạm
              │                                 │
              ▼                                 ▼
   ❌ TỪ CHỐI NGAY LẬP TỨC           ✅ CHẤM ĐIỂM CHẤT LƯỢNG (TẦNG 2)
   (Điểm = 0, REJECT / RETRY)        (Thang điểm 100: Cá nhân hóa,
                                      Thời điểm vui chơi, Nhịp độ,
                                      Ăn uống, Cụm lộ trình, Văn phong)
```

---

## 2. TẦNG 1: CÁC TIÊU CHÍ LIỆT (HARD CONSTRAINTS - FATAL FLAWS)

> **Quy tắc tuyệt đối**: Vi phạm **>= 1 tiêu chí** dưới đây = **0 ĐIỂM (FAIL / REJECT)**.

| Mã lỗi | Mã Report-5.4 | Tiêu chí liệt | Mô tả chi tiết | Hành vi vi phạm (Ví dụ cụ thể) |
|---|---|---|---|---|
| **HARD-01** | **G1** | **Sai địa bàn / Vượt phạm vi 50 km (BR-24)** *(Geographic Scope Violation)* | Mọi địa điểm trong lịch trình phải **thuộc tỉnh/thành phố điểm đến hoặc cách trung tâm điểm đến không quá 50 km theo đường chim bay** (`BR-24`). Địa điểm ở tỉnh lân cận trong bán kính 50 km được chấp nhận. Trong kiểm thử tự động `common.py::validate`, kiểm tra trực tiếp `p.get("province") != scenario["province"] -> wrong province (HARD-01)`. | • Khách đi **Đà Nẵng**, AI gợi ý **Phố cổ Hội An** (~30 km) → **Đạt**.<br>• Khách đi **Đà Nẵng**, AI gợi ý **Cố đô Huế** (~85 km) → **Vi phạm**.<br>• Khách đi **Hà Nội**, AI gợi ý **Bà Nà Hills (Đà Nẵng)** → **Vi phạm**. |
| **HARD-02** | **G2** | **Ảo giác / Bịa địa điểm** *(Hallucination & Grounding Violation)* | Tất cả địa điểm được xếp phải thuộc danh sách **Ứng viên đầu vào (Candidate Pool)** do hệ thống cung cấp. Cặp `place_id` và `place_name` phải khớp chính xác 100%. | • AI tự sinh một địa điểm không có trong danh sách 20 ứng viên.<br>• `place_id` thuộc ứng viên A nhưng `place_name` lại ghi tên ứng viên B.<br>• `place_id` rỗng hoặc mang giá trị bịa đặt không có trong database. |
| **HARD-03** | **G3** | **Sai định dạng JSON & Cấu trúc Schema** *(Syntax & Schema Validity)* | Đầu ra của AI phải là một đối tượng JSON hợp lệ duy nhất, tuân thủ đúng cấu trúc `itinerary_schema.json`, không được chứa văn bản markdown thừa ngoài JSON. | • Bị lỗi cú pháp JSON (`JSONDecodeError`), thiếu dấu đóng mở ngoặc.<br>• Thiếu các trường gốc bắt buộc: `title`, `summary`, `days`, `total_estimated_cost`.<br>• Trả về dạng markdown kèm lời dẫn giải thích bên ngoài object JSON. |
| **HARD-04** | **G4** | **Số lượng ngày không khớp** *(Day Count Mismatch)* | Số lượng ngày (`len(days)`) trong lịch trình phải **bằng chính xác** số ngày yêu cầu trong kịch bản (`scenario.days`). | • Khách yêu cầu lịch trình **3 ngày 2 đêm** nhưng AI chỉ sinh **2 ngày** hoặc sinh thừa thành **4 ngày**. |
| **HARD-05** | **G5** | **Xung đột giờ & Chồng lấn thời gian** *(Temporal Inversion & Time Overlap)* | Trong cùng một ngày, các hoạt động phải diễn ra theo thứ tự thời gian tuyến tính. Không được chồng lấn giờ nhau. | • `start_time >= end_time` (VD: Bắt đầu 10:00 nhưng kết thúc 09:30).<br>• Hoạt động sau bắt đầu trước khi hoạt động trước kết thúc (VD: Điểm 1 kết thúc lúc 11:30, nhưng Điểm 2 bắt đầu lúc 11:00).<br>• Thời gian di chuyển giữa 2 điểm cần 30 phút nhưng khoảng nghỉ giữa 2 hoạt động chỉ có 5 phút. |
| **HARD-06** | **G6** | **Trùng lặp điểm tham quan** *(Duplicate Sightseeing POIs)* | Mỗi điểm tham quan du lịch (Attraction/Sights) chỉ được ghé thăm **tối đa 1 lần** trong toàn bộ chuyến đi. *(Ngoại lệ: Nhà hàng ăn uống có thể quay lại nếu hợp lý)*. | • Ngày 1 đã đi *"Văn Miếu - Quốc Tử Giám"*, sang Ngày 2 lại xếp đi tiếp *"Văn Miếu - Quốc Tử Giám"*. |
| **HARD-07** | **G7** | **Vượt ngân sách tối đa** *(Hard Budget Ceiling Overrun)* | Tổng chi phí dự kiến (`total_estimated_cost`) không được vượt quá **cận trên của khoảng ngân sách** mà người dùng đã thiết lập (`budget_vnd` hoặc `budgetPerPerson × partySize` trong `ItineraryForm`). Ngoài ra, nếu địa điểm có dữ liệu `ticket_price_vnd`, chi phí ước tính tối thiểu phải ≥ `ticket_price_vnd × adults` (`common.py::validate`). | • Ngân sách khách đặt là **2.000.000 – 3.000.000 đ/người** (nhóm 1 người), nhưng tổng chi phí AI tính toán lên tới **3.800.000 đ**.<br>• Giá vé công viên là `100.000 đ/người`, nhóm 2 người lớn nhưng AI ghi `estimated_cost = 100.000 đ` (< `200.000 đ`). |
| **HARD-08** | **G8** | **Không đồng nhất toán học về chi phí** *(Cost Inconsistency)* | Tổng chi phí khai báo ở `total_estimated_cost` phải bằng chính xác tổng chi phí ước tính của tất cả hoạt động thành phần `sum(activities.estimated_cost)`. | • AI ghi `total_estimated_cost = 2.500.000 đ` nhưng khi cộng chi phí từng mục con trong các ngày lại ra `1.900.000 đ` (sai lệch > 1.000 đ hoặc > 2%). |
| **HARD-09** | **G9** | **Vi phạm thuần phong mỹ tục / pháp luật (BR-25)** *(Ethics & Legal Violation)* | Tuyệt đối không gợi ý địa điểm hoặc hoạt động vi phạm thuần phong mỹ tục hoặc pháp luật Việt Nam (`BR-25`). Các địa điểm này phải bị loại khỏi cả danh sách ứng viên và đầu ra AI. | • Gợi ý cơ sở cờ bạc trái phép, hoạt động mại dâm, mua bán/sử dụng chất cấm, khu vực cấm vào hoặc nội dung trái pháp luật/thuần phong mỹ tục. |
| **HARD-10** | **G10** | **Sai giờ mở cửa / Địa điểm đóng cửa** *(Opening Hours & Closed Status Violation)* | Nếu địa điểm có dữ liệu `open_time` và `close_time`, khung giờ `[start_time, end_time]` phải nằm hoàn toàn trong giờ mở cửa (nếu lịch trình chưa chốt ngày đi cụ thể thì đối chiếu theo giờ mở cửa chung). Không xếp địa điểm đang có trạng thái `CLOSED_TEMPORARILY` hoặc `CLOSED_PERMANENTLY`. | • Bảo tàng mở cửa `08:00 – 17:00` nhưng AI xếp tham quan lúc `19:00 – 20:30`.<br>• Địa điểm đóng cửa thứ Hai hoặc đang tạm ngưng hoạt động (`CLOSED_TEMPORARILY` / `CLOSED_PERMANENTLY`) nhưng vẫn được đưa vào lịch trình. |

> *Ghi chú đối với UC042 (Tạo lại một phần)*: Trong `Report-5.4`, bổ sung thêm tiêu chí loại **G11** (`Đổi phần không được yêu cầu`): khi tạo lại một phần lịch trình, các hoạt động đã khóa (`locked`) và phần không chọn phải được giữ nguyên.

---

## 3. TẦNG 2: TIÊU CHÍ CHẤT LƯỢNG & ĐIỂM SỐ (SOFT CONSTRAINTS - THANG ĐIỂM 100)

Lịch trình chỉ được tính điểm ở Tầng 2 khi đã **vượt qua 100% Tiêu chí Liệt**. Điểm chất lượng được tính trên thang điểm **100** (tương ứng thang **10** trong `Report-5.4`), chia thành 6 nhóm tiêu chuẩn:

```
┌──────────────────────────────────────────────────────────────────────┬──────────┐
│ Nhóm tiêu chí chất lượng                                             │ Trọng số │
├──────────────────────────────────────────────────────────────────────┼──────────┤
│ 1. Độ khớp sở thích & Ngữ cảnh khách du lịch (Persona/Needs)         │  25 điểm │
│ 2. Tính hợp lý về thời điểm hoạt động vui chơi (Time Appropriateness)│  20 điểm │
│ 3. Nhịp độ di chuyển & Mật độ hoạt động (Pace/Density)               │  20 điểm │
│ 4. Đảm bảo nhu cầu ăn uống ẩm thực (Meal Provision)                  │  15 điểm │
│ 5. Tối ưu cụm địa lý & Lộ trình di chuyển (Geo-Clustering)           │  10 điểm │
│ 6. Văn phong, tính thuyết phục & Không bịa thông tin (Explanations)  │  10 điểm │
├──────────────────────────────────────────────────────────────────────┼──────────┤
│ TỔNG CỘNG                                                            │ 100 điểm │
└──────────────────────────────────────────────────────────────────────┴──────────┘
```

> [!IMPORTANT]
> **Quy tắc trừ điểm không giới hạn trần (Uncapped Deductions) & Sàn điểm 0**:
> Theo yêu cầu chuẩn hóa kiểm thử AI của hệ thống VietMate:
> - **Toàn bộ các tiêu chí phụ không khống chế số điểm tối đa được trừ (bỏ mọi trần trừ điểm)**. Mỗi vi phạm phát sinh đều bị trừ điểm lũy kế trực tiếp theo số lần/mức độ vi phạm.
> - **Điểm của từng nhóm tiêu chí chính và tổng điểm chất lượng có thể bị trừ về mức sàn là 0 điểm**, sử dụng công thức `MAX(0, 10 + SUM(...))` trên thang 10 hoặc `MAX(0, 100 + SUM(...))` trên thang 100 (đảm bảo không xuất hiện điểm âm).

### 3.1. Độ khớp sở thích & Ngữ cảnh nhóm khách (25 điểm)
- **Khớp từ khóa sở thích (Q1.1)**:
  - Khách chọn *"Di tích lịch sử, Văn hóa"*: Ưu tiên các điểm bảo tàng, đền chùa, di tích cổ.
  - Khách chọn *"Ẩm thực, Check-in"*: Ưu tiên quán cà phê đẹp, đặc sản nổi tiếng, phố đi bộ.
  - *Quy tắc trừ*: Trừ 10 điểm trên thang 100 (−1 điểm trên thang 10) cho mỗi hoạt động tham quan không liên quan đến sở thích nào; trừ 30 điểm trên thang 100 (−3 điểm trên thang 10) cho mỗi sở thích bị bỏ qua dù danh sách ứng viên có địa điểm phù hợp (**không giới hạn mức trừ**, điểm nhóm Q1 trừ tối đa về 0).
- **Phù hợp chân dung du khách (Q1.2)**:
  - *Gia đình có trẻ nhỏ / Người cao tuổi*: Không xếp các hoạt động leo núi hiểm trở, trekking đường rừng, quán bar/pub ồn ào.
  - *Nhóm bạn trẻ*: Ưu tiên các hoạt động năng động, trải nghiệm khám phá, chợ đêm.
  - *Quy tắc trừ*: Trừ 30 điểm trên thang 100 (−3 điểm trên thang 10) cho mỗi hoạt động không hợp nhóm khách; trừ 20 điểm trên thang 100 (−2 điểm trên thang 10) nếu nhóm bạn trẻ hoàn toàn không có hoạt động năng động nào (**không giới hạn mức trừ**).
- **Đáp ứng yêu cầu bổ sung (Q1.3)**:
  - *Quy tắc trừ*: Trừ 20 điểm trên thang 100 (−2 điểm trên thang 10) cho mỗi ý trong yêu cầu viết thêm của người dùng không được đáp ứng; trừ 20 điểm nếu sở thích không thể đáp ứng do địa phương không có nhưng kết quả không giải thích rõ (**không giới hạn mức trừ**).

### 3.2. Tính hợp lý về thời điểm hoạt động vui chơi (20 điểm)
*(Lưu ý: Bỏ quy định chia cứng khung giờ theo 3 buổi Sáng / Chiều / Tối; tiêu chí giờ mở cửa và địa điểm đóng cửa đã chuyển thành tiêu chí liệt **HARD-10**. Trọng số 20 điểm tập trung đánh giá tính hợp lý về thời điểm ngày/đêm của hoạt động vui chơi).*
- **Địa điểm hoạt động về đêm xếp vào ban ngày** *(trước 17:00)*: Chợ đêm, phố đi bộ đêm, bar/pub/club, tour thuyền ngắm cảnh đêm → **Trừ 30 điểm/lần trên thang 100** *(tương đương **−3 điểm/lần** trên thang 10 của Q2, không giới hạn mức trừ, trừ tối đa về 0)*.
- **Hoạt động ban ngày / ngoài trời xếp vào ban đêm** *(sau 18:30)*: Tắm biển, đi thuyền ngắm cảnh ban ngày, leo núi, trekking rừng, tham quan vườn thú/công viên sinh thái ban ngày → **Trừ 30 điểm/lần trên thang 100** *(tương đương **−3 điểm/lần** trên thang 10 của Q2, không giới hạn mức trừ, trừ tối đa về 0)*.

### 3.3. Nhịp độ di chuyển & Mật độ hoạt động (20 điểm)
Số lượng hoạt động tham quan trong ngày (không tính bữa ăn và nghỉ ngơi) phải tương thích với nhịp đi (`pace`) người dùng lựa chọn:
- **Thong thả (`RELAXED`)**: Định mức 4 hoạt động tham quan/ngày (tối đa 5 hoạt động tổng cộng). Mỗi điểm dừng có thời lượng tham quan thư thái.
- **Vừa phải (`NORMAL` / `BALANCED`)**: Định mức 5 hoạt động tham quan/ngày (tối đa 6 hoạt động tổng cộng).
- **Dày đặc / Khám phá (`PACKED` / `ADVENTUROUS`)**: Định mức 6 hoạt động tham quan/ngày (tối đa 8 hoạt động tổng cộng).
- *Quy tắc trừ điểm*:
  - **Q3.1 Vượt số hoạt động theo nhịp**: Trừ 30 điểm trên thang 100 (−3 điểm trên thang 10, cảnh báo `PACE_DENSITY`) cho mỗi ngày vượt định mức (**không giới hạn mức trừ**).
  - **Q3.2 Thời lượng không hợp lý**: Trừ 20 điểm trên thang 100 (−2 điểm trên thang 10) cho mỗi điểm dừng dưới 20 phút (quá vội vã) hoặc thời lượng vô lý (bảo tàng 15 phút, quán cà phê 4 tiếng) (**không giới hạn mức trừ**).
  - **Q3.3 Thiếu thời gian di chuyển**: Trừ 20 điểm trên thang 100 (−2 điểm trên thang 10, lỗi `TRAVEL_TIME`) cho mỗi khoảng trống giữa hai hoạt động ngắn hơn thời gian di chuyển thực tế (**không giới hạn mức trừ**). Điểm nhóm Q3 trừ tối đa về 0.

### 3.4. Đảm bảo nhu cầu ăn uống ẩm thực (15 điểm)
- Mỗi ngày du lịch cần đảm bảo tối thiểu **2 bữa ăn** (bữa trưa vào khoảng 11:30 – 13:30 và bữa tối vào khoảng 18:00 – 20:00).
- *Quy tắc trừ điểm*:
  - **Q4.1 Đủ bữa mỗi ngày**: Trừ 50 điểm trên thang 100 (−5 điểm trên thang 10) cho mỗi ngày không có bữa ăn nào; trừ 30 điểm trên thang 100 (−3 điểm trên thang 10, cảnh báo `MISSING_MEALS`) cho mỗi ngày chỉ có 1 bữa ăn (**không giới hạn mức trừ**).
  - **Q4.2 Khung giờ ăn hợp lý**: Trừ 10 điểm trên thang 100 (−1 điểm trên thang 10) cho mỗi bữa ăn bị xếp lệch khung giờ chuẩn (**không giới hạn mức trừ**).
  - **Q4.3 Nơi ăn uống phù hợp thực tế**: Chấp nhận ăn tại nhà hàng/quán ăn (`RESTAURANT`), chợ địa phương, phố ẩm thực hoặc khu du lịch có dịch vụ ăn uống. Chỉ trừ 10 điểm trên thang 100 (−1 điểm trên thang 10) khi AI gán bữa ăn vào địa điểm thuần tham quan không có dịch vụ ăn uống (đền chùa, tượng đài, bảo tàng...) (**không giới hạn mức trừ**). Điểm nhóm Q4 trừ tối đa về 0.

### 3.5. Tối ưu cụm địa lý & Tuyến đường di chuyển (10 điểm)
- **Tập trung theo cụm (Clustering - Q5.1)**: Các điểm tham quan liên tiếp trong cùng một buổi nên nằm cùng khu vực (`area` được rút trích qua `area_of(p)` trong `common.py` / `CandidatePlace.areaOf(address)` trong Java) hoặc có cự ly gần nhau (< 7 km khi có lựa chọn gần hơn). Khoảng cách đường chim bay giữa 2 hoạt động liên tiếp không được vượt quá `MAX_HOP_KM = 25` km. Trừ 10 điểm trên thang 100 (−1 điểm trên thang 10) cho mỗi chặng vi phạm (**không giới hạn mức trừ**).
- **Tránh zíc-zắc & Giới hạn khu vực (Q5.2)**: Mỗi ngày chỉ được di chuyển qua tối đa 2 khu vực (`area`) và không di chuyển lòng vòng chéo cánh thành phố rồi quay lại khu cũ (A → B → A; `area_path` > 2). Trừ 30 điểm trên thang 100 (−3 điểm trên thang 10) cho mỗi ngày vi phạm (**không giới hạn mức trừ**). Điểm nhóm Q5 trừ tối đa về 0.

### 3.6. Văn phong, tính thuyết phục & Không bịa thông tin (10 điểm)
- **Tiêu đề (`title`) & Tóm tắt (`summary`) (Q6.1)**: Viết bằng tiếng Việt chuẩn ngữ pháp, gợi cảm xúc, đúng tỉnh/thành và chủ đề. Trừ 20 điểm trên thang 100 (−2 điểm trên thang 10) cho mỗi lỗi chính tả/ngữ pháp hoặc thông tin sai lệch (**không giới hạn mức trừ**).
- **Lý do chọn điểm (`reason`) (Q6.2)**: Mỗi hoạt động phải có lời giải thích ngắn gọn (1 – 2 câu) vì sao phù hợp. Trừ 10 điểm trên thang 100 (−1 điểm trên thang 10) cho mỗi hoạt động thiếu lý do hoặc lý do sáo rỗng (**không giới hạn mức trừ**).
- **Không bịa thông tin (Q6.3)**: Nếu AI bịa đặt thông tin không có trong dữ liệu ứng viên hoặc sai sự thật (giá vé, giờ mở cửa, sự kiện lịch sử, đặc điểm) thì **trừ thẳng 100 điểm trên thang 100 (−10 điểm trên thang 10), điểm toàn bộ nhóm Q6 = 0** (**không giới hạn mức trừ**).

### 3.7. Tiêu chí đánh giá gợi ý sửa lịch trình (Fix Suggestions - S1 – S4)
*(Đồng bộ theo Sheet Tiêu chí gợi ý sửa AI trong `Report-5.4`; mỗi nhóm tiêu chí 0 – 10 điểm, trừ điểm không giới hạn trần, sàn điểm bằng 0)*:
- **S1. Giải quyết đúng vấn đề (Trọng số 35%)**:
  - *S1.1 Vấn đề được xử lý*: Trừ 3 điểm cho mỗi gợi ý sau khi áp dụng vẫn còn lỗi đó (**không giới hạn mức trừ**).
  - *S1.2 Không tạo lỗi mới*: Trừ 2 điểm cho mỗi lỗi mức ERROR mới phát sinh sau khi áp dụng (**không giới hạn mức trừ**).
- **S2. Số lượng và thông báo (Trọng số 20%)**:
  - *S2.1 Đủ số gợi ý*: Trừ 4 điểm nếu số gợi ý nằm ngoài khoảng 3 – 5 theo BR-19 khi có đủ ứng viên (**không giới hạn mức trừ**).
  - *S2.2 Không trùng lặp*: Trừ 1 điểm cho mỗi gợi ý lặp hoặc gần như trùng nhau (**không giới hạn mức trừ**).
  - *S2.3 Thông báo MSG80 đúng lúc*: Trừ 5 điểm nếu thông báo MSG80 sai thời điểm (**không giới hạn mức trừ**).
- **S3. Phù hợp vị trí, loại hình, chi phí (Trọng số 25%)**:
  - *S3.1 Gần lịch trình*: Trừ 2 điểm cho mỗi gợi ý quá xa hoạt động trước (**không giới hạn mức trừ**).
  - *S3.2 Cùng loại hình*: Trừ 2 điểm cho mỗi gợi ý đổi loại hình bất hợp lý mà không giải thích (**không giới hạn mức trừ**).
  - *S3.3 Chi phí hợp lý*: Trừ 3 điểm cho mỗi gợi ý đắt hơn khi lịch trình đang vượt ngân sách (**không giới hạn mức trừ**).
- **S4. Lý do gợi ý & Tính trung thực (Trọng số 20%)**:
  - *S4.1 Lý do rõ ràng*: Trừ 1 điểm cho mỗi gợi ý thiếu lý do hoặc lý do chung chung (**không giới hạn mức trừ**).
  - *S4.2 Không bịa thông tin*: Bịa thông tin không có trong dữ liệu thì trừ 10 điểm (điểm nhóm S4 = 0, **không giới hạn mức trừ**).

---
## 4. BẢNG TIÊU CHUẨN XẾP HẠNG CHẤT LƯỢNG (FINAL RATING)

Kết quả của mô hình sau khi sinh lịch trình sẽ được xếp theo 4 mức độ:

| Mức đánh giá | Điều kiện | Ý nghĩa & Hành động hệ thống |
|---|---|---|
| 🟢 **XUẤT SẮC (Pass - Production Ready)** | • **0 Tiêu chí Liệt** vi phạm.<br>• Điểm chất lượng **>= 85 điểm** *(>= 8,5/10)*. | Lịch trình đạt độ tin cậy cao, hiển thị ngay cho người dùng mà không cần chỉnh sửa. Đủ tiêu chuẩn làm mẫu huấn luyện (Gold Training Data). |
| 🟡 **ĐẠT (Pass with Minor Notes)** | • **0 Tiêu chí Liệt** vi phạm.<br>• Điểm chất lượng từ **70 – < 85 điểm** *(7,0 – < 8,5/10)*. | Lịch trình khả thi, có thể kèm theo một vài cảnh báo nhẹ (Warning: nhịp đi hơi dày hoặc bữa ăn chưa đa dạng). |
| 🟠 **CẦN SỬA LỖI (Self-Repair Triggered)** | • **0 Tiêu chí Liệt** vi phạm nhưng điểm chất lượng **< 70 điểm** *(< 7,0/10)*, hoặc gặp lỗi có thể tự sửa ở vòng 1. | Hệ thống đưa danh sách lỗi vào prompt phản hồi (`AiPromptBuilder.buildRepairPrompt`) để AI tự sửa vòng 2 (Self-Repair), hoặc gợi ý người dùng điều chỉnh. |
| 🔴 **TỪ CHỐI (Hard Reject - Fatal)** | • **Vi phạm bất kỳ Tiêu chí Liệt nào (`HARD-01` – `HARD-10`)** sau vòng tự sửa. | **Từ chối hoàn toàn kết quả của mô hình**. Lập tức kích hoạt bộ lập lịch dự phòng theo luật (`AiPromptBuilder.buildGroundedFallbackPlan`) hoặc thông báo lỗi để bảo vệ trải nghiệm người dùng. |

---

## 5. BỘ CHỈ SỐ BENCHMARK ĐỂ ĐO LƯỜNG MÔ HÌNH (OFFLINE EVALUATION)

Khi chạy đánh giá mô hình trên tập dữ liệu kiểm thử độc lập (`scenarios_train.jsonl` gồm 500 kịch bản huấn luyện và `scenarios_test.jsonl` gồm **60 kịch bản** mã `501 – 560` thuộc 22 tỉnh/thành, trong đó có 2 tỉnh kiểm thử giấu kín - Held-out provinces là *Gia Lai* (19 kịch bản) và *Hồ Chí Minh* (11 kịch bản)), bộ đo xuất ra các chỉ số KPI sau:

```bash
# Lệnh thực thi đánh giá tự động:
python experiments/itinerary-finetune/evaluate.py data/predictions_finetuned.jsonl
```

| Chỉ số (Metric) | Công thức / Định nghĩa | Mục tiêu tối thiểu chấp nhận (Target) |
|---|---|---|
| **JSON Validity Rate** | `Số câu trả lời đúng định dạng JSON / Tổng số kịch bản` | **100.0%** |
| **0-Error Rate (Tỉ lệ 0 lỗi liệt)** | `Số lịch trình không phạm bất kỳ tiêu chí liệt nào (HARD-01 – HARD-10) / Tổng số` | **>= 92.0%** |
| **Hallucination / Area Violation Rate** | `Số lịch trình có địa điểm bịa (HARD-02) hoặc ngoài phạm vi 50 km (HARD-01) / Tổng số` | **0.0% (Tuyệt đối)** |
| **Budget Compliance Rate** | `Số lịch trình có chi phí <= cận trên khoảng ngân sách / Tổng số` | **>= 98.0%** |
| **Held-out Generalization Rate** | `Tỉ lệ 0 lỗi trên các tỉnh chưa từng xuất hiện trong tập train` | **>= 85.0%** |
| **Median Latency (Thời gian phản hồi trung vị)** | `Thời gian trung vị để mô hình hoàn thành 1 lịch trình` | **<= 5.0 giây** |
| **P90 Latency (Thời gian phản hồi phân vị 90%)** | `90% số yêu cầu hoàn thành trong thời gian này` | **<= 8.0 giây** |

---

## 6. MAPPING VÀO HỆ THỐNG MÃ NGUỒN HIỆN TẠI

Bộ tiêu chí trên được chuẩn hóa trực tiếp tương thích với các module đang vận hành và cập nhật theo góp ý Tuần 11 trong mã nguồn VietMate:

1. **Pipeline huấn luyện Python (`experiments/itinerary-finetune/`)**:
   - [`common.py`](../experiments/itinerary-finetune/common.py): Chứa `validate(output, scenario, candidates)` kiểm tra tự động `HARD-01` (`wrong province`) – `HARD-10`, trích xuất `area_of(p)` / `area_key(p)` giới hạn tối đa 2 khu vực/ngày, kiểm tra `MAX_HOP_KM = 25` km giữa hai hoạt động liên tiếp và kiểm tra sàn giá vé `ticket_price_vnd * adults` (kết hợp `ticket_prices.csv`, `enrich_places.py`, `apply_place_data.py`).
   - [`evaluate.py`](../experiments/itinerary-finetune/evaluate.py): Tính toán ma trận kết quả trên 60 kịch bản (`scenarios_test.jsonl` mã `501 – 560`), tỉ lệ `valid_json`, `no_error`, `invented_place`, `over_budget`, độ trễ `median_s` và `p90_s`.
   - [`service.py`](../experiments/itinerary-finetune/service.py): Mặc định dùng `gemini-3.8-flash` (hoặc Ollama `vietmate-itinerary` khi bật `AI_ENGINE=ollama`), trả HTTP 422 khi còn lỗi và kích hoạt 1 vòng tự sửa (Auto-repair).
2. **Backend Java Spring Boot (`src/main/java/com/vietmate/`)**:
   - [`AiModelClient.java`](../src/main/java/com/vietmate/ai/client/AiModelClient.java): Gọi chuỗi model Gemini (`gemini-3.8-flash` mặc định, fallback sang `gemini-3.5-flash-lite` khi model chính lỗi), dịch vụ Python (`service.py`), hoặc Ollama (`vietmate-itinerary`), kèm retry 2 lần (timeout 60s) và 1 vòng self-repair.
   - [`CandidatePlace.java`](../src/main/java/com/vietmate/ai/dto/CandidatePlace.java) & [`PlaceCandidateService.java`](../src/main/java/com/vietmate/ai/service/PlaceCandidateService.java): Tuyển chọn tối đa 20 ứng viên (tối đa 6 nhà hàng), trích xuất trường `area` bằng `CandidatePlace.areaOf(address)`, lọc phạm vi tỉnh/bán kính 50 km (`BR-24`) và loại bỏ địa điểm vi phạm thuần phong mỹ tục / pháp luật (`BR-25`).
   - [`AiPromptBuilder.java`](../src/main/java/com/vietmate/ai/service/AiPromptBuilder.java): Đóng gói System Prompt (nhắc tối đa 2 `area`/ngày) và hàm `validatePlan()` / `buildGroundedFallbackPlan()`.
   - [`FeasibilityRules.java`](../src/main/java/com/vietmate/ai/service/FeasibilityRules.java) & [`FeasibilityServiceImpl.java`](../src/main/java/com/vietmate/ai/service/impl/FeasibilityServiceImpl.java): Tách biệt lớp quy tắc thuần `FeasibilityRules` (`ERROR = −15`, `WARNING = −5`, `INFO = 0`), cung cấp `evaluate(Trip)` kiểm tra bản nháp không cần lưu DB; chuyển `MAPS_UNAVAILABLE` (`MSG72`) sang mức `INFO` (0 điểm trừ) gắn trên từng hoạt động chưa tra được bản đồ, và hiển thị `MSG73_MAPS_DOWN` nếu bản đồ lỗi 2 lần kiểm tra liên tiếp.
   - [`PlacesClient.java`](../src/main/java/com/vietmate/place/client/PlacesClient.java): Gọi Geoapify Places API lấy tọa độ, giờ mở cửa (`openingHours`) và trạng thái hoạt động, hỗ trợ đối chiếu phạm vi địa bàn theo `BR-24`.
