# Unit test – Tỉnh (Week 11-12): 7 hàm core, mỗi sheet 1 hàm

Theo góp ý W11-2.4 (mỗi sheet test một hàm): rút gọn về 7 hàm nghiệp vụ core nhất của các module Tỉnh giữ
(đối tác – quảng cáo, checklist đồ mang theo, % phù hợp, JOB-03), mỗi hàm là một sheet riêng, không trộn hàm.

Chạy:
```
./mvnw test -Dtest="MatchScoreServiceImplTest#gbr21Example+perfect+budgetLinear+allOrNothing+leftOut+tripRangeWhenCriteriaHaveNoBudget+criteriaBudgetWins+noRangeAtAll,ChecklistServiceImplTest#claimFreeItem+claimTakenItem+ownerNamesAMember+assignRefused+assignTakenItem,PartnerProfileServiceImplTest#register+registerTwice+prices+pricesPartnerOnly,PartnerBillingServiceImplTest#submit+overdue+notPayable+duplicates+raceOnBankCode,TripReminderJobTest#due+notDueAndNoDuplicates+emailFailureStillCounts+oneBatchFails+job"
```
Ngày chạy: 23/11/2026 · JUnit 5 + Mockito + AssertJ · Kết quả: **27/27 Pass**

## Tổng hợp (mỗi dòng = 1 sheet = 1 hàm)

| Sheet | WBS | Hàm (lớp) | Số test | Pass | Fail |
|---|---|---|---|---|---|
| 1 | 3.4 | `score` (`discovery.service.impl.MatchScoreServiceImpl`) | 8 | 8 | 0 |
| 2 | 3.6 | `claim` (`groupplan.service.impl.ChecklistServiceImpl`) | 2 | 2 | 0 |
| 3 | 3.6 | `assign` (`groupplan.service.impl.ChecklistServiceImpl`) | 3 | 3 | 0 |
| 4 | 4.1 | `register` (`advertising.service.impl.PartnerProfileServiceImpl`) | 2 | 2 | 0 |
| 5 | 4.1 | `prices` (`advertising.service.impl.PartnerProfileServiceImpl`) | 2 | 2 | 0 |
| 6 | 4.4 | `submitPayment` (`advertising.service.impl.PartnerBillingServiceImpl`) | 5 | 5 | 0 |
| 7 | 4.7 | `remindUpcomingTrips` + `TripReminderJob.run` (`notification.service.impl.TripReminderServiceImpl`) | 5 | 5 | 0 |
| | | **Tổng** | **27** | **27** | **0** |

## Sheet 1 – `score` (BR-21, % phù hợp)

| # | Hàm test | Mục đích / đầu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|
| 1 | `gbr21Example` | Ngân sách 3.5M cho khoảng 2-3M, cùng phong cách, 1/2 sở thích, không có tuổi/giới tính | 73%; `budget` PARTIAL "17%"; `style` MATCH; `interests` PARTIAL; `age`/`gender` SKIPPED | Pass |
| 2 | `perfect` | Mọi tiêu chí khớp hoàn toàn | 100%, tất cả MATCH | Pass |
| 3 | `budgetLinear` | Ngân sách giảm dần tuyến tính, 0 điểm khi lệch ≥ 50% hoặc dưới mức tối thiểu | Điểm giảm đúng tuyến tính | Pass |
| 4 | `allOrNothing` | Tiêu chí dạng tất cả-hoặc-không (giới tính, độ tuổi) | MATCH hoặc 0, không có mức giữa | Pass |
| 5 | `leftOut` | Chủ chuyến không đặt tiêu chí nào đó | Tiêu chí đó bị loại khỏi mẫu số | Pass |
| 6 | `tripRangeWhenCriteriaHaveNoBudget` | Tiêu chí không có ngân sách riêng | Dùng khoảng ngân sách của chuyến | Pass |
| 7 | `criteriaBudgetWins` | Tiêu chí có khoảng ngân sách riêng khác chuyến | Dùng khoảng của tiêu chí, không dùng của chuyến | Pass |
| 8 | `noRangeAtAll` | Không có khoảng ngân sách ở cả chuyến và tiêu chí | Bỏ qua tiêu chí ngân sách | Pass |

## Sheet 2 – `claim` (UC094 – tự nhận đồ)

| # | Hàm test | Mục đích / đầu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|
| 1 | `claimFreeItem` | Thành viên ACTIVE nhận món chưa ai nhận; nhận lại lần 2 | Gán cho người nhận; không báo ai; nhận lại không đổi gì | Pass |
| 2 | `claimTakenItem` | Món người khác đã nhận; món của người đã rời nhóm; người ngoài nhận | Từ chối (UC094_TAKEN); món của người rời nhóm nhận được; người ngoài bị AccessDeniedException | Pass |

## Sheet 3 – `assign` (UC094 – chủ chuyến chỉ định)

| # | Hàm test | Mục đích / đầu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|
| 1 | `ownerNamesAMember` | Trip Owner chỉ định món chưa ai nhận cho một thành viên ACTIVE | Gán đúng người; người đó được thông báo | Pass |
| 2 | `assignRefused` | Không phải Trip Owner; không chọn ai; chọn người ngoài hoặc đã rời nhóm | Từ chối với đúng mã lỗi tương ứng (MSG07 / UC094_CHOOSE_MEMBER / DR34_NOT_MEMBER) | Pass |
| 3 | `assignTakenItem` | Món đã có người nhận | Không chỉ định cho người khác; chỉ định lại đúng người đó thì không báo lại | Pass |

## Sheet 4 – `register` (UC133 – đăng ký đối tác)

| # | Hàm test | Mục đích / đầu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|
| 1 | `register` | Đăng ký với tên có khoảng trắng dư, SĐT có dấu cách/chấm, email viết hoa | Lưu ACTIVE, các trường được chuẩn hóa (trim, bỏ khoảng trắng SĐT, email chữ thường) | Pass |
| 2 | `registerTwice` | Người đã là đối tác đăng ký lại; hai tab cùng lúc trùng khóa duy nhất | Từ chối với cùng thông báo `ALREADY_PARTNER` | Pass |

## Sheet 5 – `prices` (UC135 – xem bảng giá quảng cáo)

| # | Hàm test | Mục đích / đầu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|
| 1 | `prices` | Nhiều mức giá theo vị trí, có giá tương lai và giá cũ | Giá hiện tại đúng mỗi vị trí; giá sắp tới xếp theo ngày gần nhất; giá cũ vào lịch sử | Pass |
| 2 | `pricesPartnerOnly` | Người chưa là đối tác xem bảng giá; chưa có giá nào | Từ chối (`NOT_PARTNER`); danh sách rỗng khi chưa có giá | Pass |

## Sheet 6 – `submitPayment` (UC142 – nộp thanh toán)

| # | Hàm test | Mục đích / đầu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|
| 1 | `submit` | Nộp thanh toán cho bảng kê UNPAID, có ảnh biên lai | Lưu PENDING, mã ngân hàng trim, biên lai lưu ở thư mục riêng tư | Pass |
| 2 | `overdue` | Bảng kê đã OVERDUE, không có biên lai | Vẫn nộp được (BF-05 bước 9), không gọi lưu file | Pass |
| 3 | `notPayable` | Bảng kê đang OPEN hoặc đã PAID; bảng kê của đối tác khác | Từ chối (`NOT_PAYABLE`) hoặc không tìm thấy | Pass |
| 4 | `duplicates` | Đã có thanh toán PENDING chờ xử lý | Từ chối (`WAITING`), không lưu thêm | Pass |
| 5 | `raceOnBankCode` | Hai yêu cầu nộp cùng mã ngân hàng gần như đồng thời | Chỉ một được lưu, cái sau bị từ chối | Pass |

## Sheet 7 – `remindUpcomingTrips` + `TripReminderJob.run` (JOB-03 – nhắc chuyến sắp đi)

| # | Hàm test | Mục đích / đầu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|
| 1 | `due` | Chuyến đi trong 3 ngày và chuyến đi ngày mai | Mọi thành viên ACTIVE được nhắc, đúng nội dung và link mỗi mốc | Pass |
| 2 | `notDueAndNoDuplicates` | Không có chuyến đến hạn; thành viên đã được nhắc trước đó | Không nhắc; không nhắc lại | Pass |
| 3 | `emailFailureStillCounts` | Gửi email thất bại | Thông báo trong app vẫn được lưu, không coi là lỗi | Pass |
| 4 | `oneBatchFails` | Một lô 50 chuyến lỗi khi lấy danh sách thành viên | Lô lỗi bị bỏ qua, lô còn lại (10 chuyến) vẫn được nhắc | Pass |
| 5 | `job` | `TripReminderJob.run` gọi service bình thường và khi service lỗi | Trả đúng số lượng; khi lỗi thì ghi log và trả 0 thay vì ném lỗi | Pass |

## Ghi chú

- Toàn bộ các lớp test gốc (`PartnerBillingControllerTest`, `PartnerControllerTest`, `PartnerBillingServiceImplTest`,
  `PartnerProfileServiceImplTest`, `PartnerBannerServiceImplTest`, `ChecklistServiceImplTest`,
  `MatchScoreServiceImplTest`, `TripReminderJobTest`) vẫn giữ nguyên, chạy đầy đủ **58/58 Pass** (23/11/2026) –
  bảng trên chỉ trích 7 hàm core theo yêu cầu rút gọn, không xóa các test khác trong các lớp này.
- Bản Week 8 trước đó (Spring Security, 404/403/500, lưu file, thông báo, quyền riêng tư hồ sơ) đã được thay
  bằng bản này theo đúng phạm vi module Tỉnh đang giữ ở Week 11-12 (đối tác quảng cáo, checklist, % phù hợp, JOB-03).
