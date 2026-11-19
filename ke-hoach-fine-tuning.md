# Kế Hoạch & Phân Tích Hệ Thống AI Fine-Tuning (Nhánh `member/tinh`)

---

## Danh Sách File Đã Đọc & Đối Chiếu Nguồn Trên Nhánh `member/tinh`

### 1. Dữ liệu Huấn luyện & Kết quả đã commit của Tỉnh (`commit 9ef4f4f - "dữ liệu train model ai"`)
- [`experiments/itinerary-finetune/data/drafts/train/1.json`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/data/drafts/train/1.json) đến [`13.json`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/data/drafts/train/13.json): **13 file bản nháp huấn luyện** do Tỉnh sinh bằng `gemini-3.5-flash` và commit trong `9ef4f4f` (ngày 16/11/2026).
- [`experiments/itinerary-finetune/data/scenarios_train.jsonl`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/data/scenarios_train.jsonl) (500 kịch bản train) & [`experiments/itinerary-finetune/data/scenarios_test.jsonl`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/data/scenarios_test.jsonl) (60 kịch bản test, mã `501 – 560`).
- *Kiểm tra sự tồn tại của các file kết quả sau train trên nhánh `member/tinh`:*
  - `data/train_data.jsonl`, `data/test_data.jsonl`: **Chưa có trên nhánh `member/tinh`**.
  - `data/predictions_finetuned.jsonl`, `data/predictions_base.jsonl`, `data/predictions_gemini.jsonl`, `data/eval_results.json`: **Chưa có trên nhánh `member/tinh`**.
  - Trọng số model sau train (LoRA `adapter/` hoặc file `.gguf`): **Chưa có trong repo** (theo `finetune_qlora.ipynb:48, 139-141`, Colab lưu vào Google Drive cá nhân `/content/drive/MyDrive/vietmate-itinerary` của người chạy train).

### 2. Mã nguồn Pipeline Fine-Tuning (`experiments/itinerary-finetune/`)
- [`experiments/itinerary-finetune/common.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/common.py#L1-L271): Định nghĩa `SYSTEM_PROMPT` (dòng 25–37), hàm trích xuất khu vực hành chính `area_of` / `area_key` (dòng 46–60), `candidate_view` (dòng 63–84), `retrieve` gom cụm khu vực (dòng 98–144), `user_prompt` (dòng 147–153), và bộ kiểm định tiêu chí liệt `validate` (dòng 173–271).
- [`experiments/itinerary-finetune/make_scenarios.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/make_scenarios.py#L1-L103): Sinh 500 kịch bản train và 60 kịch bản test (giữ riêng 2 tỉnh held-out: `Hồ Chí Minh` và `Gia Lai`).
- [`experiments/itinerary-finetune/gemini.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/gemini.py#L1-L90): REST client gọi Gemini API và `embed_query` (`gemini-embedding-001`, 768 chiều). *(Lưu ý: commit `841d6a0` tích hợp OpenRouter đang nằm bên nhánh `member/tung`, có thể cherry-pick sang `member/tinh` nếu cần).*
- [`experiments/itinerary-finetune/generate_drafts.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/generate_drafts.py#L1-L72): Sinh bản nháp `data/drafts/<split>/<id>.json` kèm 1 vòng tự sửa lỗi.
- [`experiments/itinerary-finetune/review.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/review.py#L1-L73): CLI duyệt bản nháp (`APPROVED` / `REJECTED` / sửa JSON).
- [`experiments/itinerary-finetune/export_train.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/export_train.py#L1-L48): Xuất `train_data.jsonl` (chỉ lấy các bản nháp `errors == []` và đã duyệt hoặc có cờ `--allow-unreviewed`) và `test_data.jsonl`.
- [`experiments/itinerary-finetune/finetune_qlora.ipynb`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/finetune_qlora.ipynb#L1-L221): Notebook Google Colab GPU T4 huấn luyện QLoRA (`unsloth/Qwen2.5-7B-Instruct-bnb-4bit` hoặc `3B` khi `SMOKE_TEST = True`).
- [`experiments/itinerary-finetune/baseline_gemini.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/baseline_gemini.py#L1-L46), [`evaluate.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/evaluate.py#L1-L50), [`service.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/service.py#L1-L166).
- [`experiments/itinerary-finetune/itinerary_schema.json`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/itinerary_schema.json#L1-L46), [`ticket_prices.csv`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/ticket_prices.csv#L1-L20), [`enrich_places.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/enrich_places.py#L1-L112), [`apply_place_data.py`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/apply_place_data.py#L1-L115).

### 3. Tài liệu & Tiêu chí Kiểm định (Cập nhật mới nhất trên `member/tinh` - `commits 124a7f5, 00a22d7`)
- [`docs/AI_TRAINING_EVALUATION_CRITERIA.md`](file:///g:/Capstone_Project/Project/vietmate/docs/AI_TRAINING_EVALUATION_CRITERIA.md#L1-L196): Bản v1.2 cập nhật 10 tiêu chí liệt (`HARD-01` đến `HARD-10`, bổ sung `BR-24` bán kính 50 km, `BR-25` thuần phong mỹ tục/pháp luật, `HARD-10` giờ mở cửa/đóng cửa), quy tắc trừ điểm không giới hạn trần (sàn 0) cho Tầng 2 (`Q1 – Q6`), và bộ tiêu chí gợi ý sửa (`S1 – S4`).
- [`experiments/itinerary-finetune/README.md`](file:///g:/Capstone_Project/Project/vietmate/experiments/itinerary-finetune/README.md#L1-L150).

---

## 1. Tóm Tắt Yêu Cầu & Hiện Trạng Kết Quả Của Tỉnh Trên Nhánh `member/tinh`

- **Mục tiêu công việc của bạn (Tùng):** Kiểm thử, đánh giá và nghiệm thu dữ liệu/kết quả huấn luyện AI sinh lịch trình của Tỉnh trên nhánh `member/tinh` theo bộ tiêu chí `docs/AI_TRAINING_EVALUATION_CRITERIA.md` và bộ kiểm định tự động `common.py::validate` / `evaluate.py`.
- **Hiện trạng thực tế những gì Tỉnh đã đưa lên nhánh `member/tinh` (commit `9ef4f4f`):**
  1. Tỉnh mới commit **13 file dữ liệu nháp huấn luyện** tại `experiments/itinerary-finetune/data/drafts/train/1.json` .. `13.json` (sinh bằng model `gemini-3.5-flash`).
  2. Tỉnh **chưa commit** các file kết quả đầu ra từ Google Colab (`train_data.jsonl`, `test_data.jsonl`, `predictions_finetuned.jsonl`, `predictions_base.jsonl`, `eval_results.json`) và chưa cung cấp đường dẫn/file trọng số LoRA Adapter hay GGUF từ Google Drive của Tỉnh.

### Bảng Kết Quả Kiểm Định Tự Động 13 File Dữ Liệu Train Của Tỉnh (`data/drafts/train/1.json .. 13.json`)

| File | Scenario ID | Model | Thời gian (s) | Số vòng (Rounds) | Trạng thái Review | Số lỗi (`errors`) | Kết luận Kiểm định & Chi tiết lỗi |
|---|---|---|---|---|---|---|---|
| `1.json` | `#1` (Nghệ An, 2d) | `gemini-3.5-flash` | 22.0s | 1 | `PENDING` | **0** | **PASS** (Đạt toàn bộ tiêu chí liệt) |
| `2.json` | `#2` (Khánh Hòa, 2d) | `gemini-3.5-flash` | 23.8s | 1 | `PENDING` | **0** | **PASS** (Đạt toàn bộ tiêu chí liệt) |
| `3.json` | `#3` (Bắc Giang, 3d) | `gemini-3.5-flash` | 66.8s | 2 | `PENDING` | **1** | **FAIL (`TRAVEL_TIME` / `Q5.2`)**: Ngày 2 di chuyển zíc-zắc qua > 2 khu vực (`Huyện Sơn Động -> TP. Bắc Giang -> Huyện Sơn Động -> TP. Bắc Giang`) |
| `4.json` | `#4` (Lâm Đồng, 2d) | `gemini-3.5-flash` | 43.1s | 2 | `PENDING` | **0** | **PASS** (Đã tự sửa thành công ở vòng 2) |
| `5.json` | `#5` (Thanh Hóa, 4d) | `gemini-3.5-flash` | 159.7s | 2 | `PENDING` | **16** | **FAIL (`HARD-03` & `TRAVEL_TIME`)**: 15 lỗi ghi `estimated_cost` và `total_estimated_cost` dạng chuỗi `"200000 VND (ước tính)"` thay vì số nguyên `int`; 1 lỗi Ngày 3 di chuyển zíc-zắc `Pù Luông -> TP. Sầm Sơn -> Pù Luông -> TP. Sầm Sơn` |
| `6.json` | `#6` (Cần Thơ/Sóc Trăng, 2d) | `gemini-3.5-flash` | 43.4s | 2 | `PENDING` | **1** | **FAIL (`TRAVEL_TIME` / `Q5.2`)**: Ngày 2 di chuyển zíc-zắc `TP. Sóc Trăng -> Huyện Châu Thành A -> TP. Sóc Trăng` |
| `7.json` | `#7` (Quảng Bình/Quảng Trị, 3d) | `gemini-3.5-flash` | 1756.2s | 2 | `PENDING` | **15** | **FAIL (`HARD-03`)**: Ghi `estimated_cost` và `total_estimated_cost` dạng chuỗi `"240000 VND"`, `"5040000 VND"` thay vì số nguyên `int` |
| `8.json` | `#8` (Thái Nguyên, 3d) | `gemini-3.5-flash` | 92.8s | 2 | `PENDING` | **10** | **FAIL (`HARD-03`)**: Ghi `estimated_cost` và `total_estimated_cost` dạng chuỗi có dấu chấm `"60.000 VND"`, `"1.570.000 VND"` thay vì số nguyên `int` |
| `9.json` | `#9` (Đắk Lắk, 3d) | `gemini-3.5-flash` | 84.1s | 2 | `PENDING` | **15** | **FAIL (`HARD-03`)**: Ghi `estimated_cost` và `total_estimated_cost` dạng chuỗi `"600000 VND"` thay vì số nguyên `int` |
| `10.json` | `#10` (Đà Nẵng, 2d) | `gemini-3.5-flash` | 82.5s | 2 | `PENDING` | **0** | **PASS** (Đã tự sửa thành công ở vòng 2) |
| `11.json` | `#11` (Quảng Ninh, 2d) | `gemini-3.5-flash` | 27.2s | 1 | `PENDING` | **0** | **PASS** (Đạt toàn bộ tiêu chí liệt) |
| `12.json` | `#12` (An Giang/Phú Quốc, 3d) | `gemini-3.5-flash` | 58.2s | 2 | `PENDING` | **12** | **FAIL (`HARD-03`)**: Ghi `estimated_cost` và `total_estimated_cost` dạng chuỗi `"1600000 VND"` thay vì số nguyên `int` |
| `13.json` | `#13` (Cà Mau, 2d) | `gemini-3.5-flash` | 36.3s | 2 | `PENDING` | **9** | **FAIL (`HARD-03`)**: Ghi `estimated_cost` và `total_estimated_cost` dạng chuỗi `"200000 VND"` thay vì số nguyên `int` |

---

## 2. Liệt Kê Công Việc Kiểm Thử & Khắc Phục (Theo Thứ Tự Ưu Tiên)

1. **[BẮT BUỘC] Kiểm định bộ dữ liệu nháp `data/drafts/train/` của Tỉnh:**
   - Chạy kiểm tra tự động trên toàn bộ 13 file JSON trong `data/drafts/train/` và chạy thử `export_train.py --allow-unreviewed` để xác nhận số lượng mẫu hợp lệ thực tế (hiện chỉ xuất được **5/13 mẫu** do 8 mẫu còn lỗi `errors`).
2. **[BẮT BUỘC] Làm sạch / Sửa lỗi định dạng số nguyên (`estimated_cost`) cho các bản nháp bị lỗi kiểu dữ liệu và duyệt mẫu:**
   - Với 6 file (`7.json`, `8.json`, `9.json`, `12.json`, `13.json`) chỉ bị lỗi ép kiểu chuỗi `"200000 VND"` / `"60.000 VND"` sang `int` (không vi phạm lỗi lộ trình `TRAVEL_TIME`), có thể chuẩn hóa trường `estimated_cost` và `total_estimated_cost` về số nguyên `int` rồi chạy lại `common.validate` (hoặc dùng `review.py`), giúp nâng số mẫu hợp lệ trong 13 file từ **5 mẫu lên 11 mẫu**.
   - Với 3 file vi phạm `TRAVEL_TIME` (`3.json`, `5.json`, `6.json`): loại bỏ hoặc sinh lại.
3. **[BẮT BUỘC] Kiểm tra kết quả predictions & chấm điểm mô hình sau Fine-tune (`evaluate.py`):**
   - Yêu cầu Tỉnh gửi (hoặc lấy từ Google Drive Colab / khôi phục vào `experiments/itinerary-finetune/data/`) 3 file kết quả dự đoán trên 60 kịch bản test: `predictions_base.jsonl`, `predictions_finetuned.jsonl`, `predictions_gemini.jsonl`.
   - Chạy `python experiments/itinerary-finetune/evaluate.py` để kiểm định độc lập toàn bộ các chỉ số KPI Tầng 1 (`JSON Validity = 100%`, `Hallucination = 0%`, `0-Error Rate >= 92%`, `Budget Compliance >= 98%`, `Held-out Generalization >= 85%`, `p90 <= 8.0s`).
4. **[BẮT BUỘC] Kiểm thử Inference & Tích hợp Backend (`service.py` & `AiModelClient.java`):**
   - Kiểm thử nạp model Fine-tuned (qua Ollama `OLLAMA_URL` hoặc `service.py`) và chạy bộ Unit/Integration Test của module `ai`.

---

## 3. Xác Định Lưu Ý (Quy Tắc, Ràng Buộc & Tiêu Chí Nghiệm Thu)

- **[BẮT BUỘC] Quy tắc lọc mẫu của `export_train.py` (`export_train.py:34-36`):**
  - Một bản nháp chỉ được đưa vào `train_data.jsonl` khi thỏa mãn đồng thời 2 điều kiện:
    1. `review.status == "APPROVED"` (hoặc truyền cờ `--allow-unreviewed` khi `status == "PENDING"`).
    2. Mảng `d["errors"]` **phải rỗng (`[]`)**. Bất kỳ bản nháp nào còn `errors` đều bị `export_train.py` bỏ qua để không dạy mô hình học theo dữ liệu lỗi.
- **[BẮT BUỘC] Số lượng mẫu tối thiểu để huấn luyện:**
  - Để chạy `SMOKE_TEST = True` trong `finetune_qlora.ipynb` (dòng 39): cần tối thiểu **24 mẫu** trong `train_data.jsonl`.
  - Để chạy Full Training (`SMOKE_TEST = False`, `export_train.py:43-44`): kế hoạch yêu cầu **150 – 200 mẫu** đã duyệt (`APPROVED`, 0 lỗi).
- **[BẮT BUỘC] Bộ tiêu chí nghiệm thu v1.2 (`docs/AI_TRAINING_EVALUATION_CRITERIA.md` trên nhánh `member/tinh`):**
  - Tầng 1 gồm **10 tiêu chí liệt (`HARD-01` – `HARD-10`)**, trong đó `HARD-01` áp dụng `BR-24` (trong tỉnh hoặc bán kính `<= 50 km`), `HARD-09` áp dụng `BR-25` (thuần phong mỹ tục/pháp luật), `HARD-10` áp dụng cho giờ mở cửa/đóng cửa.
  - Tầng 2 (`Q1 – Q6`, thang 100 quy đổi thang 10) và Gợi ý sửa (`S1 – S4`) áp dụng quy tắc **trừ điểm không giới hạn trần (Uncapped Deductions) với sàn điểm 0**.

---

## 4. Phát Hiện Vấn Đề Trên Nhánh `member/tinh`

1. **Dữ liệu train của Tỉnh mới dừng ở 13 bản nháp (`1.json .. 13.json`), trong đó chỉ có 5 bản nháp đạt 0 lỗi:**
   - Tỉnh chạy `generate_drafts.py` bằng `gemini-3.5-flash` ở chế độ `--no-schema` nên gặp 2 vấn đề lớn:
     - **Tốc độ & Nghẽn API:** File `7.json` mất tới `1756.2 giây` (~29 phút cho 1 kịch bản) do Gemini Direct liên tục bị lỗi 503/429 khiến quá trình sinh dữ liệu của Tỉnh bị dừng lại ở kịch bản số 13.
     - **Sai kiểu dữ liệu JSON khi tắt Schema (`--no-schema`):** Ở 7/13 kịch bản (`5, 7, 8, 9, 12, 13`), model `gemini-3.5-flash` trả về `"estimated_cost": "200000 VND"` (kiểu `string` có chữ `"VND"` hoặc dấu chấm phân cách hàng nghìn `"60.000 VND"`) thay vì số nguyên `200000`, làm `common.validate` (dòng 243, 265) bắt lỗi hàng loạt dù nội dung lịch trình hợp lý.
2. **Tất cả 13 bản nháp đều đang ở trạng thái `PENDING` (`reviewer: null`):**
   - Chưa được chạy qua `review.py` để chuyển sang `APPROVED`.
3. **Thiếu các file kết quả sau khi train trên nhánh `member/tinh`:**
   - Trong commit `9ef4f4f`, Tỉnh chỉ `git add` thư mục `data/drafts/train/` (13 file), **chưa commit** `train_data.jsonl`, `test_data.jsonl`, `predictions_finetuned.jsonl`, `predictions_base.jsonl`, `predictions_gemini.jsonl` hay `eval_results.json`, và chưa đính kèm link/file LoRA adapter hay GGUF từ Colab.
4. **Nhánh `member/tinh` chưa có commit `841d6a0` (tích hợp OpenRouter) từ nhánh `member/tung`:**
   - Trên `member/tinh`, file `gemini.py` và `AiModelClient.java` vẫn là bản cũ chỉ gọi Gemini Direct (chưa đọc `OPEN_ROUTER_KEY`).

---

## 5. Đề Xuất Hướng Thực Hiện

1. **Bước 1 – Tạo tài liệu hướng dẫn kiểm thử chuẩn (`huong-dan-test-fine-tuning.md`) cho Tùng (Giai đoạn 2):**
   - Cung cấp các lệnh kiểm thử tự động để Tùng chạy nghiệm thu trực tiếp trên nhánh `member/tinh`:
     - Lệnh thống kê và xuất báo cáo lỗi chi tiết cho toàn bộ các file trong `data/drafts/train/`.
     - Lệnh kiểm tra kết quả xuất `export_train.py`.
     - Lệnh chấm điểm Benchmark bằng `evaluate.py` trên các file `predictions_*.jsonl` (khi Tỉnh gửi file từ Colab hoặc khi chạy với bộ predictions chuẩn).
     - Lệnh kiểm thử inference qua `service.py` / `AiModelClientTest`.
2. **Bước 2 – Hỗ trợ xử lý nhanh dữ liệu train (nếu bạn muốn làm luôn sau khi duyệt hướng dẫn):**
   - Có thể tự động ép kiểu các chuỗi `"200000 VND"` / `"60.000 VND"` trong các file nháp của Tỉnh về số nguyên `int` để cứu ngay 6 bản nháp bị lỗi định dạng số, và cherry-pick commit OpenRouter (`841d6a0`) sang để sinh tiếp đủ số mẫu một cách nhanh chóng.

---

## Câu Hỏi Cần Xác Nhận Trước Khi Sang Giai Đoạn 2

Vui lòng xác nhận giúp tôi các điểm sau để tôi xuất file `huong-dan-test-fine-tuning.md` ở Giai đoạn 2 sát nhất với nhu cầu test của bạn:

1. **Phạm vi kiểm thử kết quả của Tỉnh:**
   - Tỉnh có gửi riêng cho bạn file kết quả dự đoán từ Colab (`predictions_finetuned.jsonl`, `predictions_base.jsonl` hoặc link Google Drive chứa adapter/GGUF) ở ngoài Git không, hay Tỉnh mới chỉ giao những gì đã commit trên nhánh `member/tinh` (13 file trong `data/drafts/train/`)? *(Cần câu trả lời để viết đúng đường dẫn file đầu vào cho Bước 5 & Bước 6 trong hướng dẫn test).*
2. **Xử lý 8/13 file nháp bị lỗi trong `data/drafts/train/` của Tỉnh:**
   - Trong `huong-dan-test-fine-tuning.md`, bạn muốn tôi đưa vào lệnh kiểm tra để **bắt lỗi và lập biên bản báo cáo cho Tỉnh sửa**, hay kèm luôn **lệnh tự động chuẩn hóa kiểu số nguyên `estimated_cost` và sinh bù cho đủ mẫu**? *(Cần câu trả lời để xác định rõ vai trò Tester nghiệm thu hay Developer sửa lỗi trong Bước 2).*
3. **Mang cấu hình OpenRouter (`commit 841d6a0`) sang nhánh `member/tinh`:**
   - Bạn có muốn trong hướng dẫn bao gồm bước dùng `OPEN_ROUTER_KEY` khi test pipeline sinh mẫu/baseline trên nhánh `member/tinh` không? *(Cần câu trả lời để đồng bộ cách gọi API trong hướng dẫn test).*
