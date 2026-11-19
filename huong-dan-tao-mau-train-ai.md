# HƯỚNG DẪN TẠO VÀ CHUẨN HÓA DỮ LIỆU HUẤN LUYỆN AI (VIETMATE ITINERARY)
> **Tài liệu nội bộ dành cho đội ngũ phát triển AI & Data VietMate**  
> **Mục tiêu:** Mở rộng tập dữ liệu từ 30 mẫu lên **200 – 300 mẫu chuẩn vàng (Golden Dataset)** để Fine-tune mô hình `Qwen2.5-7B` phục vụ đồ án tốt nghiệp Capstone.

---

## 1. TẠI SAO PHẢI CÓ QUY CHUẨN TUYỆT ĐỐI?

Mô hình AI học bằng thuật toán **Supervised Fine-Tuning (SFT)**. Mô hình sẽ coi mọi dữ liệu trong file train là **"chân lý"**:
- Nếu chúng ta đưa vào 1 mẫu sai định dạng (ví dụ: viết chữ `"Ngày 1"`, `"Buổi sáng"`, `"ước tính"`), mô hình sẽ học thói quen xấu đó và sinh lỗi khi tích hợp với Backend Spring Boot.
- Nếu chúng ta đưa vào dữ liệu chất lượng cao (đúng schema, lịch trình thông minh, tính toán tiền chuẩn xác), mô hình sẽ có tư duy lập lịch sắc sảo như một chuyên gia du lịch thực thụ.

---

## 2. BỘ 8 NGUYÊN TẮC VÀNG (BẮT BUỘC TUÂN THỦ 100%)

Khi tạo hoặc duyệt một bản nháp (draft), **bắt buộc** phải thỏa mãn 8 tiêu chí kỹ thuật sau:

| STT | Quy tắc | Quy định chuẩn | Điều cấm kỵ (Sai là loại) |
| :---: | :--- | :--- | :--- |
| **1** | **Nguồn địa điểm** | `place_id` và `place_name` phải lấy **chính xác 100%** từ danh sách ứng viên (candidate). | ❌ Cấm tự nghĩ ra địa điểm hoặc sửa tên địa điểm khác với DB. |
| **2** | **Đánh số ngày** | Trường `day` bắt buộc là **số nguyên**: `1`, `2`, `3`... | ❌ Cấm viết chuỗi: `"Ngày 1"`, `"Day 1"`, `"ngày 01"`. |
| **3** | **Phiên trong ngày** | Trường `session` **chỉ được nhận 1 trong 3 giá trị**: `MORNING`, `AFTERNOON`, `EVENING`. | ❌ Cấm viết: `"Buổi sáng"`, `"Trưa"`, `"Tối"`, `"LUNCH"`, `"DINNER"`. |
| **4** | **Định dạng chi phí** | Trường `estimated_cost` và `total_estimated_cost` bắt buộc là **số nguyên VNĐ** (ví dụ: `250000`, `1200000`, `0`). | ❌ Cấm viết chuỗi: `"250.000 VND"`, `"ước tính"`, `"250k"`, `"miễn phí"`. |
| **5** | **Khớp tổng ngân sách** | `total_estimated_cost` phải bằng **chính xác tổng chi phí** của tất cả hoạt động cộng lại, và **$\le$ ngân sách của kịch bản** (`budget_vnd`). | ❌ Cấm khai báo tổng tiền lệch với các hoạt động, cấm vượt quá ngân sách khách có. |
| **6** | **Tối ưu di chuyển (Travel Time)** | Mỗi ngày chỉ được di chuyển tối đa **2 khu vực** (`area` - quận/huyện) và **chỉ đổi khu vực 1 lần** (A $\rightarrow$ B, không được A $\rightarrow$ B $\rightarrow$ A). | ❌ Cấm nhảy cóc: Sáng ở huyện A, trưa chạy sang huyện B, chiều quay về huyện A. |
| **7** | **Nhịp sinh học & Ăn uống** | Mỗi ngày phải có bữa trưa (khung giờ `11:30 - 13:30`) và bữa tối (`18:00 - 20:30`) tại địa điểm loại `RESTAURANT`. Khung giờ hoạt động không được đè lên nhau. | ❌ Cấm thiếu bữa ăn chính, cấm giờ kết thúc nhỏ hơn giờ bắt đầu (`end_time <= start_time`). |
| **8** | **Không lặp điểm** | Mỗi điểm tham quan du lịch chỉ được đến **duy nhất 1 lần** trong suốt chuyến đi. | ❌ Cấm lặp điểm tham quan (chỉ nhà hàng mới được phép đến 2 lần nếu cần). |

---

## 3. CÁC TÌNH HUỐNG THỬ THÁCH (EDGE CASES & HARD SAMPLES)

Để mô hình giải quyết được các yêu cầu đa dạng, phức tạp của người dùng ngoài đời thực, đội ngũ cần chủ động tạo các **kịch bản thử thách**:

### 🎯 Case 1: Ngân sách siêu thấp (Ultra-tight Budget)
* **Tình huống:** Khách đi 2 ngày nhưng chỉ có 500.000 VNĐ cho cả chuyến (thường là sinh viên, phượt thủ).
* **Cách giải quyết chuẩn:**
  - 100% chọn các điểm đến có vé vào cổng 0 VNĐ (công viên, quảng trường, hồ nước, chùa chiền, làng cổ, chợ đêm).
  - Chọn nhà hàng bình dân hoặc quán ăn đường phố có giá thấp nhất trong danh sách ứng viên.
  - Tổng chi phí tuyệt đối không được vượt quá 500.000 VNĐ.

### 🎯 Case 2: Gia đình có người già hoặc trẻ nhỏ (Elderly / Family)
* **Tình huống:** Kịch bản có đối tượng `ELDERLY` (người lớn tuổi) hoặc `FAMILY` (trẻ em).
* **Cách giải quyết chuẩn:**
  - **Tuyệt đối không** chọn điểm leo núi mạo hiểm, trekking đường rừng, thể thao mạo hiểm.
  - Giảm mật độ: Mỗi buổi chỉ 1 địa điểm, dành nhiều thời gian nghỉ ngơi (1.5h - 2h/điểm).
  - Giờ kết thúc buổi tối trước 20:30 để khách về khách sạn nghỉ sớm.
  - Chọn nhà hàng có không gian ấm cúng, món ăn thuần Việt, dễ tiêu hóa.

### 🎯 Case 3: Nhịp độ dày đặc (Pace: PACKED)
* **Tình huống:** Du khách thích đi thật nhiều nơi, tối đa hóa trải nghiệm trong thời gian ngắn.
* **Cách giải quyết chuẩn:**
  - Sắp xếp 5 - 6 hoạt động/ngày nhưng **bắt buộc các điểm phải nằm sát nhau** (cùng 1 quận/huyện).
  - Thời lượng mỗi điểm từ 45 phút - 1 tiếng 15 phút.
  - Chuyển tiếp thời gian mượt mà (ví dụ: 08:00-09:15 $\rightarrow$ 09:30-10:45 $\rightarrow$ 11:00-12:30).

### 🎯 Case 4: Tỉnh ít địa điểm trong Database (Thắt cổ chai dữ liệu)
* **Tình huống:** Một số tỉnh nhỏ chỉ có khoảng 15 - 20 địa điểm trong cơ sở dữ liệu nhưng khách yêu cầu đi 3 ngày.
* **Cách giải quyết chuẩn:**
  - Tăng thời lượng trải nghiệm tại các điểm lớn (ví dụ: dành cả buổi chiều ở khu sinh thái hoặc bãi biển).
  - Phân bổ rải đều nhà hàng cho trưa và tối.
  - Tuyệt đối không để xảy ra hiện tượng bịa thêm địa điểm ngoài danh sách.

### 🎯 Case 5: Sở thích chuyên biệt (Niche Interests)
* **Tình huống:** Khách chỉ thích tâm linh (`chùa chiền, tâm linh`) hoặc chỉ thích khám phá làng nghề (`làng nghề`).
* **Cách giải quyết chuẩn:**
  - Toàn bộ các điểm tham quan buổi sáng và chiều ưu tiên 100% cho các chùa, thiền viện, đền đài hoặc làng gốm, làng dệt.
  - Trong trường `reason`, giải thích rõ lý do địa điểm này phù hợp với đức tin hoặc nét đẹp làng nghề truyền thống.

---

## 4. ĐA DẠNG HÓA VĂN PHONG YÊU CẦU (PROMPT PARAPHRASING)

Để AI hiểu được mọi cách diễn đạt tự nhiên của người dùng Việt Nam (thay vì chỉ hiểu các câu lệnh khô khan), hãy áp dụng bảng đa dạng hóa văn phong dưới đây khi viết trường `request`:

| Nhóm đối tượng | Văn phong chuẩn mẫu (Khô khan) | Văn phong tự nhiên / Đời thường (Khuyên dùng) |
| :--- | :--- | :--- |
| **Sinh viên / Phượt thủ** | *Nhóm 4 người bạn đi Hà Giang 2 ngày, thích thiên nhiên, ngân sách thấp.* | *👉 "Bọn mình là sinh viên gồm 4 đứa tính đi phượt Hà Giang cuối tuần này 2 ngày 1 đêm. Ưu tiên ngắm cảnh núi non hùng vĩ, sống ảo đẹp mà chi phí hạt dẻ tầm 1 củ rưỡi cả nhóm thôi nhé."* |
| **Cặp đôi hẹn hò** | *Cặp đôi muốn đi Đà Lạt 3 ngày, ưu tiên nghỉ dưỡng, lãng mạn.* | *👉 "Mình với người yêu định lên Đà Lạt đổi gió 3 ngày 2 đêm nhân kỷ niệm 1 năm yêu nhau. Muốn tìm chỗ nào yên tĩnh, chill chill, có view ngắm hoàng hôn với ăn tối lãng mạn một chút, budget tầm 4-5 triệu."* |
| **Gia đình nhiều thế hệ** | *Gia đình gồm 2 người lớn, 2 trẻ nhỏ và ông bà đi Nha Trang 3 ngày.* | *👉 "Nhà mình có cả bố mẹ đã lớn tuổi và 2 bé nhỏ 5 tuổi và 8 tuổi, muốn đi Nha Trang nghỉ dưỡng 3 ngày. Lịch trình nhẹ nhàng thôi đừng bắt đi bộ leo trèo nhiều, ưu tiên ẩm thực biển tươi ngon sạch sẽ."* |
| **Đi xả stress một mình (Solo)** | *Một người đi Ninh Bình 1 ngày, thích yên tĩnh, lịch thong thả.* | *👉 "Dạo này công việc áp lực quá nên mình muốn đi trốn ở Ninh Bình 1 ngày một mình. Cần nơi nào thanh tịnh, gần gũi thiên nhiên để chữa lành, không thích ồn ào xô bồ."* |
| **Khám phá văn hóa / Ẩm thực** | *Nhóm bạn đi Huế 2 ngày, ưu tiên lịch sử và ẩm thực địa phương.* | *👉 "Tụi mình có chuyến food tour kết hợp tìm hiểu lịch sử cố đô Huế 2 ngày cuối tuần. Nhờ app lên lịch ăn sập các món đặc sản từ sáng đến tối và ghé thăm các lăng tẩm nổi tiếng nhất."* |

---

## 5. QUY TRÌNH THỰC HIỆN VÀ PHÂN CHIA CÔNG VIỆC

Để đạt mục tiêu **300 mẫu chuẩn**, nhóm phân chia khối lượng theo dải ID kịch bản (Scenario ID) trong file `data/scenarios_train.jsonl`:

### 📋 Bảng phân công đề xuất:
- **Thành viên A (Đã xong):** Phụ trách `#1` $\rightarrow$ `#30` (30 mẫu - Đã nghiệm thu 100% đạt chuẩn).
- **Thành viên B:** Phụ trách `#31` $\rightarrow$ `#100` (70 mẫu).
- **Thành viên C:** Phụ trách `#101` $\rightarrow$ `#180` (80 mẫu).
- **Thành viên D:** Phụ trách `#181` $\rightarrow$ `#250` (70 mẫu).
- **Thành viên E:** Phụ trách `#251` $\rightarrow$ `#300` (50 mẫu).

### 🛠️ Các bước thao tác kỹ thuật:

#### Bước 1: Sinh nháp tự động qua OpenRouter
Mở PowerShell tại thư mục `experiments/itinerary-finetune` và chạy:
```powershell
# Ví dụ sinh 20 mẫu tiếp theo
python generate_drafts.py --split train --limit 20 --no-schema
```
*(Script sẽ tự động đọc các kịch bản chưa có file nháp và gọi OpenRouter sinh ra file JSON tương ứng trong `data/drafts/train/`)*.

#### Bước 2: Kiểm tra lỗi tự động bằng Validator
Chạy script kiểm tra để phát hiện lỗi ngay lập tức:
```powershell
python -c "
import json, glob, common
by_id = {p['google_place_id']: p for p in common.load_places()}
lines = list(open('data/scenarios_train.jsonl', encoding='utf-8'))
scenarios = {json.loads(l)['id']: json.loads(l) for l in lines}

for f in sorted(glob.glob('data/drafts/train/*.json')):
    d = json.load(open(f, encoding='utf-8-sig'))
    sc = scenarios[d['scenario_id']]
    cands = [by_id[cid] for cid in sc['candidate_ids']]
    _, errs = common.validate(d['itinerary'], sc, cands)
    if errs:
        print(f'{f}: {len(errs)} lỗi -> {errs}')
"
```

#### Bước 3: Duyệt và Phê duyệt (Approve)
Khi file `.json` đã sạch 0 lỗi, mở file và chỉnh sửa trạng thái review:
```json
"review": {
  "status": "APPROVED",
  "reviewer": "ten_thanh_vien",
  "comment": "Da kiem tra va chuan hoa dat 100%"
}
```

#### Bước 4: Xuất dữ liệu Train
Chạy script đóng gói toàn bộ mẫu `APPROVED` thành file jsonl:
```powershell
python export_train.py
```
*(Kết quả sẽ tự động ghi đè file `data/train_data.jsonl` sẵn sàng đẩy lên Colab để train)*.

---

## 6. CHECKLIST NGHIỆM THU TRƯỚC KHI PUSH CODE
Trước khi tạo Pull Request gộp dữ liệu vào nhánh chính, thành viên phải tự kiểm tra:
- [ ] Chạy `python export_train.py` không có bất kỳ dòng báo lỗi (exception) nào.
- [ ] Mọi draft mới tạo đều có `"status": "APPROVED"`.
- [ ] Không có file nháp nào vi phạm lỗi `TRAVEL_TIME` (di chuyển quá 2 khu vực trong ngày).
- [ ] Không có chi phí nào bị để dạng chuỗi text hay bị lệch tổng tiền.
