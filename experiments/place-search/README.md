# Thử nghiệm 3.1 – Embedding + Qdrant cho tìm địa điểm (Week 8)

Mục tiêu: chọn model embedding và cách truy vấn Qdrant để dựng danh sách địa điểm ứng viên
(GBR-04: AI chỉ được dùng địa điểm `source = PLACE_DB` tìm trong Qdrant và địa điểm từ Places API).

## Dữ liệu

- 1.090 địa điểm từ csdl.vietnamtourism.gov.vn: 1.064 điểm đến (`/dest`) + 26 khu du lịch (`/area`)
  (dữ liệu trong `database/places/`). Nhà hàng không đưa vào thử nghiệm này.
- Văn bản embed cho mỗi địa điểm: `tên. loại hình. tỉnh. mô tả (1.000 ký tự đầu)`.
- Payload trong Qdrant: `google_place_id`, `name`, `province`, `place_type` (để lọc).
- Qdrant chạy chế độ embedded (`QdrantClient(path=...)`), cùng cấu trúc collection như khi chạy server.

## Bộ câu hỏi đánh giá (`queries.json`)

1. **Named – 24 câu**: mô tả một địa điểm nổi tiếng mà không nêu tên
   (vd. "hồ nước giữa trung tâm Hà Nội có tháp Rùa" → Hồ Hoàn Kiếm). Đo Hit@1/5/10 và MRR@10.
2. **Category – 102 cặp (tỉnh, loại hình)** có từ 3 địa điểm trở lên
   (vd. "bãi biển đẹp để tắm biển" + Khánh Hòa). Đo Recall@10 theo 2 cách:
   - ghi tỉnh vào câu hỏi ("… ở Khánh Hòa"), không lọc;
   - lọc `province` bằng filter của Qdrant, câu hỏi không có tỉnh.
   Mốc so sánh: chọn ngẫu nhiên 10 địa điểm trong tỉnh.

## Kết quả

| Model | Chiều | Named Hit@1 | Named Hit@10 | Named MRR@10 | Category – tỉnh trong câu | Category – lọc tỉnh | Encode 1.090 địa điểm | 1 truy vấn |
|---|---|---|---|---|---|---|---|---|
| paraphrase-multilingual-MiniLM-L12-v2 | 384 | 0,08 | 0,25 | 0,11 | 0,11 | 0,74 | 6 s | 15 ms |
| **intfloat/multilingual-e5-base** | 768 | 0,33 | 0,63 | 0,43 | **0,67** | **0,82** | 20 s | 20 ms |
| BAAI/bge-m3 | 1024 | 0,33 | **0,75** | **0,49** | 0,63 | 0,67 | 57 s | 25 ms |
| *Ngẫu nhiên trong tỉnh* | | | | | | *0,38* | | |

(CPU MacBook, chưa dùng GPU. Chi tiết và các câu bị trượt trong `results.json`.)

## Nhận xét

1. **MiniLM không dùng được**: gần như không hiểu tiếng Việt có dấu (Named Hit@10 = 0,25, tìm theo tỉnh
   trong câu chỉ 0,11).
2. **Luôn lọc tỉnh bằng payload filter của Qdrant**, không dựa vào việc ghi tỉnh vào câu hỏi: kết quả
   tốt hơn ở cả 3 model và khớp với GBR-04 (danh sách ứng viên dựng theo điểm đến của chuyến đi).
3. **e5-base** tốt nhất cho bài toán chính (gợi ý theo nhu cầu trong một tỉnh: 0,82, gấp hơn 2 lần ngẫu
   nhiên), nhỏ hơn bge-m3 gần 3 lần, encode nhanh gấp 3 lần. Cần thêm tiền tố `query: ` / `passage: `.
4. **bge-m3** nhỉnh hơn khi tìm một địa điểm cụ thể theo mô tả, nhưng kém hơn khi lọc theo tỉnh và nặng
   (~2,3 GB, load 3 phút trên CPU).
5. Các câu trượt phần lớn là địa điểm nổi tiếng mà mô tả trên trang nguồn ngắn hoặc nói về chuyện khác
   (vd. Phố cổ Hội An, Mỹ Sơn, Địa đạo Củ Chi), hoặc kết quả top 3 vẫn hợp lý (hỏi "chợ nổi ở Cần Thơ"
   ra Chợ nổi Phụng Hiệp). Người dùng gõ đúng tên thì nên tìm theo tên (SQL `LIKE` /
   `PlaceRepository.search`) trước, embedding dùng cho câu hỏi theo nhu cầu.

## Đề xuất

- Model: **intfloat/multilingual-e5-base** (768 chiều, cosine).
- Collection Qdrant `places`: vector 768, payload `google_place_id`, `province`, `place_type`; tạo
  payload index cho `province` và `place_type`; lưu point id vào `places.vector_id`.
- Truy vấn: filter `province = điểm đến của chuyến` (+ `place_type` nếu người dùng chọn), lấy top 10–20
  làm danh sách ứng viên, sau đó mới đưa cho AI (GBR-04).
- Chạy model: Java không chạy trực tiếp được sentence-transformers. Hai hướng cần chốt với Tùng:
  (a) một service Python nhỏ (FastAPI) trả vector, hoặc (b) xuất ONNX và chạy trong Java bằng
  ONNX Runtime / DJL. Việc encode chỉ chạy khi nhập dữ liệu và mỗi truy vấn, ~20 ms/câu trên CPU.

## Hạn chế

- Bộ đánh giá nhỏ (24 câu named, 102 cặp category), nhãn category lấy từ phân loại của trang nguồn nên
  có nhiễu (74 điểm không có loại hình → `ATTRACTION`).
- Một số câu hỏi named dùng tên tỉnh cũ (Quảng Bình, Hà Giang, Bà Rịa – Vũng Tàu), trong khi trường
  `province` đã chuẩn hóa theo 34 tỉnh mới (2025).
- Chưa thử hybrid (BM25 + vector) và chưa thử fine-tune; nên làm ở bước tiếp theo nếu cần tăng Named.

## Chạy lại

```bash
python3 -m venv .venv && .venv/bin/pip install sentence-transformers qdrant-client
.venv/bin/python embed_eval.py ../../database/places/places_import.json --models intfloat/multilingual-e5-base
```
