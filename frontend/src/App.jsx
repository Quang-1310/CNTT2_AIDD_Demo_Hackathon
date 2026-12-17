import { useEffect, useState } from "react";

const INITIAL_FORM = {
  petName: "",
  ownerName: "",
  kennelType: "SMALL",
  checkInDate: "2026-12-24",
  nights: 2,
};

export default function App() {
  const [today, setToday] = useState("...");
  const [stays, setStays] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [statusFilter, setStatusFilter] = useState("");
  const [petNameFilter, setPetNameFilter] = useState("");
  const [reportDate, setReportDate] = useState("2026-12-26");
  const [dailyReport, setDailyReport] = useState(null);
  const [banner, setBanner] = useState(null);
  const [loading, setLoading] = useState(false);

  const [rescheduleTarget, setRescheduleTarget] = useState(null);
  const [newCheckInDate, setNewCheckInDate] = useState("");
  const [historyStay, setHistoryStay] = useState(null);
  const [rescheduleHistory, setRescheduleHistory] = useState([]);

  const [completeTarget, setCompleteTarget] = useState(null);
  const [loyaltyCode, setLoyaltyCode] = useState("");

  async function fetchStays(petName = petNameFilter, status = statusFilter) {
    setLoading(true);
    try {
      const params = new URLSearchParams();
      if (petName.trim()) {
        params.set("petName", petName);
      }
      if (status) {
        params.set("status", status);
      }
      const query = params.toString();
      const res = await fetch(query ? `/api/stays?${query}` : "/api/stays");
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Không thể tải danh sách đơn." });
        return;
      }
      setStays(data);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối tới Backend khi tải danh sách đơn." });
    } finally {
      setLoading(false);
    }
  }

  async function fetchDailyReport(date = reportDate, silent = false) {
    if (!silent) {
      setBanner(null);
    }
    try {
      const res = await fetch(`/api/reports/daily?date=${encodeURIComponent(date)}`);
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Không thể tải báo cáo theo ngày." });
        return;
      }
      setDailyReport(data);
    } catch {
      if (!silent) {
        setBanner({ type: "err", text: "Lỗi kết nối tới Backend khi tải báo cáo ngày." });
      }
    }
  }

  useEffect(() => {
    fetch("/api/health")
      .then((res) => res.json())
      .then((data) => setToday(data.today || "2026-12-20"))
      .catch(() => setBanner({ type: "err", text: "Chưa kết nối được Backend tại cổng 8080." }));
    fetchStays("", "");
    fetchDailyReport("2026-12-26", true);
  }, []);

  async function handleCreateStay(e) {
    e.preventDefault();
    setBanner(null);
    try {
      const res = await fetch("/api/stays", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          petName: form.petName,
          ownerName: form.ownerName,
          kennelType: form.kennelType,
          checkInDate: form.checkInDate,
          nights: Number(form.nights),
        }),
      });
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Tạo đơn lưu trú thất bại." });
        return;
      }
      setBanner({
        type: "ok",
        text: `Đã tạo đơn #${data.id} cho ${data.petName} (${data.totalPrice.toLocaleString("vi-VN")} VND).`,
      });
      setForm(INITIAL_FORM);
      await fetchStays();
      await fetchDailyReport(reportDate, true);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối tới Backend khi tạo đơn." });
    }
  }

  async function handleCancelStay(id) {
    setBanner(null);
    try {
      const res = await fetch(`/api/stays/${id}/cancel`, { method: "POST" });
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Huỷ đơn thất bại." });
        return;
      }
      setBanner({ type: "ok", text: `Đã huỷ đơn #${data.id} (${data.petName}).` });
      if (rescheduleTarget?.id === id) {
        setRescheduleTarget(null);
      }
      if (completeTarget?.id === id) {
        setCompleteTarget(null);
      }
      await fetchStays();
      await fetchDailyReport(reportDate, true);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối tới Backend khi huỷ đơn." });
    }
  }

  function openReschedulePanel(stay) {
    setBanner(null);
    setCompleteTarget(null);
    setRescheduleTarget(stay);
    setNewCheckInDate(stay.checkInDate);
  }

  async function handleRescheduleSubmit(e) {
    e.preventDefault();
    if (!rescheduleTarget) {
      return;
    }
    setBanner(null);
    try {
      const res = await fetch(`/api/stays/${rescheduleTarget.id}/reschedule`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ newCheckInDate }),
      });
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Đổi ngày nhận chuồng thất bại." });
        return;
      }
      setBanner({
        type: "ok",
        text: `Đã đổi ngày đơn #${data.stay.id} sang ${data.stay.checkInDate}. Phí lần đổi này: ${data.fee.toLocaleString("vi-VN")} VND.`,
      });
      setRescheduleTarget(null);
      setHistoryStay(data.stay);
      setRescheduleHistory(data.history || []);
      await fetchStays();
      await fetchDailyReport(reportDate, true);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối tới Backend khi đổi ngày nhận chuồng." });
    }
  }

  function openCompletePanel(stay) {
    setBanner(null);
    setRescheduleTarget(null);
    setCompleteTarget(stay);
    setLoyaltyCode("");
  }

  async function handleCompleteSubmit(e) {
    e.preventDefault();
    if (!completeTarget) {
      return;
    }
    setBanner(null);
    try {
      const res = await fetch(`/api/stays/${completeTarget.id}/complete`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ loyaltyCode }),
      });
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Hoàn tất đơn thất bại." });
        return;
      }
      setBanner({
        type: "ok",
        text: `Đã hoàn tất đơn #${data.id} (${data.petName}). Giảm giá: ${(data.discount || 0).toLocaleString("vi-VN")} VND | Thực thu: ${(data.finalAmount || 0).toLocaleString("vi-VN")} VND.`,
      });
      setCompleteTarget(null);
      setLoyaltyCode("");
      await fetchStays();
      await fetchDailyReport(reportDate, true);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối tới Backend khi hoàn tất đơn." });
    }
  }

  async function handleViewHistory(stay) {
    setBanner(null);
    try {
      const res = await fetch(`/api/stays/${stay.id}/reschedules`);
      const data = await res.json();
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Không thể tải lịch sử đổi lịch." });
        return;
      }
      setHistoryStay(stay);
      setRescheduleHistory(data);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối tới Backend khi tải lịch sử đổi lịch." });
    }
  }

  return (
    <div>
      <h1>PawCare - Quản lý lịch lưu trú thú cưng</h1>
      <div className="meta">Ngày hệ thống (TODAY): {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn lưu trú mới</h3>
        <form className="form-grid" onSubmit={handleCreateStay}>
          <input
            placeholder="Tên thú cưng"
            value={form.petName}
            onChange={(e) => setForm({ ...form, petName: e.target.value })}
            required
          />
          <input
            placeholder="Tên chủ nuôi"
            value={form.ownerName}
            onChange={(e) => setForm({ ...form, ownerName: e.target.value })}
            required
          />
          <select
            value={form.kennelType}
            onChange={(e) => setForm({ ...form, kennelType: e.target.value })}
          >
            <option value="SMALL">Chuồng SMALL (200.000/đêm)</option>
            <option value="LARGE">Chuồng LARGE (250.000/đêm)</option>
          </select>
          <input
            type="date"
            value={form.checkInDate}
            onChange={(e) => setForm({ ...form, checkInDate: e.target.value })}
            required
          />
          <input
            type="number"
            min="1"
            max="30"
            value={form.nights}
            onChange={(e) => setForm({ ...form, nights: e.target.value })}
            required
          />
          <button type="submit">Đặt lịch</button>
        </form>
      </div>

      <div className="card">
        <h3>Danh sách đơn lưu trú</h3>
        <div className="filter-row">
          <input
            placeholder="Tìm theo tên thú cưng..."
            value={petNameFilter}
            onChange={(e) => setPetNameFilter(e.target.value)}
          />
          <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            <option value="BOOKED">BOOKED</option>
            <option value="CANCELLED">CANCELLED</option>
            <option value="COMPLETED">COMPLETED</option>
          </select>
          <button type="button" onClick={() => fetchStays(petNameFilter, statusFilter)}>
            {loading ? "Đang tải..." : "Lọc"}
          </button>
        </div>

        <table>
          <thead>
            <tr>
              <th>ID</th>
              <th>Thú cưng</th>
              <th>Chủ nuôi</th>
              <th>Chuồng</th>
              <th>Ngày nhận</th>
              <th>Số đêm</th>
              <th>Tổng tiền</th>
              <th>Phí đổi</th>
              <th>Số lần đổi</th>
              <th>Giảm giá</th>
              <th>Thực thu</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {stays.length === 0 ? (
              <tr>
                <td colSpan="13">Không có đơn lưu trú phù hợp.</td>
              </tr>
            ) : (
              stays.map((stay) => (
                <tr key={stay.id}>
                  <td>{stay.id}</td>
                  <td>{stay.petName}</td>
                  <td>{stay.ownerName}</td>
                  <td>{stay.kennelType}</td>
                  <td>{stay.checkInDate}</td>
                  <td>{stay.nights}</td>
                  <td>{stay.totalPrice}</td>
                  <td>{stay.totalFee || 0}</td>
                  <td>{stay.rescheduleCount || 0}</td>
                  <td>{stay.discount || 0}</td>
                  <td>{stay.finalAmount ?? "-"}</td>
                  <td>{stay.status}</td>
                  <td>
                    {stay.status === "BOOKED" && (
                      <>
                        <button
                          type="button"
                          className="secondary"
                          onClick={() => openReschedulePanel(stay)}
                        >
                          Đổi lịch
                        </button>
                        <button
                          type="button"
                          className="secondary"
                          onClick={() => openCompletePanel(stay)}
                        >
                          Hoàn tất
                        </button>
                        <button
                          type="button"
                          className="secondary"
                          onClick={() => handleCancelStay(stay.id)}
                        >
                          Huỷ đơn
                        </button>
                      </>
                    )}
                    <button
                      type="button"
                      className="secondary"
                      onClick={() => handleViewHistory(stay)}
                    >
                      Lịch sử
                    </button>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {rescheduleTarget && (
        <div className="card">
          <h3>
            Đổi ngày nhận chuồng – Đơn #{rescheduleTarget.id} ({rescheduleTarget.petName})
          </h3>
          <p className="meta">
            Ngày nhận hiện tại: {rescheduleTarget.checkInDate} | Loại chuồng:{" "}
            {rescheduleTarget.kennelType} | Đã đổi: {rescheduleTarget.rescheduleCount || 0}/2 lần
          </p>
          <form className="filter-row" onSubmit={handleRescheduleSubmit}>
            <input
              type="date"
              value={newCheckInDate}
              onChange={(e) => setNewCheckInDate(e.target.value)}
              required
            />
            <button type="submit">Xác nhận đổi ngày</button>
            <button
              type="button"
              className="secondary"
              onClick={() => setRescheduleTarget(null)}
            >
              Đóng
            </button>
          </form>
        </div>
      )}

      {completeTarget && (
        <div className="card">
          <h3>
            Hoàn tất đơn & thanh toán – Đơn #{completeTarget.id} ({completeTarget.petName})
          </h3>
          <p className="meta">
            Số đêm: {completeTarget.nights} | Tiền gốc: {completeTarget.totalPrice} VND | Phí đổi
            lịch: {completeTarget.totalFee || 0} VND
          </p>
          <form className="filter-row" onSubmit={handleCompleteSubmit}>
            <input
              placeholder="Mã ưu đãi (tuỳ chọn, VD: PAW10)"
              value={loyaltyCode}
              onChange={(e) => setLoyaltyCode(e.target.value)}
            />
            <button type="submit">Xác nhận hoàn tất</button>
            <button
              type="button"
              className="secondary"
              onClick={() => setCompleteTarget(null)}
            >
              Đóng
            </button>
          </form>
        </div>
      )}

      {historyStay && (
        <div className="card">
          <h3>
            Lịch sử đổi lịch – Đơn #{historyStay.id} ({historyStay.petName})
          </h3>
          {rescheduleHistory.length === 0 ? (
            <p className="meta">Đơn này chưa có lịch sử đổi ngày nhận chuồng.</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Lần</th>
                  <th>Ngày cũ</th>
                  <th>Ngày mới</th>
                  <th>Số ngày báo trước</th>
                  <th>Phí (VND)</th>
                  <th>Ngày thực hiện</th>
                </tr>
              </thead>
              <tbody>
                {rescheduleHistory.map((item, idx) => (
                  <tr key={item.id}>
                    <td>{idx + 1}</td>
                    <td>{item.oldCheckInDate}</td>
                    <td>{item.newCheckInDate}</td>
                    <td>{item.noticeDays}</td>
                    <td>{item.fee}</td>
                    <td>{item.performedAt}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          <div style={{ marginTop: "10px" }}>
            <button type="button" className="secondary" onClick={() => setHistoryStay(null)}>
              Đóng lịch sử
            </button>
          </div>
        </div>
      )}

      <div className="card">
        <h3>Báo cáo công suất và doanh thu theo ngày</h3>
        <div className="filter-row">
          <input type="date" value={reportDate} onChange={(e) => setReportDate(e.target.value)} />
          <button type="button" onClick={() => fetchDailyReport(reportDate)}>
            Xem báo cáo
          </button>
        </div>

        {dailyReport && (
          <div>
            <p className="meta">Ngày báo cáo: {dailyReport.date}</p>
            <table>
              <thead>
                <tr>
                  <th>Chỉ số</th>
                  <th>Giá trị</th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td>Công suất chuồng SMALL (BOOKED)</td>
                  <td>
                    Đã dùng {dailyReport.smallCapacity.used} / {dailyReport.smallCapacity.capacity}{" "}
                    (Còn trống {dailyReport.smallCapacity.available})
                  </td>
                </tr>
                <tr>
                  <td>Công suất chuồng LARGE (BOOKED)</td>
                  <td>
                    Đã dùng {dailyReport.largeCapacity.used} / {dailyReport.largeCapacity.capacity}{" "}
                    (Còn trống {dailyReport.largeCapacity.available})
                  </td>
                </tr>
                <tr>
                  <td>Số đơn COMPLETED (ngày nhận {dailyReport.date})</td>
                  <td>{dailyReport.completedCount}</td>
                </tr>
                <tr>
                  <td>Doanh thu gốc (tổng totalPrice)</td>
                  <td>{dailyReport.grossRevenue.toLocaleString("vi-VN")} VND</td>
                </tr>
                <tr>
                  <td>Tổng phí đổi lịch (tổng totalFee)</td>
                  <td>{dailyReport.totalRescheduleFee.toLocaleString("vi-VN")} VND</td>
                </tr>
                <tr>
                  <td>Tổng giảm giá (tổng discount)</td>
                  <td>{dailyReport.totalDiscount.toLocaleString("vi-VN")} VND</td>
                </tr>
                <tr>
                  <td>Doanh thu thực thu (tổng finalAmount)</td>
                  <td>{dailyReport.netRevenue.toLocaleString("vi-VN")} VND</td>
                </tr>
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
