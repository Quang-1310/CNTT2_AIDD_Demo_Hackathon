# Kế hoạch triển khai theo từng chặng (PawCare Clinic)

Mỗi bước dưới đây đều có đầu ra cụ thể và tiêu chí kiểm chứng thực tế trước khi chuyển bước tiếp theo.

## Chặng 0: Môi trường & Commit gốc (Đã hoàn tất)
- Commit gốc hiện có tại `pawcare-clinic`: `f509f00 base project`.
- DB `pawcare_db` đã nạp từ `database/init.sql` (9 đơn mẫu).
- Backend (`8080`) và Frontend (`5173`) khởi chạy thông suốt, `/api/health` trả `{"ok":true,"today":"2026-12-20"}`.

## Chặng 1: Tài liệu quy ước, đặc tả & kế hoạch
- **Công việc**:
  1. Tạo `AGENTS.md` (quy ước kiến trúc, quy tắc code, bảo mật `.env`, format lỗi).
  2. Tạo `docs/spec.md` (mô hình DB mở rộng, đặc tả API, danh sách trường hợp biên & phạm vi không làm).
  3. Tạo `docs/plan.md` (kế hoạch chia nhỏ theo bước kiểm chứng).
- **Kiểm chứng**:
  - Đối chiếu đủ 3 tệp tài liệu, khôi phục `.env.example` nếu bị chỉnh nhầm, `git status` không dính `.env`.
  - Tạo **Commit #1**.

## Chặng 2: Vấn đề 1 – Quản lý đơn lưu trú cốt lõi (BE + DB + FE)
- **Công việc**:
  1. Tạo `KennelType`, `StayStatus`, entity `Stay`, `StayRepository`, `GlobalExceptionHandler` (`400`/`404`/`409`).
  2. Cài đặt `StayService` và `StayController`: danh sách/lọc (`GET /api/stays`), tạo đơn (`POST /api/stays`), huỷ đơn (`POST /api/stays/{id}/cancel`).
  3. Ghép nối React UI (`App.jsx`) cho lọc danh sách, tạo đơn và huỷ đơn.
- **Kiểm chứng**:
  - Test `GET /api/stays?petName=%20milo%20` tìm thấy `Milo`; `status=INVALID` -> `400`.
  - Test `POST /api/stays` ngày `2026-02-31`, ngày `< 2026-12-20`, `nights=31` -> `400`; tạo `SMALL` ngày `2026-12-26` -> `409`; tạo `LARGE` ngày `2026-12-26` -> `201`.
  - Test huỷ đơn `BOOKED` -> `200` (`CANCELLED`); huỷ lại đơn đó -> `409`; id không tồn tại -> `404`.
  - Ghi nhận kết quả thực tế và tạo **Commit #2**.

## Chặng 3: Vấn đề 2 – Đổi ngày nhận chuồng & Lịch sử đổi lịch (BE + DB + FE)
- **Công việc**:
  1. Tạo entity `RescheduleLog`, `RescheduleLogRepository`, mở rộng `Stay` (`rescheduleCount`, `totalFee`).
  2. Cài đặt API `POST /api/stays/{id}/reschedule` và `GET /api/stays/{id}/reschedules`.
  3. Ghép nối React UI: thao tác đổi ngày nhận chuồng, hiển thị phí phát sinh và hộp thoại/bảng xem lịch sử đổi lịch.
- **Kiểm chứng**:
  - Test đổi phí `0%` (`>= 3` ngày), `15%` (`1–2` ngày), `30%` (`0` ngày, đơn `#3` ngày `2026-12-20`).
  - Test chặn lần đổi thứ 3 (`409`), chặn đổi sang `2026-12-26` với chuồng `SMALL` đã đủ 4 đơn (`409`), chặn ngày sai/trùng ngày cũ/quá khứ (`400`), chặn đơn đã huỷ/hoàn tất (`409`).
  - Kiểm tra reload trình duyệt vẫn giữ `totalFee`, `rescheduleCount` và chi tiết lịch sử từ MySQL.
  - Ghi nhận kết quả thực tế và tạo **Commit #3**.

## Chặng 4: Vấn đề 3 – Hoàn tất đơn (`PAW10`) & Báo cáo ngày (BE + DB + FE)
- **Công việc**:
  1. Mở rộng `Stay` (`loyaltyCode`, `discount`, `finalAmount`), cài đặt `POST /api/stays/{id}/complete`.
  2. Cài đặt `GET /api/reports/daily?date=YYYY-MM-DD`.
  3. Ghép nối React UI: hoàn tất đơn kèm nhập `loyaltyCode` và màn hình báo cáo công suất/doanh thu ngày.
- **Kiểm chứng**:
  - Test hoàn tất đơn `#2` (`Bong`, 3 đêm) với `PAW10` -> giảm 10% (`60.000`), kiểm tra công thức `finalAmount = totalPrice + totalFee - discount`.
  - Test từ chối mã sai hoặc dùng `PAW10` cho đơn 1 đêm (`400`); test đổi/huỷ đơn `COMPLETED` (`409`).
  - Test báo cáo ngày `2026-12-26` và `2026-12-29` (hoặc ngày có đơn vừa hoàn tất) khớp số liệu DB; thiếu/sai định dạng ngày -> `400`.
  - Ghi nhận kết quả thực tế và tạo **Commit #4**.

## Chặng 5: Vấn đề 4 – Phản biện `sample-agent.diff`
- **Công việc**:
  1. Đọc kỹ `../sample-agent.diff` (tuyệt đối không sửa tệp này).
  2. Chỉ ra 3 lỗi nghiêm trọng (vị trí mã lỗi, hậu quả thực tế, cách sửa đúng) và điền vào bảng mục 5 của `../submission.md`.

## Chặng 6: Tổng kiểm tra, hoàn thiện bằng chứng & bàn giao GitHub
- **Công việc**:
  1. Nạp lại `database/init.sql` khi cần bộ 9 đơn sạch, chạy lại kiểm chứng toàn bộ ca thành công & ca biên Vấn đề 1–3, dán đầu vào & kết quả thật vào `../submission.md`.
  2. Chạy `npm run build` ở `frontend/` (đảm bảo exit code `0`) và kiểm tra thao tác trình duyệt không lỗi console.
  3. Rà soát `git log --oneline`, `git diff --stat`, `git status` đảm bảo không lộ `.env` hay file build/node_modules.
  4. Tạo **Commit #5** và đẩy lên GitHub theo đúng tên repository yêu cầu (`CNTT2_AIDD_Hackathon01`).

