# Quy ước dự án PawCare Clinic (AGENTS.md)

Tài liệu này quy định các nguyên tắc bắt buộc khi AI agent và lập trình viên làm việc trên mã nguồn `pawcare-clinic`.

## 1. Phạm vi & Bảo mật kho mã (Bắt buộc)
- **KHÔNG** mở, đọc, in nội dung hoặc commit tệp `.env`.
- **KHÔNG** ghi thông tin nhạy cảm (mật khẩu DB thực tế) vào `.env.example`, `application.properties` hoặc mã nguồn.
- **KHÔNG** chỉnh sửa tệp `../sample-agent.diff` (chỉ dùng để đọc và phản biện ở Vấn đề 4).
- **KHÔNG** commit các thư mục sinh tự động: `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`.

## 2. Công nghệ & Quy ước đặt tên
- **Backend**: Java 17, Gradle, Spring Boot 3.3.5 (`com.pawcare`), MySQL 8 (`pawcare_db`), chạy tại cổng `8080`.
- **Frontend**: React 18 + Vite 5, chạy tại cổng `5173`, gọi Backend qua prefix `/api` (đã proxy trong `vite.config.js`).
- **Đặt tên**: Mọi tệp, lớp, hàm, biến, enum và cột dữ liệu mới đặt bằng **tiếng Anh có ý nghĩa** (`Stay`, `RescheduleLog`, `KennelType`, `StayStatus`, `StayService`, `StayController`, `GlobalExceptionHandler`).
- **Kiến trúc Backend phân tầng**:
  - `controller`: chỉ nhận request, gọi service, trả `ResponseEntity` đúng mã HTTP (`200`, `201`). Không chứa logic nghiệp vụ hay truy vấn DB trực tiếp.
  - `service`: toàn bộ quy tắc nghiệp vụ, kiểm tra dữ liệu đầu vào, kiểm tra sức chứa, tính tiền/phí/giảm giá và giao dịch (`@Transactional`).
  - `repository`: Spring Data JPA (`JpaRepository`), không xử lý HTTP.
  - `entity`: ánh xạ bảng MySQL (`stays`, `reschedule_logs`).
  - `dto` & `exception`: DTO request/response rõ ràng; ngoại lệ nghiệp vụ ném qua custom exceptions và được `GlobalExceptionHandler` chuẩn hoá.

## 3. Quy ước kỹ thuật kiểm chứng được
- **Mốc ngày hệ thống (`TODAY`)**: Đọc từ `pawcare.today` (`${PAWCARE_TODAY:2026-12-20}`), parse thành `LocalDate`. Không dùng `LocalDate.now()` cho logic nghiệp vụ.
- **Kiểm tra ngày đầu vào (`YYYY-MM-DD`)**: Parse chặt với `ResolverStyle.STRICT` (ví dụ `uuuu-MM-dd`), từ chối ngày không tồn tại trên lịch (như `2026-02-31`).
- **Định dạng lỗi thống nhất**: Mọi lỗi `400`, `404`, `409` trả JSON dạng:
  ```json
  { "error": "<Thông báo lỗi rõ ràng>" }
  ```
- **Phương thức HTTP tương thích CORS**: `CorsConfig` cho phép `GET`, `POST`, `PUT`, `DELETE`, `OPTIONS`. Dùng `POST` (hoặc `PUT`) cho các hành động chuyển trạng thái (`cancel`, `reschedule`, `complete`), tránh `PATCH`.
- **Tính tiền & làm tròn**:
  - Đơn giá chuồng: `SMALL = 200000` VND/đêm, `LARGE = 250000` VND/đêm.
  - Mọi phép tính phần trăm (`15%`, `30%`, `10%`) phải làm tròn thành **số nguyên VND** (`Math.round(...)`), không trả về số thập phân.
- **Sức chứa**: Kiểm tra đồng thời theo `(check_in_date, kennel_type)` với điều kiện `status = 'BOOKED'`, tối đa `4` đơn cho mỗi loại chuồng trong cùng ngày. Khi đổi lịch (`reschedule`), kiểm tra sức chứa của ngày mới (cùng loại chuồng của đơn đang đổi).

## 4. Quy chuẩn kiểm chứng trước khi hoàn tất mỗi chặng
1. Backend biên dịch & chạy test không lỗi: `.\gradlew.bat test` (hoặc `gradle test` trong `backend/`).
2. Frontend build thành công không lỗi: `npm run build` trong `frontend/`.
3. Kiểm chứng API thực tế trên DB MySQL đang chạy (cả ca thành công lẫn ca lỗi biên).
4. Kiểm tra `git status` và `git diff --stat` trước khi commit, đảm bảo không sửa lan ngoài phạm vi và không lộ `.env`.

