# Unit test – Tỉnh (Report 5.1, bản 2.1 ngày 25/11/2026): 6 hàm lõi, mỗi sheet 1 hàm

Nguồn: `Report-5.1_Unit_Test_VietMate_Tinh.xlsx` (Test\Tinh). Mọi ca đều là test JUnit 5 + Mockito có thật trong repo; vòng 1 chạy ngày 25/11/2026: 34 / 34 ca đạt.

Chạy lại toàn bộ:

```
./mvnw test -Dtest="ChecklistServiceImplTest#assignRefused+assignTakenItem+claimFreeItem+claimTakenItem+ownerNamesAMember,ExpenseServiceImplTest#customPartsMustAddUpToTheAmount+fractionsOfADongAreRefused+hundredThousandByThree+onlyTheOwnerRecordsExpenses+ownerAddsAnEqualExpense+payerAndParticipantsMustBeActiveMembers+theExpensesOfACompletedTripAreFrozen+theRemainderOfAnEqualSplitGoesToThePayer,JoinRequestServiceImplTest$Accept,MatchScoreServiceImplTest#allOrNothing+budgetLinear+criteriaBudgetWins+gbr21Example+leftOut+noRangeAtAll+perfect+tripRangeWhenCriteriaHaveNoBudget,TripReminderJobTest#due+emailFailureStillCounts+job+notDueAndNoDuplicates+oneBatchFails"
```

## Tổng hợp (mỗi dòng = 1 sheet = 1 hàm)

| # | Sheet | Hàm | Số ca | Đạt | Lỗi |
|---|---|---|---|---|---|
| 1 | MatchScore.score | `MatchScoreServiceImpl.score(profile, criteria, tripRange, today)` | 8 | 8 | 0 |
| 2 | Checklist.claim | `ChecklistServiceImpl.claim(tripId, itemId, userId)` | 2 | 2 | 0 |
| 3 | Checklist.assign | `ChecklistServiceImpl.assign(tripId, itemId, ownerId, assigneeId)` | 3 | 3 | 0 |
| 4 | TripReminder.remindUpcoming | `TripReminderServiceImpl.remindUpcomingTrips(now) (JOB-03)` | 5 | 5 | 0 |
| 5 | JoinRequest.accept | `JoinRequestServiceImpl.accept(tripId, requestId, ownerId)` | 8 | 8 | 0 |
| 6 | Expense.add | `ExpenseServiceImpl.add(tripId, userId, form)` | 8 | 8 | 0 |

## Sheet 1 – `MatchScore.score`

`MatchScoreServiceImpl.score(profile, criteria, tripRange, today)`

| ID | Đầu vào | Kết quả mong đợi | Loại | Vòng 1 | Test JUnit |
|---|---|---|---|---|---|
| UTC001 | Tiêu chí: ngân sách 2.000.000 – 3.000.000 đ, phong cách ADVENTUROUS, sở thích Thiên nhiên, Ẩm thực; không đặt tuổi, giới tính Người xem: 25 tuổi, nam, ngân sách 3.500.000 đ, ADVENTUROUS, sở thích Thiên nhiên | Return: 73 %; ngân sách khớp một phần (17 %), phong cách khớp, sở thích khớp một phần, tuổi và giới tính không tính | Normal | Passed 25/11/2026 | `MatchScoreServiceImplTest.gbr21Example` |
| UTC002 | Tiêu chí: tuổi 20 – 30, nữ, ngân sách 1.000.000 – 2.000.000 đ, sở thích "Biển, Ẩm thực", RELAXED Người xem: 25 tuổi, nữ, 1.500.000 đ, RELAXED, sở thích "ẩm thực, biển" (khác thứ tự, khác chữ hoa) | Return: 100 %; mọi tiêu chí khớp | Normal | Passed 25/11/2026 | `MatchScoreServiceImplTest.perfect` |
| UTC003 | Tiêu chí chỉ có ngân sách 2.000.000 – 3.000.000 đ; ngân sách người xem lần lượt 3.000.000, 3.750.000, 4.500.000, 1.500.000, 1.000.000 đ | Return: 100 %, 50 %, 0 %, 50 %, không khớp (điểm giảm đều theo độ lệch, bằng 0 khi lệch từ 50 % trở lên) | Boundary | Passed 25/11/2026 | `MatchScoreServiceImplTest.budgetLinear` |
| UTC004 | Tiêu chí: tuổi 20 – 30, nam, phong cách BALANCED Người xem: 31 tuổi, nữ, RELAXED | Return: 0 %; tuổi, giới tính, phong cách đều không khớp (chỉ có khớp hoặc không, không có mức giữa) | Boundary | Passed 25/11/2026 | `MatchScoreServiceImplTest.allOrNothing` |
| UTC005 | (1) Tiêu chí chỉ đặt phong cách ADVENTUROUS, giới tính bất kỳ; người xem 40 tuổi, nam, ADVENTUROUS (2) Tiêu chí không đặt gì (3) Người xem và tiêu chí đều trống | Return: (1) 100 % (chỉ tính phong cách); (2), (3) không có điểm để hiện (không hiện 0 %) | Boundary | Passed 25/11/2026 | `MatchScoreServiceImplTest.leftOut` |
| UTC006 | Tiêu chí không đặt ngân sách; khoảng ngân sách của chuyến 2.000.000 – 3.000.000 đ; người xem (1) 3.500.000 đ, (2) 2.500.000 đ | Return: (1) 67 %, ngân sách khớp một phần theo khoảng của chuyến; (2) 100 % | Normal | Passed 25/11/2026 | `MatchScoreServiceImplTest.tripRangeWhenCriteriaHaveNoBudget` |
| UTC007 | Tiêu chí ngân sách 1.000.000 – 2.000.000 đ; khoảng của chuyến 2.500.000 – 3.000.000 đ; người xem 3.000.000 đ | Return: 0 % (khoảng của tiêu chí được dùng, không dùng khoảng của chuyến) | Normal | Passed 25/11/2026 | `MatchScoreServiceImplTest.criteriaBudgetWins` |
| UTC008 | Tiêu chí chỉ có phong cách BALANCED; chuyến không có khoảng ngân sách; người xem 9.000.000 đ, BALANCED | Return: 100 %; ngân sách không được tính | Boundary | Passed 25/11/2026 | `MatchScoreServiceImplTest.noRangeAtAll` |

## Sheet 2 – `Checklist.claim`

`ChecklistServiceImpl.claim(tripId, itemId, userId)`

| ID | Đầu vào | Kết quả mong đợi | Loại | Vòng 1 | Test JUnit |
|---|---|---|---|---|---|
| UTC009 | Món chưa ai nhận; Chi nhận, rồi nhận lại lần nữa | Return: món giao cho Chi; lần nhận thứ hai không đổi gì; không gửi thông báo nào | Normal | Passed 25/11/2026 | `ChecklistServiceImplTest.claimFreeItem` |
| UTC010 | (1) Món Bình đã nhận, Chi nhận (2) Món của người đã rời nhóm, Chi nhận (3) Người ngoài chuyến nhận | Return: (1) món vẫn của Bình; (2) món giao cho Chi Exception: (1) GroupPlanRuleException "Mục này đã có người nhận mang theo."; (3) AccessDeniedException Log Message: N/A | Abnormal | Passed 25/11/2026 | `ChecklistServiceImplTest.claimTakenItem` |

## Sheet 3 – `Checklist.assign`

`ChecklistServiceImpl.assign(tripId, itemId, ownerId, assigneeId)`

| ID | Đầu vào | Kết quả mong đợi | Loại | Vòng 1 | Test JUnit |
|---|---|---|---|---|---|
| UTC011 | Chủ chuyến giao món "Áo khoác" chưa ai nhận cho Chi | Return: món giao cho Chi; Chi nhận thông báo loại CHECKLIST có chữ "Áo khoác", liên kết /trips/10/group/checklist | Normal | Passed 25/11/2026 | `ChecklistServiceImplTest.ownerNamesAMember` |
| UTC012 | (1) Bình (không phải chủ chuyến) giao cho Chi (2) Chủ chuyến không chọn ai (3) Chủ chuyến giao cho người ngoài chuyến (4) giao cho người đã rời nhóm | Return: món vẫn chưa có ai nhận; không gửi thông báo Exception: GroupPlanRuleException (1) "Bạn không có quyền thực hiện thao tác này."; (2) "Hãy chọn thành viên phụ trách mục này."; (3), (4) "Chỉ giao được cho thành viên đang tham gia chuyến đi." Log Message: N/A | Abnormal | Passed 25/11/2026 | `ChecklistServiceImplTest.assignRefused` |
| UTC013 | Món Bình đã nhận; chủ chuyến giao cho Chi, rồi giao lại cho chính Bình | Return: món vẫn của Bình; giao lại cho Bình không đổi gì và không báo lại Exception: lần giao cho Chi: GroupPlanRuleException "Mục này đã có người nhận mang theo." Log Message: N/A | Boundary | Passed 25/11/2026 | `ChecklistServiceImplTest.assignTakenItem` |

## Sheet 4 – `TripReminder.remindUpcoming`

`TripReminderServiceImpl.remindUpcomingTrips(now) (JOB-03)`

| ID | Đầu vào | Kết quả mong đợi | Loại | Vòng 1 | Test JUnit |
|---|---|---|---|---|---|
| UTC014 | Chuyến 10 khởi hành 15/11 (thành viên 1, 2); chuyến 11 khởi hành 13/11 (thành viên 3) | Return: 3 thông báo; thành viên 1 nhận "… sau 3 ngày" với liên kết /itineraries/10?nhac=3; thành viên 3 nhận "… ngày mai" với /itineraries/11?nhac=1 | Normal | Passed 25/11/2026 | `TripReminderJobTest.due` |
| UTC015 | (1) Không có chuyến nào khởi hành sau 3 ngày hoặc ngày mai (2) Chuyến 11 khởi hành 13/11, thành viên 3 đã có nhắc nhở này, thành viên 4 chưa có | Return: (1) 0; (2) 1 (chỉ thành viên 4 được nhắc, không nhắc trùng) | Boundary | Passed 25/11/2026 | `TripReminderJobTest.notDueAndNoDuplicates` |
| UTC016 | Chuyến 11 khởi hành 13/11, thành viên 3; gửi email bị lỗi | Return: 1 (thông báo trong ứng dụng vẫn được lưu, lỗi email chỉ ghi log) | Abnormal | Passed 25/11/2026 | `TripReminderJobTest.emailFailureStillCounts` |
| UTC017 | 60 chuyến khởi hành 13/11 (lô 1: 50 chuyến, lô 2: 10 chuyến); đọc thành viên của chuyến 1 bị lỗi "db timeout" | Return: 10 (lô 1 bị bỏ, lô 2 vẫn chạy) Exception: N/A Log Message: lỗi của lô 1 được ghi log | Abnormal | Passed 25/11/2026 | `TripReminderJobTest.oneBatchFails` |
| UTC018 | TripReminderJob.run(now): service trả 5; lần sau service ném lỗi "db down" | Return: 5; lần lỗi trả 0, job không dừng hẳn Exception: N/A Log Message: lỗi JOB-03 được ghi log, chạy lại ngày hôm sau | Abnormal | Passed 25/11/2026 | `TripReminderJobTest.job` |

## Sheet 5 – `JoinRequest.accept`

`JoinRequestServiceImpl.accept(tripId, requestId, ownerId)`

| ID | Đầu vào | Kết quả mong đợi | Loại | Vòng 1 | Test JUnit |
|---|---|---|---|---|---|
| UTC019 | Yêu cầu 5 của khách (gửi 10 giờ trước), chuyến còn chỗ | Return: tên người gửi "Người 2"; yêu cầu APPROVED, thời điểm trả lời = now; yêu cầu được đọc có khóa ghi; người gửi thành thành viên; trừ 1 chỗ trống; người gửi nhận thông báo JOIN_REQUEST | Normal | Passed 25/11/2026 | `JoinRequestServiceImplTest.acceptRequest` |
| UTC020 | Chuyến đang DRAFT, còn đúng 1 chỗ; duyệt yêu cầu 5 | Return: chuyến thành UPCOMING và không còn công khai vì đã hết chỗ (DR-12, DR-52) | Boundary | Passed 25/11/2026 | `JoinRequestServiceImplTest.draftAndLastPlace` |
| UTC021 | Còn 1 chỗ, 2 yêu cầu 5 và 6; duyệt 5 rồi duyệt 6 | Return: yêu cầu 5 APPROVED, yêu cầu 6 vẫn PENDING; chỉ một người được thêm Exception: với yêu cầu 6: DiscoveryRuleException "Chuyến đi đã hết chỗ trống." Log Message: N/A | Boundary | Passed 25/11/2026 | `JoinRequestServiceImplTest.oneSlotTwoRequests` |
| UTC022 | (1) Yêu cầu 5 đã bị người gửi hủy (2) Yêu cầu 6 gửi 73 giờ trước | Return: không trừ chỗ, không thêm thành viên Exception: DiscoveryRuleException "Mục này đã được xử lý. Danh sách đã được tải lại." Log Message: N/A | Abnormal | Passed 25/11/2026 | `JoinRequestServiceImplTest.notPending` |
| UTC023 | Chuyến khởi hành hôm nay; duyệt yêu cầu 5 | Return: không thêm ai Exception: DiscoveryRuleException "Chuyến đi này không còn nhận thành viên mới." Log Message: N/A | Abnormal | Passed 25/11/2026 | `JoinRequestServiceImplTest.started` |
| UTC024 | Yêu cầu 5 là đề xuất thành viên (SUGGESTION) của một thành viên cho "user3" | Return: "Người 3"; tạo lời mời cho user3; yêu cầu APPROVED; không trừ chỗ, chưa thêm thành viên; người đề xuất nhận thông báo (BR-18) | Normal | Passed 25/11/2026 | `JoinRequestServiceImplTest.acceptSuggestion` |
| UTC025 | Đề xuất thành viên, nhưng người này đang có lời mời chưa trả lời | Return: yêu cầu vẫn PENDING Exception: DiscoveryRuleException "Người này đang có lời mời chưa trả lời." Log Message: N/A | Abnormal | Passed 25/11/2026 | `JoinRequestServiceImplTest.suggestionInvitationRefused` |
| UTC026 | Người không phải chủ chuyến duyệt hoặc từ chối yêu cầu 5 | Return: N/A Exception: AccessDeniedException (BR-02) Log Message: N/A | Abnormal | Passed 25/11/2026 | `JoinRequestServiceImplTest.ownerOnly` |

## Sheet 6 – `Expense.add`

`ExpenseServiceImpl.add(tripId, userId, form)`

| ID | Đầu vào | Kết quả mong đợi | Loại | Vòng 1 | Test JUnit |
|---|---|---|---|---|---|
| UTC027 | An ghi khoản "Ăn tối" 100.000 đ, An trả, chia đều cho An và Bình | Return: khoản chi được lưu, người ghi là An; phần chia An 50.000 đ, Bình 50.000 đ; Bình nhận thông báo EXPENSE có chữ "Ăn tối", liên kết /trips/10/group/expenses | Normal | Passed 25/11/2026 | `ExpenseServiceImplTest.ownerAddsAnEqualExpense` |
| UTC028 | 100.000 đ do Bình trả, chia đều cho An, Bình, thành viên thứ ba | Return: An 33.333 đ, Bình 33.334 đ, thành viên thứ ba 33.333 đ (đồng lẻ tính cho người trả) | Boundary | Passed 25/11/2026 | `ExpenseServiceImplTest.hundredThousandByThree` |
| UTC029 | 100.001 đ do Bình trả, chia đều cho An và Bình | Return: An 50.000 đ, Bình 50.001 đ | Boundary | Passed 25/11/2026 | `ExpenseServiceImplTest.theRemainderOfAnEqualSplitGoesToThePayer` |
| UTC030 | Chuyến đã COMPLETED; An ghi 100.000 đ | Return: không lưu Exception: ExpenseRuleException "Chuyến đi đã kết thúc nên không thể thay đổi khoản chi." Log Message: N/A | Abnormal | Passed 25/11/2026 | `ExpenseServiceImplTest.theExpensesOfACompletedTripAreFrozen` |
| UTC031 | Bình (không phải chủ chuyến) ghi 100.000 đ | Return: không lưu Exception: AccessDeniedException Log Message: N/A | Abnormal | Passed 25/11/2026 | `ExpenseServiceImplTest.onlyTheOwnerRecordsExpenses` |
| UTC032 | (1) Người trả là Chi (đã rời nhóm) (2) Chia cho An và một người ngoài chuyến | Return: không lưu Exception: ExpenseRuleException (1) "Người trả tiền phải là thành viên đang tham gia chuyến đi."; (2) "Chỉ chia khoản chi cho thành viên đang tham gia chuyến đi." Log Message: N/A | Abnormal | Passed 25/11/2026 | `ExpenseServiceImplTest.payerAndParticipantsMustBeActiveMembers` |
| UTC033 | Chia theo số tiền: 100.000 đ với An 30.000 đ, Bình 60.000 đ; sau đó An 30.000 đ, Bình 70.000 đ | Return: lần hai được lưu Exception: lần một: ExpenseRuleException "Tổng các phần chia phải bằng 100.000 đ." Log Message: N/A | Abnormal | Passed 25/11/2026 | `ExpenseServiceImplTest.customPartsMustAddUpToTheAmount` |
| UTC034 | (1) Số tiền 0 đ (2) Số tiền 1.000,5 đ | Return: không lưu Exception: ExpenseRuleException (1) "Số tiền phải lớn hơn 0."; (2) số tiền phải là số nguyên đồng Log Message: N/A | Boundary | Passed 25/11/2026 | `ExpenseServiceImplTest.fractionsOfADongAreRefused` |

## Ghi chú

- Bản trước (08/11 – 23/11) có 2 sheet `PartnerProfile` / `PartnerBilling` của mô hình quảng cáo theo kỳ cũ; mô hình này đã bỏ (ví trả trước, Bắc code 19/11) nên các sheet và test đó không còn.
- Tester của mọi ca: Hoàng Ngọc Tỉnh. Vòng 2, 3 chưa chạy.
