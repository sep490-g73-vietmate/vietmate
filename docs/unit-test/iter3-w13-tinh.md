# Unit test tuần 13 – Tỉnh (WBS 4.1, thêm vào Report-5.1 gộp)

Chạy: `.\mvnw.cmd test -Dtest=ExpenseSplitServiceImplTest,ExpenseServiceImplTest`
JUnit 5 + Mockito, không cần DB.

## Tổng hợp

| WBS | Chức năng | Lớp test | Số test | 
|---|---|---|---|
| 2.1 | Chốt sổ đợt chia tiền (UC165), báo khoản chi sai (UC166), lịch sử và chi tiết đợt (UC167); BR-42, BR-43 | `expense.service.ExpenseSplitServiceImplTest` | 14 |
| 2.1 | Khoản chi của đợt đã chốt bị khóa, khoản đang mở vẫn sửa được, số dư cộng dồn các đợt (BR-23, BR-43) | `expense.service.ExpenseServiceImplTest` | 3 |
| 2.2 | Trang chi tiêu nhóm đông: phân trang 10 khoản, bộ lọc | `expense.service.ExpenseServiceImplTest` | 2 |

## Chi tiết test case

| # | UC | Test | Dữ liệu vào | Kết quả mong đợi |
|---|---|---|---|---|
| 1 | UC165 | `ownerClosesTheFirstRound` | Chủ chuyến chốt 2 khoản đang mở (300.000 ngày 01/12, 100.000 ngày 03/12), ghi chú có khoảng trắng | Đợt 1; tổng 400.000, 2 khoản, 01/12 – 03/12; ghi chú được cắt khoảng trắng; người chốt, giờ chốt đúng; 2 khoản nhận `split_id`; thành viên khác được báo |
| 2 | UC165 | `secondRoundTakesOnlyOpenExpenses` | Đã có đợt 1; thêm 1 khoản rồi chốt | Đợt 2 chỉ gồm khoản mới (50.000) |
| 3 | UC165 | `emptyRoundCannotBeClosed` | Không còn khoản đang mở | MSG128; không lưu đợt, không gửi thông báo |
| 4 | UC165 | `onlyTheOwnerCloses` | Thành viên không phải chủ chuyến chốt sổ | `AccessDeniedException` (MSG07) |
| 5 | UC165 | `noteTooLong` | Ghi chú 256 ký tự | Từ chối |
| 6 | UC165 | `completedTripCannotClose` | Chuyến đã COMPLETED | MSG102; không lưu đợt |
| 7 | UC165 | `clashWithAnotherTransaction` | 2 khoản đang mở nhưng giao dịch khác vừa chốt / xóa 1 khoản | MSG92; cả giao dịch bị hủy, không gửi thông báo |
| 8 | UC166 | `memberReportsAWrongExpense` | Bình báo khoản 4 sai, lý do có khoảng trắng hai đầu | Chủ chuyến nhận thông báo kèm lý do và đường dẫn sửa khoản; khoản chi không đổi |
| 9 | UC166 | `reportIsChecked` | Lý do rỗng; lý do 256 ký tự; khoản thuộc đợt đã chốt | MSG02; MSG03; MSG101; không gửi thông báo |
| 10 | UC166 | `strangerCannotReport` | Người không phải thành viên ACTIVE | `AccessDeniedException` (MSG07) |
| 11 | UC167 | `historyNewestFirst` | 2 đợt đã chốt và 1 khoản đang mở | Đợt mới nhất trước; tổng đã chốt 380.000; đợt mở 20.000 / 1 khoản; chỉ chủ chuyến thấy nút chốt sổ |
| 12 | UC167 | `strangerCannotSeeHistory` | Người ngoài chuyến xem lịch sử / chi tiết đợt | `AccessDeniedException` (403) |
| 13 | UC167 | `detailOfARound` | Đợt 1: An trả 300.000 chia 3, Bình trả 60.000 chia 2; 1 khoản đang mở 999.000 | Chỉ 2 khoản của đợt; số dư đợt An +170.000, Bình −70.000, Chi −100.000; chuyển Chi → An 100.000, Bình → An 70.000 |
| 14 | UC167 | `roundOfAnotherTrip` | Mã đợt không thuộc chuyến | `NotFoundException` (404) |
| 15 | UC115, UC116 | `anExpenseOfAClosedRoundIsLocked` | Sửa, xóa, mở form sửa khoản thuộc đợt đã chốt | MSG101; không xóa; danh sách hiện "Đã khóa" |
| 16 | UC116 | `openExpensesStayEditableAfterAPayment` | Khoản đang mở, đã có khoản trả nợ được xác nhận | Xóa được (chỉ đợt đã chốt mới khóa) |
| 17 | UC098 | `balancesAddUpEveryRound` | Đợt 1 Bình nợ 50.000; đợt mở Bình được nhận 20.000 | Số dư Bình −30.000 (nợ chưa trả chuyển sang đợt sau) |
| 18 | UC097 | `pagesOfTen` | 23 khoản; trang 1 và trang 99 | Trang 1 có 10 khoản, 3 trang; trang 99 đưa về trang 3 |
| 19 | UC097 | `filters` | Lọc theo hạng mục, người trả, người có phần, đợt mở / đã chốt, từ khóa | Mỗi bộ lọc trả đúng khoản; tổng sau lọc đúng |

## Quy tắc đã cài (khớp R3)

- **UC165 Close Expense Round**: chủ chuyến chốt mọi khoản đang mở (`expenses.split_id IS NULL`) thành một dòng
  `expense_splits` (số đợt, tổng, số khoản, từ ngày – đến ngày, người chốt, giờ chốt, ghi chú). Chuyến COMPLETED → MSG102;
  không còn khoản mở → MSG128; giao dịch khác chen vào → MSG92. Xác nhận trước khi chốt MSG126, chốt xong MSG127.
- **UC166 Report Wrong Expense**: thành viên ACTIVE báo một khoản đang mở là sai (lý do bắt buộc MSG02, tối đa 255 ký tự
  MSG03); chủ chuyến nhận thông báo, dữ liệu không đổi (MSG129). Khoản đã chốt → MSG101.
- **UC167 View Split History (SCR-58)**: mọi thành viên xem các đợt đã chốt và chi tiết từng đợt.
- **BR-42**: chỉ chủ chuyến chốt sổ; đợt có ít nhất 1 khoản; số đợt 1, 2, 3… theo chuyến.
- **BR-43**: khoản của đợt đã chốt không sửa / xóa được (MSG101); khoản mới luôn vào đợt đang mở.
- **BR-23**: số dư và gợi ý chuyển tiền tính trên mọi khoản và mọi khoản trả đã xác nhận, nên nợ chưa trả chuyển sang đợt sau.
