# Unit test tuần 13 – Tỉnh (WBS 4.1, thêm vào Report-5.1 gộp)

Chạy: `sh mvnw test -Dtest='ExpenseSplitServiceImplTest,ExpenseServiceImplTest'`
Ngày chạy: 09/12/2026 · JUnit 5 + Mockito · Kết quả phần mới: **13/13 Pass** (cả lớp `ExpenseServiceImplTest`: 15/15)
Cả bộ test dự án (`sh mvnw test`, DB có bảng `expense_splits`): **976 test, 0 Fail, 0 Error**.

## Tổng hợp

| WBS | Chức năng | Lớp test | Số test mới | Pass | Fail |
|---|---|---|---|---|---|
| 2.1 | Chốt sổ đợt chia tiền, lịch sử, chi tiết đợt (UC165 – UC167, BR-42, BR-43) | `expense.service.ExpenseSplitServiceImplTest` | 9 | 9 | 0 |
| 2.1 | Khoản chi của đợt đã chốt bị khóa, số dư cộng dồn các đợt (BR-43) | `expense.service.ExpenseServiceImplTest` | 2 | 2 | 0 |
| 2.2 | Trang chi tiêu nhóm đông: phân trang 10 khoản, bộ lọc | `expense.service.ExpenseServiceImplTest` | 2 | 2 | 0 |
| | | **Tổng** | **13** | **13** | **0** |

## Chi tiết test case

| # | WBS | Test | Dữ liệu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|---|
| 1 | 2.1 | `ownerClosesTheFirstRound` | Chủ chuyến chốt sổ 2 khoản đang mở (300.000 ngày 01/12, 100.000 ngày 03/12), ghi chú có khoảng trắng | Đợt 1; tổng 400.000, 2 khoản, từ 01/12 đến 03/12; ghi chú được cắt khoảng trắng; người chốt và giờ chốt đúng; 2 khoản nhận `split_id`; thành viên khác được báo | Pass |
| 2 | 2.1 | `secondRoundTakesOnlyOpenExpenses` | Đã có đợt 1; thêm 1 khoản mới rồi chốt | Đợt 2 chỉ gồm khoản mới (50.000); khoản của đợt 1 giữ nguyên | Pass |
| 3 | 2.1 | `emptyRoundCannotBeClosed` | Không còn khoản nào đang mở | MSG107; không lưu đợt, không gửi thông báo | Pass |
| 4 | 2.1 | `onlyTheOwnerCloses` | Thành viên không phải chủ chuyến chốt sổ | `AccessDeniedException` (403, MSG07) | Pass |
| 5 | 2.1 | `noteTooLong` | Ghi chú 256 ký tự | Từ chối với `ExpenseRuleException` | Pass |
| 6 | 2.1 | `historyNewestFirst` | 2 đợt đã chốt và 1 khoản đang mở | Đợt mới nhất trước; tổng đã chốt 380.000; đợt mở 20.000 / 1 khoản; chỉ chủ chuyến thấy nút chốt sổ | Pass |
| 7 | 2.1 | `strangerCannotSeeHistory` | Người ngoài chuyến xem lịch sử / chi tiết đợt | `AccessDeniedException` (403) | Pass |
| 8 | 2.1 | `detailOfARound` | Đợt 1: An trả 300.000 chia 3, Bình trả 60.000 chia 2; 1 khoản đang mở 999.000 | Chỉ 2 khoản của đợt, đều khóa; số dư đợt: An +170.000, Bình -70.000, Chi -100.000 (tổng 0); chuyển: Chi → An 100.000, Bình → An 70.000 | Pass |
| 9 | 2.1 | `roundOfAnotherTrip` | Mã đợt không thuộc chuyến | `NotFoundException` (404) | Pass |
| 10 | 2.1 | `anExpenseOfAClosedRoundIsLocked` | Sửa, xóa, mở form sửa khoản thuộc đợt đã chốt | MSG106; không xóa; danh sách hiện "Đã khóa" | Pass |
| 11 | 2.1 | `balancesAddUpEveryRound` | Đợt 1 Bình nợ 50.000; đợt đang mở Bình được nhận 20.000 | Số dư của Bình -30.000; đợt mở 40.000 / 1 khoản; 1 đợt đã chốt; tổng 140.000 | Pass |
| 12 | 2.2 | `pagesOfTen` | 23 khoản; trang 1 và trang 99 | Trang 1 có 10 khoản, 3 trang; trang 99 được đưa về trang 3 (3 khoản); tổng chi vẫn tính đủ 23 khoản | Pass |
| 13 | 2.2 | `filters` | Lọc theo hạng mục, người trả, người có phần, đợt mở / đã chốt, từ khóa "  BÚN " (không phân biệt hoa thường), kết hợp 2 điều kiện | Mỗi bộ lọc trả đúng khoản; kết hợp không khớp trả rỗng; số khoản và tổng tiền sau lọc đúng; thống kê theo hạng mục không đổi | Pass |

## Quy tắc đã cài (để đối chiếu SRS)

- **UC165 Chốt sổ đợt**: chủ chuyến chốt mọi khoản chi đang mở (`expenses.split_id IS NULL`) thành một dòng `expense_splits`
  (số đợt, tổng tiền, số khoản, từ ngày – đến ngày, người chốt, giờ chốt, ghi chú). Thành viên được thông báo.
- **UC166 Xem lịch sử chia tiền (SCR-58)**, **UC167 Xem chi tiết đợt**: mọi thành viên ACTIVE.
- **BR-42**: chỉ chủ chuyến chốt sổ; đợt phải có ít nhất 1 khoản; số đợt 1, 2, 3… theo chuyến.
- **BR-43**: khoản chi của đợt đã chốt không sửa / xóa được (MSG106); khoản mới luôn vào đợt đang mở; số dư và gợi ý
  chuyển tiền trên sổ vẫn cộng dồn mọi đợt, nên khoản nợ chưa trả chuyển sang đợt sau.

## Ghi chú

- DB đang có dữ liệu: chạy `database/migration_week13_expense_splits.sql` một lần trước khi chạy ứng dụng hoặc bộ test
  (Hibernate để `ddl-auto=validate`). DB mới: chỉ cần `vietmate.sql` (đã có bảng và cột mới).
