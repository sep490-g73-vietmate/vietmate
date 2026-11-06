# Fine-tune mô hình xếp lịch trình (RAG + QLoRA)

Làm theo "Kế hoạch huấn luyện & tích hợp AI xây dựng lịch trình du lịch" (3 tuần). Thư mục này chứa phần
**dữ liệu, huấn luyện và đánh giá**. Phần tích hợp vào backend (module `ai`, tuần 3) là việc của Tùng.

Python 3.9+, chỉ dùng thư viện chuẩn. Phần huấn luyện chạy trên Google Colab (GPU T4).

## Các bước

| # | Bước (theo kế hoạch) | Lệnh | Kết quả |
|---|---|---|---|
| 0 | Ngày 1 – 2: chốt JSON đầu ra | – | `itinerary_schema.json` |
| 1 | Kịch bản và 20 địa điểm ứng viên | `python3 make_scenarios.py` | `data/scenarios_train.jsonl` (200), `data/scenarios_test.jsonl` (40) |
| 2 | Ngày 8 – 10: Gemini viết lịch mẫu | `python3 generate_drafts.py --limit 20` | `data/drafts/train/<id>.json` |
| 3 | Thành viên duyệt, sửa mẫu | `python3 review.py --reviewer Tinh --ids 1-50` | trạng thái APPROVED / REJECTED trong từng draft |
| 4 | Xuất file huấn luyện | `python3 export_train.py` | `data/train_data.jsonl`, `data/test_data.jsonl` |
| 5 | Ngày 11 – 12: QLoRA trên Colab | mở `finetune_qlora.ipynb` trên Colab | adapter LoRA trên Google Drive, file predictions |
| 6 | Ngày 13 – 14: đánh giá trên kịch bản chưa train | `python3 evaluate.py data/predictions_base.jsonl data/predictions_finetuned.jsonl` | bảng điểm, `data/eval_results.json` |

Để Gemini viết cả bộ test làm mốc so sánh: `python3 generate_drafts.py --split test`.

## Thiết kế

- **Kịch bản** (`make_scenarios.py`)
  - Mỗi kịch bản ghép từ các lựa chọn: tỉnh, 1 – 5 ngày, nhóm khách (một người, cặp đôi, nhóm bạn, gia đình có trẻ nhỏ, người lớn tuổi), 1 – 3 sở thích, nhịp đi (thong thả / vừa / dày), ngân sách (thấp / vừa / cao).
  - Câu yêu cầu được viết theo 4 mẫu câu khác nhau.
  - Bộ test có 2 tỉnh không xuất hiện trong bộ train (Hồ Chí Minh, Gia Lai). Nhờ vậy biết được mô hình đã học cách xếp lịch hay chỉ nhớ địa điểm.
- **Địa điểm ứng viên**
  - Lấy từ `database/places/places_import.json`: 20 địa điểm cùng tỉnh, gồm khoảng 14 điểm tham quan xếp theo mức khớp sở thích và 6 nhà hàng cho bữa ăn.
  - Thứ tự 20 địa điểm được xáo trộn, để mô hình không học kiểu "chọn các điểm đứng đầu danh sách".
  - Trong app, bước này do Qdrant + embedding đảm nhận (module `ai`). Cấu trúc ứng viên đưa vào prompt phải giữ đúng như `candidate_view()`.
- **Bộ kiểm tra** (`common.validate`), dùng chung cho sinh mẫu, duyệt và đánh giá. Nó kiểm tra:
  - JSON đúng cấu trúc, đủ số ngày;
  - địa điểm phải nằm trong danh sách ứng viên và đúng tên, tức là không bịa;
  - giờ nằm trong đúng buổi và không chồng nhau;
  - giờ mở cửa, nếu dữ liệu có;
  - chợ đêm / phố đi bộ chỉ xếp buổi tối;
  - mỗi ngày có bữa ăn;
  - mật độ hoạt động hợp với nhịp đi;
  - không lặp điểm tham quan;
  - tổng chi phí khớp với cộng từng mục và không vượt ngân sách.
- **Mẫu huấn luyện**
  - Mỗi mẫu là một hội thoại `system` + `user` (yêu cầu kèm ứng viên) + `assistant` (JSON lịch trình), đúng định dạng của TRL / Unsloth.
  - Loss chỉ tính trên phần trả lời.
- **Mô hình gốc**
  - Mặc định là Qwen2.5-7B-Instruct bản 4-bit: viết tiếng Việt và JSON tốt, chạy vừa GPU T4 của Colab.
  - Hết bộ nhớ GPU thì đổi sang bản 3B (sửa biến `BASE_MODEL` trong notebook).
  - Gemini không fine-tune bằng QLoRA được vì không có trọng số mở, nên Gemini chỉ đóng vai "thầy" viết mẫu.

## Prompt contract (backend phải dựng đúng như vậy)

`SYSTEM_PROMPT` và `user_prompt()` trong `common.py`. Mô hình đã fine-tune chỉ quen với đúng văn bản này.
Nếu backend dựng prompt khác đi thì kết quả sẽ kém hơn lúc đánh giá.

## Còn thiếu so với kế hoạch (cần nhóm quyết)

1. **Tọa độ, chi phí, giờ mở cửa**
   - Dữ liệu từ csdl.vietnamtourism.gov.vn không có tọa độ và giá vé.
   - Chỉ 137 / 3.715 địa điểm có giờ mở cửa, chủ yếu là nhà hàng.
   - Vì vậy hiện chưa kiểm tra được "các điểm cùng buổi nằm gần nhau" (tạm dựa vào địa chỉ). Chi phí cũng chỉ là ước tính của mô hình.
   - Cần lấy thêm bằng Google Places API (tọa độ, giờ mở cửa, mức giá) rồi bổ sung kiểm tra khoảng cách vào `validate()`.
2. **Hạn mức Gemini miễn phí**
   - Khóa miễn phí chỉ cho vài yêu cầu mỗi phút và có giới hạn theo ngày. Mỗi mẫu tốn 1 – 2 lần gọi.
   - `generate_drafts.py` tự giãn nhịp gọi (`--rpm 8`), tự chờ khi gặp 429/503, và chạy tiếp từ chỗ dừng vào hôm sau.
   - Tạo 200 mẫu có thể mất vài ngày nếu không bật thanh toán.
3. **Chạy mô hình trong app**
   - Colab không phải server. Sau khi train cần chọn cách phục vụ mô hình: xuất GGUF chạy bằng Ollama trên máy chủ (ô cuối notebook), hoặc dùng dịch vụ inference.
   - Mục tiêu 6 – 8 giây cho mỗi lịch trình cần đo trên máy thật. Mô hình 7B sinh khoảng 1.500 token cho lịch 3 ngày nên khó đạt nếu không có GPU.

## Tình trạng (06/11/2026)

- Xong:
  - JSON đầu ra;
  - 240 kịch bản (200 train / 40 test);
  - các script sinh mẫu, duyệt, xuất dữ liệu, đánh giá;
  - notebook Colab.
- Bộ kiểm tra và bước xuất / đánh giá đã thử bằng lịch trình giả lập: lịch đúng cho 0 lỗi; lịch sai bắt được địa điểm bịa, sai buổi, sai tổng tiền.
- Chưa có mẫu Gemini nào. Khi chạy thử, API sinh văn bản của Gemini trả 503 (quá tải), 404 rỗng hoặc treo, trong khi embedding vẫn chạy bình thường. Cần chạy lại bước 2.
