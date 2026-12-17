# PHIẾU NỘP BÀI – HACKATHON 01 (150 PHÚT)

- **Mã đề:** 01
- **Họ và tên:** Hoàng Minh Quang
- **Lớp:** CNTT2
- **Link repository GitHub:** https://github.com/Quang-1310/CNTT2_AIDD_Demo_Hackathon
- **Hệ điều hành:** (Windows / macOS) Windows
- **Phiên bản Java, Gradle, Node:** Java 17.0.16, Gradle 8.14.3, Node 22.18.0

## 1. Tóm tắt quy trình AI-Driven và tài liệu trong repository

- [AGENTS.md](AGENTS.md) quy định ngày nghiệp vụ, xử lý lỗi, cách dùng transaction và cách bảo vệ tệp bí mật.
- [implementation-plan.md](implementation-plan.md) mô tả hợp đồng API, dữ liệu, ca biên, các mốc kiểm chứng và cách chạy lại.
- Bộ khung được chốt ở commit `5a4ecfe`. Các ca thay đổi dữ liệu chạy qua Vite trên MySQL80 8.0.44, schema `pawcare_verification`, bắt đầu với 9 đơn mẫu và `TODAY=2026-12-20`. Sau kiểm tra, ứng dụng kết nối `pawcare_db`.

## 2. Bằng chứng chạy thật – Quản lý đơn cốt lõi

| Yêu cầu gửi tới `/api` | Kết quả quan sát được |
| --- | --- |
| `GET /stays` khi vừa nạp mẫu | 200, ID theo thứ tự `[1,2,3,4,5,6,7,8,9]` |
| `GET /stays?petName=%20miLO%20&status=BOOKED` và `GET /stays?petName=IL` | Cả hai trả 200, chỉ có Milo |
| `GET /stays?status=PENDING` hoặc `?status=` | 400, JSON báo chỉ chấp nhận BOOKED, CANCELLED hoặc COMPLETED |
| `POST /stays` với `{"petName":" QA Base ","ownerName":"Nguyen QA","kennelType":"LARGE","checkInDate":"2026-12-24","nights":2}` | 201, đơn #10, tên `QA Base`, `totalPrice=500000`, `status=BOOKED` |
| Tạo đơn với ngày `2026-02-31`, `2026-12-2` hoặc `2026-12-19` | Cả ba trả 400, thông báo ngày không hợp lệ hoặc trước TODAY |
| Tạo đơn với tên chỉ có dấu cách, chuồng MEDIUM hoặc `nights` lần lượt là `1.5`, `"2"`, `0`, `31` | 400 cho từng ca |
| Tạo đơn SMALL ngày `2026-12-26`, 2 đêm | 409, báo chuồng SMALL đã đầy |
| Gửi đồng thời 8 yêu cầu tạo SMALL ngày `2027-01-11`, 1 đêm mỗi đơn | 4 phản hồi 201, 4 phản hồi 409. MySQL đếm đúng 4 dòng BOOKED loại SMALL cho ngày này |
| `POST /stays/10/cancel` rồi `GET /stays?petName=QA+Base&status=CANCELLED` | Cả hai trả 200. MySQL vẫn có dòng #10, trạng thái CANCELLED |
| Huỷ lại #10, huỷ #5 đã COMPLETED, huỷ #999999 | Lần lượt 409, 409, 404 |

## 3. Bằng chứng chạy thật – Đổi ngày nhận chuồng và lịch sử

| Yêu cầu | Kết quả quan sát được |
| --- | --- |
| `POST /api/stays/1/reschedule` với `{"newDate":"2026-12-27"}`, rồi đổi tiếp sang `2026-12-28` | Cả hai trả 200. Báo trước 5 và 7 ngày, mỗi lần phí 0, sau lần 2 có hai dòng lịch sử |
| Đổi #1 lần 3 sang `2026-12-29` | 409, báo đã đổi đủ hai lần |
| Đổi #2 từ `2026-12-22` sang `2026-12-29` | 200, báo trước 2 ngày, phí và tổng phí đều 90.000 VND |
| Đổi #3 LARGE từ `2026-12-20` sang `2026-12-26` khi SMALL đã kín | 200, báo trước 0 ngày, phí 150.000 VND |
| Đổi #1 SMALL sang `2026-12-26` khi SMALL đã kín, trước các lần đổi thành công | 409, báo đầy chuồng SMALL |
| Đổi #1 sang ngày cũ `2026-12-25`, ngày quá khứ `2026-12-19`, hoặc ngày sai `2026-02-31` | 400 cho từng ca |
| Đổi #4 CANCELLED, đổi ID #999999, đổi #15 BOOKED đã qua ngày nhận `2026-12-19` | Lần lượt 409, 404, 409 |
| `GET /api/stays/2/history` trong yêu cầu mới | 200, có dòng `oldDate=2026-12-22`, `newDate=2026-12-29`, `daysBefore=2`, `fee=90000`, `performedOn=2026-12-20`. Truy vấn bảng `reschedule_logs` trả cùng giá trị |

## 4. Bằng chứng chạy thật – Hoàn tất đơn và báo cáo theo ngày

| Yêu cầu | Kết quả quan sát được |
| --- | --- |
| `POST /api/stays/2/complete` với `{"loyaltyCode":"PAW10"}` sau khi đổi ngày | 200, COMPLETED, giá gốc 600.000, phí 90.000, giảm 60.000, thực thu 630.000 VND. MySQL lưu `discount=60000` và `final_amount=630000` |
| Hoàn tất #2 với `PAW90` trước khi thanh toán, hoặc #6 (1 đêm) với `PAW10` | Cả hai trả 400 |
| Hoàn tất #16 (30 đêm SMALL) với `PAW10`, hoặc #17 (1 đêm LARGE) không gửi mã | Cả hai trả 200. #16 giảm 100.000, thực thu 5.900.000. #17 giảm 0, thực thu 250.000 VND |
| Hoàn tất lại, huỷ, hoặc đổi #2 sau khi hoàn tất | Cả ba trả 409 |
| `GET /api/reports/daily?date=2026-12-29` | 200, SMALL và LARGE đều đã đặt 0/còn 4. 1 đơn hoàn tất, giá gốc 600.000, phí 90.000, giảm 60.000, thực thu 630.000 VND |
| `GET /api/reports/daily?date=2026-12-26` | 200, SMALL đã đặt 4/còn 0, LARGE đã đặt 1/còn 3. Số đơn hoàn tất và các khoản doanh thu đều bằng 0 |
| `GET /api/reports/daily?date=2026-12-15` | 200, 1 đơn hoàn tất từ bộ mẫu cũ, giá gốc và thực thu đều 500.000 VND |
| Gọi báo cáo thiếu `date` hoặc với `date=2026-02-31` | Cả hai trả 400 |

## 5. Phản biện mã agent – `sample-agent.diff`

| STT | Vị trí và đoạn mã lỗi | Hậu quả khi chạy thực tế | Cách sửa đúng |
| --- | --- | --- | --- |
| 1 | `cancelStay`, dòng 8–12. Diff xoá điều kiện `stay.getStatus() != StayStatus.BOOKED` rồi vẫn gọi `setStatus(CANCELLED)`. | Huỷ lần hai báo thành công. Đơn đã thanh toán bị đổi từ COMPLETED sang CANCELLED và bị loại khỏi báo cáo doanh thu. | Chỉ cho phép BOOKED chuyển sang CANCELLED trong transaction. Trả 409 cho CANCELLED/COMPLETED, 404 nếu không tìm thấy và giữ nguyên dòng. |
| 2 | `rescheduleStay`, dòng 27. `countByCheckInDateAndStatus(newDate, BOOKED)` bỏ qua loại chuồng. | Bốn đơn SMALL ngày 26/12 làm đơn LARGE bị từ chối dù chuồng LARGE còn chỗ. Các đơn thuộc hai loại bị cộng vào cùng một giới hạn. | Đếm theo ngày nhận mới, `stay.getKennelType()` và BOOKED. Kiểm tra và ghi trong cùng transaction có khoá để bảo đảm giới hạn khi có yêu cầu đồng thời. |
| 3 | `rescheduleStay`, dòng 17 và 32–41. Công thức phí lấy khoảng cách giữa ngày cũ và ngày mới. Hàm cập nhật đơn rồi trả `List.of()` cho lịch sử. | Đổi #2 từ 22/12 sang 29/12 bị tính 0 VND thay vì 90.000 VND. Nhánh phí 30% tương ứng với việc chọn lại ngày cũ. Bản ghi không đủ để đối soát sau khi tải lại, còn ngày trùng hoặc ngày trước TODAY vẫn có thể lọt qua. | Tính `DAYS.between(today, oldDate)`. Từ chối ngày mới trùng hoặc trước TODAY bằng 400, từ chối đơn đã quá ngày cũ bằng 409. Tính phí 0%/15%/30% theo quy tắc và lưu từng lần đổi cùng giao dịch cập nhật đơn, sau đó trả lịch sử đã lưu. |

## 6. Rà soát thay đổi, build React và lịch sử Git

53 kiểm tra HTTP đã qua, gồm đối chiếu kết quả với MySQL. Trên Chrome, tạo `QA Chrome` (đơn #18), lọc bằng ` qa chrome `, đổi ngày 24/12 → 30/12 với phí 0 và hoàn tất với `PAW10`. Giao diện báo giảm 40.000 và thực thu 360.000 VND. Báo cáo ngày 30/12 hiển thị giá gốc 400.000, giảm 40.000 và thực thu 360.000 VND. Huỷ Milo #1 trong schema kiểm thử trả về trạng thái CANCELLED. Sau khi tải lại, lịch sử #18 vẫn hiển thị ngày cũ và mới. Chrome DevTools hiển thị `No errors`.

`gradle --offline --no-daemon --no-watch-fs bootJar test` trả `BUILD SUCCESSFUL`. Task `test` báo `NO-SOURCE`. Các kiểm tra nghiệp vụ ở trên chạy qua API và MySQL, với thao tác React được kiểm tra riêng trên Chrome.

```text
npm run build
vite v5.4.21 building for production...
✓ 31 modules transformed.
dist/index.html                   0.42 kB │ gzip:  0.29 kB
dist/assets/index-1qJTpgWN.css    1.58 kB │ gzip:  0.71 kB
dist/assets/index-CfiB_A5p.js    152.21 kB │ gzip: 48.89 kB
✓ built in 861ms

git log --oneline (các commit trước khi chốt phiếu)
b142a12 feat: connect PawCare React workflows to APIs
a7ec118 feat: implement MySQL booking and daily report APIs
84b752f docs: specify PawCare requirements and verification plan
5a4ecfe chore: record original PawCare starter kit

git diff --stat 5a4ecfe b142a12
17 files changed, 990 insertions(+), 121 deletions(-)
```

Phạm vi diff gồm API, model, repository, service, SQL, React, CSS và tài liệu quy trình. `sample-agent.diff` giữ nguyên. Git bỏ qua `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/` và `frontend/dist/`. `git status --short` sau commit phiếu không in dòng nào.

Kiểm tra bàn giao qua Vite trả HTTP 200 và 9 đơn mẫu từ `pawcare_db`. Milo và Bong vẫn BOOKED. Báo cáo ngày 26/12 trên dữ liệu bàn giao cho thấy SMALL đã đặt 4, LARGE đã đặt 0.