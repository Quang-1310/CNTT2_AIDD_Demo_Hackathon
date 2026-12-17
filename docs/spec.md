# Đặc tả Yêu cầu, Trường hợp biên & Phạm vi (PawCare Clinic)

## 1. Bối cảnh & Mốc hệ thống
- Hệ thống quản lý lưu trú thú cưng PawCare (`pawcare_db`).
- Mốc ngày hiện tại mặc định: `TODAY = 2026-12-20` (cấu hình qua biến môi trường `PAWCARE_TODAY`).
- Dữ liệu gốc trong `database/init.sql` gồm 9 đơn mẫu (`#1`–`#9`), trong đó ngày `2026-12-26` đã có **4 đơn `BOOKED` loại `SMALL`** (`#6`–`#9`).

---

## 2. Thiết kế cơ sở dữ liệu mở rộng (`pawcare_db`)
Dựa trên bảng `stays` sẵn có trong `database/init.sql`, mở rộng thêm các cột (tương thích `spring.jpa.hibernate.ddl-auto=update` và dữ liệu mẫu ban đầu) và bảng lịch sử đổi lịch:

1. **Bảng `stays`**:
   - Các cột gốc: `id`, `pet_name`, `owner_name`, `kennel_type` (`SMALL`/`LARGE`), `check_in_date` (`DATE`), `nights` (`INT`), `total_price` (`INT`), `status` (`BOOKED`/`CANCELLED`/`COMPLETED`).
   - Các cột mở rộng (giá trị mặc định `0` hoặc `NULL` cho 9 đơn mẫu):
     - `reschedule_count` (`INT NOT NULL DEFAULT 0`)
     - `total_fee` (`INT NOT NULL DEFAULT 0`)
     - `loyalty_code` (`VARCHAR(50) NULL`)
     - `discount` (`INT NOT NULL DEFAULT 0`)
     - `final_amount` (`INT NULL` — gán khi hoàn tất đơn)
2. **Bảng `reschedule_logs`** (đã có `DROP TABLE IF EXISTS reschedule_logs;` trong `init.sql`):
   - `id` (`BIGINT AUTO_INCREMENT PRIMARY KEY`)
   - `stay_id` (`BIGINT NOT NULL`, FK -> `stays(id)`)
   - `old_check_in_date` (`DATE NOT NULL`)
   - `new_check_in_date` (`DATE NOT NULL`)
   - `notice_days` (`INT NOT NULL`)
   - `fee` (`INT NOT NULL`)
   - `performed_at` (`DATE NOT NULL` — ghi nhận ngày thực hiện `TODAY` hoặc timestamp phù hợp)

---

## 3. Đặc tả nghiệp vụ & Trường hợp biên

### Vấn đề 1: Quản lý đơn lưu trú cốt lõi
1. **Xem danh sách & Lọc (`GET /api/stays?petName=&status=`)**:
   - Sắp xếp tăng dần theo `id`.
   - `petName`: cắt khoảng trắng thừa hai đầu (`trim()`), tìm gần đúng không phân biệt hoa/thường (VD: `" milo "` tìm được `"Milo"`). Nếu rỗng/không truyền -> không lọc theo tên.
   - `status`: không truyền hoặc rỗng -> tất cả trạng thái. Nếu truyền giá trị khác `BOOKED`, `CANCELLED`, `COMPLETED` -> trả **`400`** `{"error": "..."}`.
2. **Tạo đơn mới (`POST /api/stays`)**:
   - Đầu vào: `petName` (không rỗng), `ownerName` (không rỗng), `kennelType` (`SMALL` hoặc `LARGE`), `checkInDate` (`YYYY-MM-DD`), `nights` (số nguyên `1..30`).
   - Trường hợp biên trả **`400`**:
     - Thiếu/rỗng `petName`, `ownerName`, `kennelType` sai giá trị.
     - `checkInDate` sai định dạng hoặc ngày lịch không tồn tại (VD: `2026-02-31`).
     - `checkInDate < TODAY`.
     - `nights < 1` hoặc `nights > 30` (hoặc không phải số nguyên).
   - Trường hợp biên trả **`409`**:
     - Ngày `checkInDate` đã có đủ `4` đơn `BOOKED` cùng `kennelType` (VD: tạo `SMALL` vào `2026-12-26`). `SMALL` và `LARGE` tính riêng.
   - Thành công (**`201`**): `totalPrice = pricePerNight * nights`, `status = BOOKED`, `rescheduleCount = 0`, `totalFee = 0`, `discount = 0`.
3. **Huỷ đơn (`POST /api/stays/{id}/cancel`)**:
   - Không tìm thấy `id` -> **`404`**.
   - Trạng thái hiện tại là `CANCELLED` hoặc `COMPLETED` -> **`409`**.
   - Thành công (**`200`**): Không xoá bản ghi, cập nhật `status = CANCELLED`, trả về đơn đã cập nhật.

### Vấn đề 2: Đổi ngày nhận chuồng có tính phí & Lưu lịch sử
- **Endpoint**:
  - Đổi lịch: `POST /api/stays/{id}/reschedule` (body: `{ "newCheckInDate": "YYYY-MM-DD" }`)
  - Xem lịch sử: `GET /api/stays/{id}/reschedules` (trả `404` nếu `id` không tồn tại; trả danh sách lịch sử đổi của đơn).
- **Quy tắc kiểm tra & thứ tự ưu tiên**:
  1. Không tìm thấy đơn -> **`404`**.
  2. Đơn không ở trạng thái `BOOKED` (`CANCELLED` hoặc `COMPLETED`) -> **`409`**.
  3. Kiểm tra `newCheckInDate`: thiếu/rỗng, sai `YYYY-MM-DD`, ngày lịch không hợp lệ, `newCheckInDate.equals(oldCheckInDate)`, hoặc `newCheckInDate < TODAY` -> **`400`**.
  4. Kiểm tra `noticeDays = ChronoUnit.DAYS.between(TODAY, oldCheckInDate)`: nếu `noticeDays < 0` (đã quá ngày nhận chuồng cũ) -> **`409`**.
  5. Kiểm tra số lần đổi: nếu `rescheduleCount >= 2` (lần thứ 3) -> **`409`**.
  6. Kiểm tra sức chứa ngày mới: số đơn `BOOKED` có `(checkInDate = newCheckInDate, kennelType = stay.kennelType)` đã `>= 4` -> **`409`**.
- **Tính phí đổi lịch**:
  - `noticeDays >= 3`: `fee = 0`
  - `noticeDays == 1 || noticeDays == 2`: `fee = Math.round(totalPrice * 0.15)`
  - `noticeDays == 0`: `fee = Math.round(totalPrice * 0.30)`
- **Kết quả trả về (`200`)**:
  - Cập nhật `checkInDate`, `rescheduleCount + 1`, `totalFee + fee`, lưu bản ghi vào `reschedule_logs`.
  - Phản hồi gồm: đơn đã cập nhật (`stay`), phí lần đổi vừa thực hiện (`fee`), và danh sách lịch sử đổi (`history`).

### Vấn đề 3: Hoàn tất đơn (mã ưu đãi) & Báo cáo theo ngày
1. **Hoàn tất đơn (`POST /api/stays/{id}/complete`)** (body tùy chọn `{ "loyaltyCode": "..." }`):
   - Không tìm thấy đơn -> **`404`**.
   - Đơn không ở trạng thái `BOOKED` (`CANCELLED` hoặc `COMPLETED`) -> **`409`**.
   - Kiểm tra `loyaltyCode`:
     - Không nhập / `null` / chuỗi trắng -> `discount = 0`, `loyaltyCode = null`.
     - Trim chuỗi; nếu bằng `"PAW10"`:
       - Nếu `nights >= 2`: `discount = Math.min(100000, Math.round(totalPrice * 0.10))`.
       - Nếu `nights < 2`: trả **`400`**.
     - Nếu khác `"PAW10"` (mã không hợp lệ): trả **`400`**.
   - Tính `finalAmount = totalPrice + totalFee - discount`, đổi `status = COMPLETED`.
   - Sau khi `COMPLETED`, mọi yêu cầu đổi lịch hoặc huỷ đơn đều trả **`409`**.
2. **Báo cáo công suất & doanh thu theo ngày (`GET /api/reports/daily?date=YYYY-MM-DD`)**:
   - Thiếu `date`, rỗng, sai định dạng `YYYY-MM-DD` hoặc ngày không hợp lệ -> **`400`**.
   - Trả về (**`200`**):
     - Công suất `BOOKED` trong ngày `date` (tách riêng `SMALL` và `LARGE`: `used`, `available = max(0, 4 - used)`, `capacity = 4`).
     - Thống kê các đơn `COMPLETED` có `checkInDate == date`:
       - `completedCount` (số đơn hoàn tất)
       - `grossRevenue` (tổng `totalPrice`)
       - `totalRescheduleFee` (tổng `totalFee`)
       - `totalDiscount` (tổng `discount`)
       - `netRevenue` (tổng `finalAmount`)

---

## 4. Phạm vi KHÔNG làm (Out of Scope)
- Không xây dựng hệ thống đăng nhập, phân quyền tài khoản hay JWT.
- Không tích hợp cổng thanh toán trực tuyến hoặc gửi email/SMS.
- Không hỗ trợ huỷ/xoá vật lý bản ghi đơn lưu trú trong MySQL.
- Không thay đổi cấu hình mặc định `PAWCARE_TODAY=2026-12-20` hay chỉnh sửa tệp `sample-agent.diff`.
- Không tự ý thay đổi đơn giá chuồng (`SMALL = 200.000`, `LARGE = 250.000`) hoặc giới hạn sức chứa (`4` chuồng/loại/ngày).

