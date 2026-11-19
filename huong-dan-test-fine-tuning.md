# Hướng Dẫn Tự Kiểm Thử Thủ Công (Manual Test) AI Sinh Lịch Trình & Fine-Tuning

---

## ⚠️ Lưu Ý Quan Trọng Về Biến `OLLAMA_URL` Trong `.env` Trước Khi Chạy

Trong mã nguồn hiện tại của nhánh `member/tinh`:
- **Java ([`AiModelClient.java` dòng 300](file:///g:/Capstone_Project/Project/vietmate/src/main/java/com/vietmate/ai/client/AiModelClient.java#L300)):** Gọi `restClient.post().uri(ollamaUrl + "/api/chat")`
- **Python ([`service.py` dòng 36, 48](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/service.py#L36-L48)):** Gọi `post_json(f"{self.url}/api/chat", ...)`

Code đang kỳ vọng `OLLAMA_URL` là **địa chỉ URL bắt đầu bằng `http://` hoặc `https://`** (ví dụ `OLLAMA_URL=http://localhost:11434`), kèm theo tên model trong `AI_OLLAMA_MODEL=vietmate-itinerary`.
- Hiện tại ở dòng 20 của file [`.env`](file:///g:/Capstone_Project/Project/vietmate/.env#L20), giá trị gán cho `OLLAMA_URL` đang có định dạng của một chuỗi **Key/Token** (không có `http://...`), nếu để nguyên khi gọi `ollamaUrl + "/api/chat"` sẽ báo lỗi URI không hợp lệ (`URI is not absolute`).
- **Cách đặt đúng trong `.env`:**
  - Nếu bạn đang chạy Ollama trên máy local:
    ```dotenv
    OLLAMA_URL=http://localhost:11434
    AI_OLLAMA_MODEL=vietmate-itinerary
    ```
  - Nếu bạn test qua Gemini trên nhánh `member/tinh` (khi chưa bật Ollama server): tạm thời để trống `OLLAMA_URL=` hoặc comment `# OLLAMA_URL=`.

---

## Cách 1: Tự Test Bằng Tay Trên Giao Diện Web (UI End-to-End)

### Bước 1: Kiểm tra Ollama & Khởi động ứng dụng Spring Boot
- **Mục tiêu:** Chạy server VietMate kết nối với MySQL và AI model.
- **Thực hiện (trên PowerShell tại thư mục gốc `G:\Capstone_Project\Project\vietmate`):**
  ```powershell
  # 1. Nếu dùng Ollama local, kiểm tra danh sách model đã có trong Ollama:
  ollama list

  # 2. Khởi động ứng dụng Spring Boot:
  .\mvnw.cmd spring-boot:run
  ```
- **Kết quả mong đợi:** Console hiện `Started VietMateApplication in ... seconds` tại cổng `http://localhost:8080`.

---

### Bước 2: Tự test tính năng Tạo lịch trình bằng AI (`UC041`)
- **Mục tiêu:** Kiểm tra AI sinh lịch trình tự động theo điểm đến, số ngày, ngân sách, số người và sở thích.
- **Thực hiện trên trình duyệt:**
  1. Mở `http://localhost:8080/sign-in` và đăng nhập tài khoản mẫu (ví dụ tài khoản trong `database/seed.sql`).
  2. Vào mục **Lịch trình của tôi** (`/itineraries`) -> Bấm nút **"Tạo bằng AI"** (hoặc mở `/itineraries/ai/new`).
  3. Nhập thông tin thử nghiệm:
     - **Điểm đến:** `Đà Nẵng` (hoặc `Huế`, `Lâm Đồng`)
     - **Số ngày / Ngày đi – Ngày về:** `2 ngày`
     - **Số người:** `2`
     - **Ngân sách:** `3000000` (3.000.000 VND)
     - **Nhịp độ (Travel Style):** `Vừa phải (BALANCED / NORMAL)`
     - **Sở thích / Yêu cầu thêm:** `Thích biển, chụp ảnh và ẩm thực địa phương`
  4. Bấm **"Tạo lịch trình bằng AI"** và chờ khoảng 5 – 25 giây.
- **Điểm cần quan sát để đánh giá bằng tay:**
  - [ ] Trang tự động chuyển sang màn hình **Chi tiết lịch trình** (`/itineraries/{id}`) ở trạng thái `DRAFT`.
  - [ ] Có đủ **2 ngày** (`Ngày 1`, `Ngày 2`), mỗi ngày chia theo thứ tự giờ tăng dần (Sáng, Trưa, Chiều, Tối), không có 2 hoạt động nào bị chồng giờ lên nhau.
  - [ ] Tất cả địa điểm đều nằm ở **Đà Nẵng** (hoặc trong bán kính 50 km như Hội An), không bịa địa điểm ở tỉnh xa.
  - [ ] Mỗi ngày có đủ bữa ăn trưa và bữa tối tại nhà hàng/quán ăn.
  - [ ] Các địa điểm trong cùng một ngày nằm gần nhau (tối đa 2 quận/huyện một ngày, không chạy zíc-zắc).
  - [ ] Tổng chi phí dự kiến hiển thị trên trang không vượt quá ngân sách đã nhập.

---

### Bước 3: Tự test khung Kiểm tra khả thi (`UC043`)
- **Mục tiêu:** Kiểm tra bảng điểm khả thi và danh sách cảnh báo trên trang chi tiết lịch trình.
- **Thực hiện trên trang Chi tiết lịch trình (`/itineraries/{id}`):**
  1. Quan sát khung **Độ khả thi lịch trình** (Feasibility Card) ở đầu trang: mặc định khung chi tiết lỗi đang ở trạng thái **thu gọn (đóng)**.
  2. Bấm vào tiêu đề khung để **Mở rộng / Thu gọn** danh sách cảnh báo.
  3. Bấm nút **"Kiểm tra lại"** (Re-check Feasibility).
- **Điểm cần quan sát:**
  - [ ] Hiển thị điểm khả thi (`.../100`), số lượng `Lỗi (ERROR)` và `Cảnh báo (WARNING)`.
  - [ ] Đóng/mở khung cảnh báo mượt mà.

---

### Bước 4: Tự test Tạo lại một phần lịch trình bằng AI (`UC042`)
- **Mục tiêu:** Kiểm tra AI chỉ tạo lại đúng ngày hoặc buổi được chọn và giữ nguyên các hoạt động đã khóa (`locked`).
- **Thực hiện trên trang Chi tiết lịch trình (`/itineraries/{id}`):**
  1. Tại **Ngày 1**, bấm biểu tượng **Khóa (Lock 🔒)** ở 1 hoạt động buổi sáng mà bạn muốn giữ lại.
  2. Bấm nút **"Tạo lại một phần bằng AI"** (Regenerate Part).
  3. Chọn: **Ngày 1**, phạm vi: **Cả ngày** (hoặc **Buổi chiều**), nhập ghi chú thêm: `"Đổi sang các điểm tham quan văn hóa, nhẹ nhàng"` -> Bấm **"Xem phương án AI"**.
  4. Quan sát màn hình **So sánh Trước / Sau (Preview)**:
     - [ ] Hoạt động đã khóa (🔒) vẫn được giữ nguyên.
     - [ ] Các hoạt động chưa khóa được thay bằng địa điểm mới không trùng với các ngày khác.
  5. Bấm **"Áp dụng"** để lưu thay đổi vào lịch trình.

---

### Bước 5: Tự test Gợi ý sửa bằng AI (`UC044`) & Áp dụng gợi ý (`UC045`)
- **Mục tiêu:** Kiểm tra AI đề xuất 3 – 5 địa điểm thay thế cùng loại hình và cùng khu vực cho một hoạt động bị lỗi/cảnh báo.
- **Thực hiện trên trang Chi tiết lịch trình (`/itineraries/{id}`):**
  1. Mở khung **Cảnh báo khả thi** hoặc tại một hoạt động bất kỳ chưa khóa, bấm nút **"Gợi ý sửa bằng AI"** (Fix Suggestions).
  2. Quan sát danh sách gợi ý hiện ra:
     - [ ] Có từ **3 đến 5 gợi ý** thay thế (hoặc gợi ý lùi giờ nếu bị trùng giờ).
     - [ ] Địa điểm gợi ý có cùng loại hình (nhà hàng thay bằng nhà hàng, điểm tham quan thay bằng điểm tham quan), nằm gần điểm trước đó và có câu giải thích lý do bằng tiếng Việt.
  3. Bấm **"Áp dụng"** trên 1 gợi ý:
     - [ ] Hoạt động trong lịch trình được cập nhật sang địa điểm mới, giữ nguyên khung giờ cũ và hệ thống tự động chạy lại kiểm tra khả thi.

---

## Cách 2: Tự Test Bằng Tay Qua Terminal (Không Cần Mở Trình Duyệt)

Nếu bạn chỉ muốn test riêng phần **AI Fine-tuning & Dữ liệu của Tỉnh** bằng dòng lệnh trong thư mục `experiments/itinerary-finetune`:

### 1. Tự xem và duyệt bằng tay 13 mẫu lịch trình của Tỉnh (`review.py`)
Chạy lệnh sau để mở giao diện duyệt từng mẫu ngay trên Terminal:
```powershell
cd G:\Capstone_Project\Project\vietmate\experiments\itinerary-finetune
python review.py --reviewer Tung
```
- Màn hình sẽ in ra chi tiết từng lịch trình (`#1` đến `#13`), từng ngày, từng giờ, giá tiền và các dòng lỗi `! ...` ở cuối.
- Bạn có thể gõ:
  - `a` (Approve - chỉ cho phép khi mẫu có 0 lỗi)
  - `r` (Reject - từ chối mẫu lỗi)
  - `s` (Skip - bỏ qua sang mẫu tiếp theo)
  - `q` (Quit - thoát).

### 2. Tự test gọi trực tiếp Microservice AI (`service.py`) bằng tay
Mở **Terminal 1** để bật AI service:
```powershell
cd G:\Capstone_Project\Project\vietmate\experiments\itinerary-finetune
# Nếu chạy với Ollama local:
python service.py --port 8090 --engine ollama
# Hoặc nếu chạy với Gemini:
python service.py --port 8090 --engine gemini
```

Mở **Terminal 2** để bắn thử 1 yêu cầu bất kỳ do bạn tự nghĩ ra:
```powershell
# 1. Kiểm tra trạng thái service
Invoke-RestMethod -Uri "http://127.0.0.1:8090/health"

# 2. Gửi thử 1 yêu cầu lập lịch trình đi Huế 2 ngày
$body = @{
    request    = "Gia đình 3 người đi Huế 2 ngày, thích di tích lịch sử và ẩm thực cung đình, đi thong thả"
    province   = "Huế"
    days       = 2
    budget_vnd = 4000000
    pace       = "RELAXED"
    adults     = 3
    children   = 0
} | ConvertTo-Json

$res = Invoke-RestMethod -Uri "http://127.0.0.1:8090/itineraries" -Method Post -ContentType "application/json; charset=utf-8" -Body ([System.Text.Encoding]::UTF8.GetBytes($body))

# In kết quả lịch trình và danh sách lỗi (nếu có)
$res.itinerary | ConvertTo-Json -Depth 6
Write-Output "Số lỗi validator: $($res.errors.Count)"
$res.errors
Write-Output "Thời gian chạy: $($res.timing.total_s) giây"
```
