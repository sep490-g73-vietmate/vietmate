# Fine-tune mô hình xếp lịch trình (RAG + QLoRA)

Làm theo "Kế hoạch huấn luyện & tích hợp AI xây dựng lịch trình du lịch" (3 tuần). Thư mục này chứa phần
**dữ liệu, huấn luyện và đánh giá**. Phần tích hợp vào backend (module `ai`, tuần 3) là việc của Tùng.

Python 3.9+, chỉ dùng thư viện chuẩn (cần lệnh `mysql` cho `index_places.py`). Phần huấn luyện chạy trên Google Colab (GPU T4).

## Các bước (theo danh sách việc đã chốt)

| # | Việc | Lệnh / file | Kết quả |
|---|---|---|---|
| 1 | Chốt JSON đầu ra: ngày, buổi, place_id, giờ, chi phí, lý do | `itinerary_schema.json` | Dùng làm structured output cho Gemini, `format` cho Ollama, và bộ kiểm tra |
| 2 | Kho địa điểm: thu thập, tạo vector, nạp Qdrant | `database/places/` + `python3 index_places.py` | Collection `vietmate_places`, 768 chiều, giãn nhịp theo hạn mức miễn phí, chạy tiếp được |
| 3 | Hàm tìm ~20 địa điểm cho một yêu cầu | `retrieval.py` (`Retriever.candidates`) | 14 điểm tham quan gần nghĩa nhất + 6 nhà hàng trong tỉnh; Qdrant lỗi thì dùng từ khóa |
| 4 | Baseline: Gemini + prompt + JSON schema, đo kết quả | `python3 baseline_gemini.py` rồi `python3 evaluate.py data/predictions_gemini.jsonl` | Điểm theo checklist mục 4 trên 40 kịch bản test |
| 5 | Fine-tune QLoRA trên Colab, so với baseline | `make_scenarios.py` → `generate_drafts.py` → `review.py` → `export_train.py` → `finetune_qlora.ipynb` → `evaluate.py` | Không tốt hơn baseline thì giữ Gemini |
| 6 | Đóng gói AI thành service HTTP | `python3 service.py` | `POST /itineraries`, `POST /places/search`, `GET /health` (xem dưới) |

### Quy tắc chọn baseline hay fine-tune
So trên cùng 40 kịch bản test bằng `evaluate.py`. Chỉ đổi sang mô hình fine-tune khi tỉ lệ "0 lỗi" cao hơn Gemini,
tỉ lệ "bịa" bằng 0, và thời gian p90 vẫn trong mục tiêu. Nếu không, service giữ `--engine gemini`.

## Service HTTP (`service.py`)

```bash
python3 service.py --port 8090                 # Gemini (mặc định)
python3 service.py --port 8090 --engine ollama # mô hình fine-tune đã xuất GGUF, chạy bằng Ollama
```

| Endpoint | Body | Trả về |
|---|---|---|
| `GET /health` | – | `{"status": "UP", "engine", "model"}` |
| `POST /places/search` | `{"province": "Huế", "query": "lịch sử, chùa", "limit": 20}` | `{"retrieval": "qdrant"/"keyword", "places": [...]}` |
| `POST /itineraries` | `{"request": "Đi Huế 2 ngày, thích lịch sử", "province": "Huế", "days": 2, "budget_vnd": 3000000, "pace": "NORMAL", "adults": 2, "children": 0}` | 200: lịch đạt mọi kiểm tra · 422: lịch + `errors` còn lại · 400: yêu cầu sai · 502: mô hình không phản hồi |

Kết quả `/itineraries`: `itinerary` (đúng `itinerary_schema.json`, mỗi hoạt động có thêm `address`, `place_type`),
`errors`, `repaired` (đã qua 1 vòng tự sửa), `candidates` (20 địa điểm đã đưa cho AI), `timing`.
Đặt `AI_SERVICE_KEY` trong `.env` thì mọi POST phải có header `X-Service-Key`.

Backend (module `ai`, Tùng) chỉ cần gọi HTTP, ví dụ với `RestClient`:

```java
Map<String, Object> res = RestClient.create("http://localhost:8090").post().uri("/itineraries")
        .header("X-Service-Key", serviceKey)
        .body(Map.of("request", text, "province", "Huế", "days", 2, "budget_vnd", 3_000_000))
        .retrieve().onStatus(s -> s.value() == 422, (rq, rs) -> {}).body(new ParameterizedTypeReference<>() {});
```

## Tọa độ, giờ mở cửa, giá (Google Places + giá vé nhóm tự kiểm tra)

Google Places API **không có giá vé tham quan**. API chỉ có tọa độ, giờ mở cửa, đánh giá, trạng thái hoạt động,
và mức giá / khoảng giá (chủ yếu cho nhà hàng). AI cũng không được tự bịa giá, vì vậy:

```bash
# 1. Google Places: cần GOOGLE_MAPS_API_KEY trong .env (bật "Places API (New)" và thanh toán)
python3 enrich_places.py --sights-only --limit 50   # chạy thử 50 điểm trước, xem data/places_enrichment.json
python3 enrich_places.py --sights-only              # khoảng 1.100 điểm tham quan; bỏ --sights-only để lấy cả nhà hàng
# 2. Giá vé: điền ticket_prices.csv (đã có sẵn 1.090 điểm tham quan, cột giá để trống)
# 3. Ghép vào places_import.json và sinh SQL cập nhật bảng places
python3 apply_place_data.py
mysql -u root -p vietmate < data/place_updates.sql
```

- **Khớp tên**
  - Kết quả Google chỉ được dùng khi tên khớp đủ, `score >= 0.75`.
  - Tên khác hẳn (vd. "Đại Nội Huế" và "Hoàng thành Huế") bị bỏ qua. Xem lại các dòng có `score` thấp trong `data/places_enrichment.json`.
- **`ticket_prices.csv`**
  - Mỗi dòng ghi giá vé người lớn, 0 nếu miễn phí.
  - Chỉ lấy giá từ nguồn chính thức (trang của điểm đến, sở du lịch…).
  - Bắt buộc ghi `source_url` và `checked_on`.
  - Giá chưa biết thì để trống.
- **Prompt**
  - Mỗi địa điểm ứng viên có thêm `ticket_price_vnd`, `price_range` / `price_level`, `lat` / `lng`, `rating` (nếu có).
  - Gặp `ticket_price_vnd` thì AI phải dùng đúng giá đó nhân số người. Không có giá thì AI ghi "(ước tính)" trong `reason`.
- **Bộ kiểm tra thêm 2 điều kiện**
  - Chi phí không thấp hơn giá vé × số người lớn.
  - Hai hoạt động liền nhau không cách nhau quá 25 km (đường chim bay).
- **Chi phí API**
  - Mỗi địa điểm tốn 1 lần Text Search, loại có trường giờ mở cửa và giá, thuộc nhóm giá cao hơn.
  - Xem bảng giá Google Maps Platform trước khi chạy hết 3.715 điểm.
  - Nên chạy `--sights-only` trước.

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

## Tình trạng (07/11/2026)

- Xong code cả 6 việc:
  - JSON đầu ra;
  - nạp Qdrant;
  - hàm tìm 20 địa điểm;
  - baseline;
  - pipeline fine-tune và notebook;
  - service HTTP.
- Đã chạy thử:
  - 240 kịch bản (200 train / 40 test).
  - Bộ kiểm tra: lịch đúng cho 0 lỗi, lịch sai bắt được địa điểm bịa, sai buổi, sai tổng tiền.
  - Service: `/health`, 401 khi thiếu khóa, 400 khi dữ liệu sai, `/places/search` qua Qdrant.
  - `/itineraries` (Huế 2 ngày) trả 200, lịch đạt mọi kiểm tra.
- Qdrant `vietmate_places`:
  - đã nạp 990 / 3.724 địa điểm (điểm tham quan trước), rồi dừng vì hết hạn mức embedding miễn phí trong ngày;
  - chạy lại `python3 index_places.py` vào hôm sau để nạp tiếp;
  - trong lúc chưa đủ, hàm tìm tự bù nhà hàng từ dữ liệu gốc.
- Baseline Gemini chưa có số liệu: `gemini-flash-latest` đang quá tải (503, treo quá 180 giây). Chạy lại `python3 baseline_gemini.py`; script chạy tiếp từ chỗ dừng.
- Chưa có mẫu train: cần chạy `generate_drafts.py`, rồi cả nhóm duyệt.
