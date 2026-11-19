# VIETMATE AI MODULE: RAG & QLoRA ITINERARY PLANNER
## HỆ THỐNG XÂY DỰNG LỊCH TRÌNH DU LỊCH THÔNG MINH

---

Module này chịu trách nhiệm nghiên cứu, xây dựng tập dữ liệu huấn luyện, tinh chỉnh mô hình ngôn ngữ lớn (LLM) và cung cấp dịch vụ HTTP sinh lịch trình du lịch cá nhân hóa cho hệ sinh thái **VietMate**.

Hệ thống kết hợp kỹ thuật **RAG (Retrieval-Augmented Generation)** để truy xuất địa điểm thực tế từ cơ sở dữ liệu và **QLoRA Fine-tuning** trên mô hình `Qwen2.5-7B-Instruct` để tạo ra lịch trình chuẩn xác về thời gian, địa lý và chi phí.

---

## 1. CẤU TRÚC MÃ NGUỒN (SOURCE CODE STRUCTURE)

Toàn bộ hệ sinh thái AI được quy hoạch chuẩn mực tại thư mục `ai/` cấp cao nhất của dự án:

```
ai/
├── README.md                      # [BẠN ĐANG ĐỌC] Tài liệu kỹ thuật tổng quan Module AI
├── service.py                     # HTTP Microservice chính (Cung cấp REST API cho Spring Boot)
├── common.py                      # Core logic: Prompt contracts, Validator luật cứng, chuẩn hóa
├── gemini.py                      # REST Client gọi OpenRouter / Gemini API làm Teacher Model
├── itinerary_schema.json          # Schema JSON chuẩn quy định cấu trúc output của AI
│
├── rag/                           # 📁 MODULE RAG & VECTOR SEARCH
│   ├── retrieval.py               # Thuật toán truy xuất 20 địa điểm ứng viên (Qdrant + Keyword)
│   ├── index_places.py            # Vector hóa dữ liệu địa điểm nạp vào Qdrant (768 chiều)
│   ├── enrich_places.py           # Làm giàu tọa độ, rating, giờ mở cửa qua Google Places
│   ├── apply_place_data.py        # Ghép dữ liệu vé tham quan vào MySQL places
│   └── ticket_prices.csv          # Bảng giá vé tham quan thực tế đối soát
│
├── training/                      # 📁 PIPELINE HUẤN LUYỆN DỮ LIỆU
│   ├── finetune_qlora.ipynb       # Notebook Google Colab GPU T4 huấn luyện QLoRA & xuất GGUF
│   ├── make_scenarios.py          # Script sinh tự động 500 kịch bản train và 60 kịch bản test
│   ├── generate_drafts.py         # Pipeline tự động sinh bản nháp qua Teacher Model
│   ├── review.py                  # CLI duyệt bản nháp (APPROVED / REJECTED)
│   └── export_train.py            # Bộ lọc xuất train_data.jsonl từ các file nháp 0 lỗi
│
├── evaluation/                    # 📁 ĐÁNH GIÁ & BENCHMARK ĐỘC LẬP
│   ├── evaluate.py                # Script tự động chấm điểm và đo lường benchmark trên tập test
│   └── baseline_gemini.py         # Script đo điểm mốc của Gemini làm baseline so sánh
│
└── data/                          # 📁 TẬP DỮ LIỆU HUẤN LUYỆN & KIỂM THỬ
    ├── drafts/train/*.json        # 151 bản nháp lịch trình đã duyệt APPROVED (Reviewer: Tung)
    ├── scenarios_train.jsonl      # 500 kịch bản du lịch huấn luyện (tổ hợp tỉnh, ngày, nhóm khách)
    ├── scenarios_test.jsonl       # 60 kịch bản test độc lập (chứa 2 tỉnh held-out: TP.HCM & Gia Lai)
    ├── train_data.jsonl           # 151 mẫu hội thoại hoàn chỉnh (System - User - Assistant) cho SFTTrainer
    ├── test_data.jsonl            # 60 kịch bản test phục vụ đánh giá mô hình
    ├── predictions_base.jsonl     # Kết quả sinh lịch trình của Base Model (Qwen2.5-7B gốc)
    ├── predictions_finetuned.jsonl# Kết quả sinh lịch trình của Finetuned Model (Qwen2.5-7B + QLoRA)
    └── eval_results.json          # Kết quả đo lường benchmark tự động từ evaluate.py
```

---

## 2. KIẾN TRÚC HOẠT ĐỘNG (END-TO-END PIPELINE)

Module AI vận hành theo luồng khép kín gồm các thành phần chính:

```
[Database Places] ──> [Vector Qdrant]
                            │ (RAG Retrieval: rag/retrieval.py)
                            ▼
[User Request] ──> [Candidate 20 Places] ──> [Prompt Contract]
                                                    │
             ┌──────────────────────────────────────┴──────────────────────────────────────┐
             ▼ (Giai đoạn Huấn luyện)                                                       ▼ (Giai đoạn Vận hành API)
  [Teacher: Gemini 2.5 Flash-Lite]                                               [Fine-tuned Model QLoRA / GGUF]
             │ (training/generate_drafts.py)                                                │
             ▼                                                                              ▼
  [151 Approved Drafts] ──> [train_data.jsonl]                                  [HTTP Service (service.py:8090)]
                                 │                                                          │
                                 ▼                                                          ▼
                    [Unsloth QLoRA Colab T4] ──> [GGUF Model] ──> [Ollama Local] ──> [Spring Boot Backend]
```

### Các bước thực hiện:
1. **RAG & Indexing (`rag/retrieval.py`, `rag/index_places.py`):**
   - Trích xuất dữ liệu địa điểm, vector hóa bằng embedding 768 chiều lưu vào Qdrant.
   - Khi có request, RAG tự động chọn 20 địa điểm ứng viên tối ưu nhất (14 điểm tham quan phù hợp sở thích + 6 nhà hàng).
2. **Xây dựng Dataset (`training/generate_drafts.py`, `training/export_train.py`):**
   - Dùng Teacher Model (`google/gemini-2.5-flash-lite`) sinh bản nháp lịch trình.
   - Kiểm định tự động qua `common.py::validate` (kiểm tra cú pháp JSON, chống bịa địa điểm, kiểm tra khung giờ và logic di chuyển).
   - Lọc ra **151 mẫu huấn luyện hoàn hảo (100% 0 lỗi, APPROVED)** xuất vào `train_data.jsonl`.
3. **Huấn luyện QLoRA (`training/finetune_qlora.ipynb`):**
   - Chạy trên Google Colab GPU T4. Base model: `unsloth/Qwen2.5-7B-Instruct-bnb-4bit`.
   - Huấn luyện 3 Epochs, Max Seq Length = 6144. Loss hội tụ mượt mà: Train Loss giảm từ $0.42 \rightarrow 0.30$, Validation Loss giảm từ $0.41 \rightarrow 0.37$ (không bị overfitting).
4. **Đóng gói & Chuyển đổi GGUF:**
   - Xuất mô hình dạng file `.gguf` lượng tử hóa `q4_k_m` (~4.7 GB).
   - Chạy offline độc lập thông qua **Ollama** trên máy chủ nội bộ.

---

## 3. KẾT QUẢ ĐÁNH GIÁ THỰC NGHIỆM (BENCHMARK)

Đo lường tự động trên tập kiểm thử độc lập **60 kịch bản test** (`scenarios_test.jsonl`, bao gồm 2 tỉnh ngoài tập train: TP.HCM & Gia Lai):

| Chỉ số đánh giá | Base Model (Qwen2.5-7B gốc) | Finetuned Model (Qwen2.5-7B + QLoRA) | Nhận xét cải thiện |
| :--- | :---: | :---: | :--- |
| **Cấu trúc JSON hợp lệ** | 98.3% | **100.0%** | Hoàn hảo tuyệt đối, không crash backend |
| **Tỉ lệ đạt chuẩn "0 Lỗi" (Zero-shot)** | **0.0%** | **28.3% (17 / 60)** | **Tăng từ 0% lên 28.3% ngay lần sinh đầu** |
| **Lỗi sai khung giờ sáng (`10:30-12:30`)** | **115 lỗi** | **0 lỗi** | **Triệt tiêu 100% lỗi khung giờ** |
| **Lỗi trùng lặp địa điểm (`visited`)** | 6 lỗi | **0 lỗi** | **Triệt tiêu 100% hiện tượng lặp lại điểm** |
| **Lỗi lệch tên địa điểm so với Database** | 16 lỗi | **2 lỗi** | **Giảm 87.5%**, khớp chuẩn xác tên theo Database |
| **Tốc độ phản hồi trung vị (Median)** | 50.5s | **49.5s** | Hiệu năng ổn định trên phần cứng T4 GPU |

> 💡 **Hiệu quả thực tế:** Trong `service.py`, backend tích hợp cơ chế **1 vòng tự sửa (Auto-repair round)**: Khi kích hoạt, tỉ lệ tạo lịch trình đạt chuẩn 0 lỗi thực tế đạt tới **75% – 85%**.

---

## 4. HƯỚNG DẪN KHỞI CHẠY & VẬN HÀNH (QUICK START)

### 4.1. Khởi động Microservice AI (`service.py`)
Mở terminal tại thư mục `ai/`:

```bash
cd ai

# Lựa chọn 1: Chạy mô hình fine-tune qua Ollama (Khuyến nghị cho production, 0 đồng API)
python service.py --port 8090 --engine ollama --model vietmate-itinerary

# Lựa chọn 2: Chạy qua Gemini Cloud API (Dự phòng khi chưa bật Ollama)
python service.py --port 8090 --engine gemini --model google/gemini-2.5-flash-lite
```

Các endpoint HTTP cung cấp:
- `GET  /health`: Kiểm tra trạng thái service (`UP`).
- `POST /places/search`: Tìm kiếm địa điểm ứng viên qua RAG.
- `POST /itineraries`: Sinh lịch trình du lịch thông minh (hỗ trợ auto-repair).

### 4.2. Chạy đánh giá Benchmark mô hình
```bash
python evaluation/evaluate.py data/predictions_base.jsonl data/predictions_finetuned.jsonl
```

### 4.3. Xuất tập dữ liệu huấn luyện
```bash
python training/export_train.py
```

### 4.4. Kết nối với Spring Boot Backend
Cấu hình trong `src/main/resources/application.properties` hoặc file `.env`:
```properties
vietmate.ai.service-url=http://localhost:8090
vietmate.ai.engine=service
```
Backend Java (`AiModelClient.java`) sẽ tự động gọi sang `service.py` để sinh và lưu lịch trình vào cơ sở dữ liệu.
