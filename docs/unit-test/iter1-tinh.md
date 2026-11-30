# Unit test iteration 1 – Tỉnh (Week 08)

Chạy: `./mvnw test -Dtest='SecurityConfigTest,GlobalExceptionHandlerTest,LocalFileStorageServiceTest,NotificationServiceImplTest,UserSettingsAndPrivacyTest,EmailServiceImplTest'`
Ngày chạy: 05/11/2026 · JUnit 5 + Mockito + Spring MockMvc · Kết quả: **31/31 Pass**

## Tổng hợp

| WBS | Chức năng | Lớp test | Số test | Pass | Fail |
|---|---|---|---|---|---|
| 2.1, 2.2 | Spring Security: Guest xem chuyến công khai / đề xuất, health check, session 30 phút; trang 404 | `common.config.SecurityConfigTest` | 6 | 6 | 0 |
| 2.2 | Trang lỗi chung 404 / 403 / 500 | `common.exception.GlobalExceptionHandlerTest` | 4 | 4 | 0 |
| 2.2 | Dịch vụ tải file dùng chung | `common.storage.LocalFileStorageServiceTest` | 3 | 3 | 0 |
| 2.11 | Dịch vụ thông báo dùng chung | `notification.service.NotificationServiceImplTest` | 8 | 8 | 0 |
| 2.12 | Cài đặt quyền riêng tư, cài đặt thông báo (UC014, UC015) | `account.service.UserSettingsAndPrivacyTest` | 2 | 2 | 0 |
| 2.5 | Xem hồ sơ theo quyền riêng tư (UC019) | `account.service.UserSettingsAndPrivacyTest` | 4 | 4 | 0 |
| 2.11 | Gửi email (kênh email của thông báo) | `common.mail.EmailServiceImplTest` | 4 | 4 | 0 |
| | | **Tổng** | **31** | **31** | **0** |

## Chi tiết

| # | WBS | Hàm test | Mục đích / đầu vào | Kết quả mong đợi | Kết quả |
|---|---|---|---|---|---|
| 1 | 2.1 | `guestsBrowsePublicTrips` | Guest mở `/discover`, `/trips/explore` | 200 trang Khám phá; `/trips/explore` chuyển về `/discover` | Pass |
| 2 | 2.1 | `guestsMustSignInToJoinOrKeepFavourites` | Guest mở `/favorites`, gửi tham gia chuyến, so sánh, `/settings` | Chuyển đến `/sign-in` | Pass |
| 3 | 2.1 | `healthCheckIsPublicButOtherActuatorEndpointsAreNot` | `GET /actuator/health`; Traveler mở `/actuator/info` | `UP`; 403 | Pass |
| 4 | 2.1 | `adminPagesNeedTheAdminRole` | Traveler / Guest mở `/admin` | 403 / chuyển đến đăng nhập | Pass |
| 5 | 2.1 | `sessionsLastThirtyMinutes` | Đọc `server.servlet.session.timeout` | 30 phút | Pass |
| 6 | 2.2 | `unknownPagesShowTheFriendly404` | URL không tồn tại, `/users/abc` | 404 trang "Không tìm thấy trang" | Pass |
| 7 | 2.2 | `unexpectedErrorsShowThe500PageWithoutDetails` | Controller ném lỗi bất ngờ | 500, view `error/500`, không lộ thông báo lỗi | Pass |
| 8 | 2.2 | `missingDataAndForbiddenPagesUseTheir404And403Pages` | `NoSuchElementException`, `AccessDeniedException` | `error/404` (404), `error/403` (403) | Pass |
| 9 | 2.2 | `businessRulesShowTheirMessageAs400` | `BusinessException("Chuyến đi đã đủ thành viên")` | 400, hiện đúng thông báo | Pass |
| 10 | 2.2 | `responseStatusKeepsTheStatusButHides500Reasons` | `ResponseStatusException` 404 và 500 | 404 hiện lý do; 500 ẩn lý do | Pass |
| 11 | 2.2 | `storesUnderARandomNameAndLoadsIt` | Tải ảnh JPEG tên `../../cccd.jpg` | Lưu tên ngẫu nhiên trong `private/id-cards/`, đọc lại đúng nội dung, xóa được | Pass |
| 12 | 2.2 | `refusesWrongTypeTooLargeEmptyAndFakeContent` | PDF khi chỉ nhận ảnh, file rỗng, > 5 MB, file .exe đổi đuôi .jpg | Từ chối với `FileStorageException`; PDF hợp lệ khi cho phép | Pass |
| 13 | 2.2 | `pathsCannotLeaveTheStorageRoot` | Đường dẫn `../secret.txt`, `/etc/passwd`, thư mục `../up` | Từ chối, không ra ngoài thư mục lưu | Pass |
| 14 | 2.11 | `storesInAppAndSendsEmailWithTheLink` | Tạo thông báo, cả 2 kênh bật | Lưu thông báo, gửi email kèm link | Pass |
| 15 | 2.11 | `aSwitchedOffTypeIsNotDelivered` | Người dùng tắt loại thông báo | Không lưu, không gửi | Pass |
| 16 | 2.11 | `emailOnlyWhenTheEmailChannelIsOnAndNeverForChat` | Kênh email tắt; thông báo chat | Không gửi email | Pass |
| 17 | 2.11 | `accountNoticesStayInTheAppEvenWhenInAppIsOff` | Thông báo tài khoản khi tắt in-app | Vẫn lưu trong ứng dụng | Pass |
| 18 | 2.11 | `notifyAllSkipsDuplicatesAndCountsStored` | Gửi cho danh sách có trùng | Bỏ trùng, trả về số đã lưu | Pass |
| 19 | 2.11 | `contentIsRequired` | Nội dung chỉ có khoảng trắng | `IllegalArgumentException` | Pass |
| 20 | 2.11 | `usersCanOnlyReadTheirOwnNotifications` | Đánh dấu đã đọc thông báo của người khác | `NotFoundException`; của mình thì đánh dấu được | Pass |
| 21 | 2.11 | `countUnreadForTheBell` | Đếm số chưa đọc; người dùng `null` | Đúng số trong DB; 0 | Pass |
| 22 | 2.11 | `sendsWhenConfigured` | SMTP đã cấu hình | Gửi email, trả `true` | Pass |
| 23 | 2.11 | `doesNothingWithoutCredentials` | Thiếu `MAIL_USERNAME`/`MAIL_PASSWORD` | Không gửi, trả `false` | Pass |
| 24 | 2.11 | `aWrongAppPasswordIsReportedNotThrown` | SMTP báo sai mật khẩu | Ghi log, trả `false`, không ném lỗi | Pass |
| 25 | 2.11 | `noRecipientNoMail` | Không có người nhận | Không gửi | Pass |
| 26 | 2.12 | `aMissingSettingsRowIsCreatedWithTheDefaults` | Người dùng chưa có dòng `user_settings` | Tạo với giá trị mặc định | Pass |
| 27 | 2.12 | `privacyAndNotificationFormsAreSaved` | Lưu form quyền riêng tư và thông báo | Lưu đúng các giá trị | Pass |
| 28 | 2.5 | `publicProfileShowsOnlyWhatTheUserAllows` | Mặc định ẩn SĐT, ngày sinh; bật SĐT, ngày sinh và tắt chuyến đã đi | Chỉ hiện các mục được bật; tuổi vẫn hiện | Pass |
| 29 | 2.5 | `tripMembersOnly` | Hồ sơ chỉ cho thành viên chung chuyến | Thành viên chung chuyến thấy đủ; người lạ và Guest bị giới hạn | Pass |
| 30 | 2.5 | `privateProfileButTheUserAndTheAdminSeeEverything` | Hồ sơ riêng tư | Chủ hồ sơ và Admin vẫn thấy đủ | Pass |
| 31 | 2.5 | `lockedAndDeactivatedAccounts` | Tài khoản bị khóa / vô hiệu hóa | Bị khóa: chỉ báo bị khóa, ẩn thông tin; vô hiệu hóa: 404 (Admin vẫn xem được) | Pass |

## Ghi chú

- Cả bộ test dự án: 311 test (05/11/2026), 310 Pass; chỉ `PlaceSemanticSearchEvaluationTest` (module AI của Tùng) lỗi do Gemini free tier
  hết hạn mức (429), không liên quan phần trên.
- 3.1 (thử nghiệm AI) là thử nghiệm, không có unit test; kết quả ghi trong `experiments/place-search/README.md`.
