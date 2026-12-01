import { useCallback, useEffect, useState, type CSSProperties, type ReactNode } from "react";
import { AdminNav } from "../components/layout/AdminNav";
import { LineIcon } from "../components/ui/LineIcon";
import {
  approveCancellationApi,
  approveRefundApi,
  getAdminCancellationsApi,
  getAdminRefundsApi,
  getReconciliationReportApi,
  markRefundSucceededApi,
  rejectCancellationApi,
  rejectRefundApi,
  retryRefundApi,
  runReconciliationApi,
  type AttemptRow,
  type EventCancellationDto,
  type ReconciliationReportDto,
  type RefundDto,
  type RefundStatus,
} from "../api/refunds";
import { formatCurrency, formatDateTime } from "../utils/format";
import { cancellationStatusLabel, refundActions, refundReasonLabel, refundStatusLabel } from "../utils/refundState";

const card: CSSProperties = {
  background: "var(--eh-surface)",
  padding: "24px 28px",
  borderRadius: "var(--radius-2xl)",
  border: "1px solid var(--eh-border)",
  boxShadow: "var(--eh-shadow-xs)",
};

const REFUND_FILTERS: { label: string; statuses: RefundStatus[] }[] = [
  { label: "Cần xử lý", statuses: ["REQUESTED", "FAILED"] },
  { label: "Đang hoàn", statuses: ["APPROVED", "PROCESSING"] },
  { label: "Đã xong", statuses: ["SUCCEEDED", "REJECTED"] },
  { label: "Tất cả", statuses: [] },
];

function Section({ title, sub, actions, children }: { title: string; sub?: string; actions?: ReactNode; children: ReactNode }) {
  return (
    <section style={card}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12, marginBottom: 14, flexWrap: "wrap" }}>
        <div>
          <h2 style={{ fontSize: 16, fontWeight: 800, margin: 0, color: "var(--eh-text-primary)" }}>{title}</h2>
          {sub && <small style={{ color: "var(--eh-text-muted)" }}>{sub}</small>}
        </div>
        {actions}
      </div>
      {children}
    </section>
  );
}

function Empty({ text }: { text: string }) {
  return <div style={{ color: "var(--eh-text-muted)", fontSize: 13, textAlign: "center", padding: "18px 0" }}>{text}</div>;
}

function Counts({ title, counts }: { title: string; counts: Record<string, number> }) {
  return (
    <div style={{ display: "grid", gap: 6 }}>
      <strong style={{ fontSize: 13 }}>{title}</strong>
      <div style={{ display: "flex", flexWrap: "wrap", gap: 6 }}>
        {Object.entries(counts).map(([k, v]) => (
          <span key={k} className="eh-status-pill" style={{ fontSize: 12, opacity: v === 0 ? 0.55 : 1 }}>
            {k}: <strong>{v}</strong>
          </span>
        ))}
      </div>
    </div>
  );
}

function AttemptTable({ rows, empty }: { rows: AttemptRow[]; empty: string }) {
  if (rows.length === 0) return <Empty text={empty} />;
  return (
    <div className="eh-admin-table-wrap">
      <table className="eh-admin-table" style={{ fontSize: 12.5 }}>
        <thead>
          <tr><th>TxnRef</th><th>Đơn</th><th>Số tiền</th><th>Trạng thái</th><th>Đã hỏi</th><th>Ghi chú</th></tr>
        </thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.attemptId}>
              <td style={{ fontFamily: "monospace" }}>{r.txnRef}</td>
              <td style={{ fontFamily: "monospace" }}>{r.bookingId.slice(0, 8)}… · {r.bookingStatus}</td>
              <td>{formatCurrency(r.amount)}</td>
              <td>{r.status}</td>
              <td>{r.checkCount} lần{r.lastCheckedAt ? ` · ${formatDateTime(r.lastCheckedAt)}` : ""}</td>
              <td style={{ maxWidth: 260 }}>{r.note ?? "—"}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export function AdminReconciliationPage() {
  const [report, setReport] = useState<ReconciliationReportDto>();
  const [refunds, setRefunds] = useState<RefundDto[]>([]);
  const [cancellations, setCancellations] = useState<EventCancellationDto[]>([]);
  const [filter, setFilter] = useState(0);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setError("");
    try {
      const [r, f, c] = await Promise.all([
        getReconciliationReportApi(),
        getAdminRefundsApi(REFUND_FILTERS[filter].statuses, 0, 50),
        getAdminCancellationsApi(["REQUESTED", "APPROVED"], 0, 50),
      ]);
      setReport(r);
      setRefunds(f.content ?? []);
      setCancellations(c.content ?? []);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Không tải được dữ liệu đối soát.");
    }
  }, [filter]);

  useEffect(() => {
    void load();
  }, [load]);

  async function act(label: string, action: () => Promise<unknown>) {
    if (busy) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await action();
      setMessage(label);
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Thao tác thất bại.");
    } finally {
      setBusy(false);
    }
  }

  async function runNow() {
    await act("", async () => {
      const r = await runReconciliationApi();
      setMessage(`Đã hỏi cổng ${r.checked} giao dịch: ${r.confirmed} xác nhận, ${r.failed} thất bại, ${r.mismatches} lệch tiền, ${r.errors} lỗi.`);
    });
  }

  function onRefund(r: RefundDto, kind: "approve" | "reject" | "retry" | "mark") {
    if (kind === "approve") {
      if (!window.confirm(`Duyệt hoàn ${formatCurrency(r.amount)} cho đơn ${r.bookingId}? Vé của đơn sẽ bị hủy.`)) return;
      const note = window.prompt("Ghi chú (không bắt buộc)") ?? undefined;
      void act("Đã duyệt yêu cầu hoàn.", () => approveRefundApi(r.id, note));
    } else if (kind === "reject") {
      const note = window.prompt("Lý do từ chối (gửi kèm hồ sơ)");
      if (note === null) return;
      void act("Đã từ chối yêu cầu hoàn.", () => rejectRefundApi(r.id, note));
    } else if (kind === "retry") {
      if (!window.confirm("Gọi cổng hoàn tiền lại cho yêu cầu này? Hãy kiểm tra trên trang merchant trước để tránh hoàn hai lần.")) return;
      void act("Đã đưa yêu cầu vào hàng chờ gọi cổng.", () => retryRefundApi(r.id));
    } else {
      const ref = window.prompt("Mã giao dịch hoàn (chuyển khoản hoặc mã trên trang merchant VNPay)");
      if (!ref || !ref.trim()) return;
      void act("Đã đánh dấu đã hoàn.", () => markRefundSucceededApi(r.id, ref.trim()));
    }
  }

  function onCancellation(c: EventCancellationDto, approve: boolean) {
    if (approve) {
      if (!window.confirm(`Hủy sự kiện "${c.eventTitle}"? ${c.confirmedBookings} đơn đã thanh toán sẽ được hoàn 100% và báo qua email.`)) return;
      const note = window.prompt("Ghi chú (không bắt buộc)") ?? undefined;
      void act("Đã duyệt hủy sự kiện.", () => approveCancellationApi(c.id, note));
    } else {
      const note = window.prompt("Lý do từ chối");
      if (note === null) return;
      void act("Đã từ chối yêu cầu hủy.", () => rejectCancellationApi(c.id, note));
    }
  }

  const small = { fontSize: 11, padding: "4px 10px", fontWeight: 800 } as const;

  return (
    <div className="eh-admin-shell">
      <header className="eh-admin-header">
        <div>
          <span className="eh-admin-kicker"><LineIcon name="bank" /> Quản trị viên · Đối soát</span>
          <h1 className="eh-admin-title">Đối soát, hoàn tiền và hủy sự kiện</h1>
          <p className="eh-admin-sub">
            Job nền hỏi VNPay mỗi 5 phút về giao dịch chưa có kết quả và gọi cổng hoàn tiền mỗi phút. Trang này hiện những chỗ cần người xem.
          </p>
        </div>
        <button className="btn btn-primary" disabled={busy} onClick={runNow} type="button">
          <LineIcon name="refresh" /> {busy ? "Đang chạy..." : "Đối soát ngay"}
        </button>
      </header>

      <AdminNav />

      {(message || error) && (
        <div
          role="status"
          style={{
            margin: "0 0 18px",
            padding: "12px 16px",
            borderRadius: "var(--radius-lg)",
            fontSize: 13,
            fontWeight: 600,
            color: error ? "#dc2626" : "#059669",
            background: error ? "rgba(239,68,68,0.1)" : "rgba(16,185,129,0.08)",
          }}
        >
          {error || message}
        </div>
      )}

      <div style={{ display: "grid", gap: 22 }}>
        <Section title="Tổng quan" sub={report ? `Cập nhật ${formatDateTime(report.generatedAt)}` : undefined}
          actions={<button className="btn btn-secondary" disabled={busy} onClick={() => void load()} style={small} type="button">Làm mới</button>}>
          {report ? (
            <div style={{ display: "grid", gap: 14 }}>
              <Counts title="Lần thanh toán" counts={report.attemptsByStatus} />
              <Counts title="Hoàn tiền" counts={report.refundsByStatus} />
              <Counts title="Email trong hàng đợi" counts={report.outboxByStatus} />
            </div>
          ) : <Empty text="Đang tải..." />}
        </Section>

        <Section title={`Yêu cầu hủy sự kiện (${cancellations.length})`} sub="Sự kiện đã có đơn thanh toán cần admin duyệt trước khi hủy.">
          {cancellations.length === 0 ? <Empty text="Không có yêu cầu hủy nào đang chờ." /> : (
            <div className="eh-admin-table-wrap">
              <table className="eh-admin-table" style={{ fontSize: 13 }}>
                <thead><tr><th>Sự kiện</th><th>Lý do</th><th>Đơn đã trả</th><th>Trạng thái</th><th style={{ textAlign: "right" }}>Thao tác</th></tr></thead>
                <tbody>
                  {cancellations.map((c) => (
                    <tr key={c.id}>
                      <td><strong>{c.eventTitle}</strong><br /><small>{c.requestedByEmail} · {formatDateTime(c.createdAt)}</small></td>
                      <td style={{ maxWidth: 280 }}>{c.reason}</td>
                      <td>{c.confirmedBookings}</td>
                      <td>{cancellationStatusLabel(c.status)}</td>
                      <td style={{ textAlign: "right", whiteSpace: "nowrap" }}>
                        {c.status === "REQUESTED" && (
                          <>
                            <button className="btn btn-primary" disabled={busy} onClick={() => onCancellation(c, true)} style={small} type="button">Duyệt hủy</button>{" "}
                            <button className="btn btn-secondary" disabled={busy} onClick={() => onCancellation(c, false)} style={small} type="button">Từ chối</button>
                          </>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Section>

        <Section
          title="Hoàn tiền"
          actions={
            <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
              {REFUND_FILTERS.map((f, i) => (
                <button key={f.label} className={`btn ${i === filter ? "btn-primary" : "btn-secondary"}`} onClick={() => setFilter(i)} style={small} type="button">
                  {f.label}
                </button>
              ))}
            </div>
          }
        >
          {refunds.length === 0 ? <Empty text="Không có yêu cầu hoàn nào trong nhóm này." /> : (
            <div className="eh-admin-table-wrap">
              <table className="eh-admin-table" style={{ fontSize: 12.5 }}>
                <thead><tr><th>Đơn</th><th>Lý do</th><th>Số tiền</th><th>Trạng thái</th><th>Ghi chú / lỗi</th><th style={{ textAlign: "right" }}>Thao tác</th></tr></thead>
                <tbody>
                  {refunds.map((r) => {
                    const can = refundActions(r.status, r.reason);
                    return (
                      <tr key={r.id}>
                        <td>
                          <span style={{ fontFamily: "monospace" }}>{r.bookingId.slice(0, 8)}…</span><br />
                          <small>{r.eventTitle} · {r.customerEmail}</small>
                        </td>
                        <td>{refundReasonLabel(r.reason)}</td>
                        <td>
                          <strong>{formatCurrency(r.amount)}</strong>
                          {r.bookingTotal !== undefined && r.bookingTotal !== r.amount && <><br /><small>trên {formatCurrency(r.bookingTotal)}</small></>}
                        </td>
                        <td>
                          {refundStatusLabel(r.status)}
                          <br /><small>{r.provider ?? "Hoàn tay"}{r.attempts > 0 ? ` · ${r.attempts} lần gọi` : ""}</small>
                        </td>
                        <td style={{ maxWidth: 260 }}>{r.lastError ?? r.note ?? (r.providerRef ? `Mã hoàn: ${r.providerRef}` : "—")}</td>
                        <td style={{ textAlign: "right", whiteSpace: "nowrap" }}>
                          {can.approve && <button className="btn btn-primary" disabled={busy} onClick={() => onRefund(r, "approve")} style={small} type="button">Duyệt</button>}{" "}
                          {can.reject && <button className="btn btn-secondary" disabled={busy} onClick={() => onRefund(r, "reject")} style={small} type="button">Từ chối</button>}{" "}
                          {can.retry && <button className="btn btn-secondary" disabled={busy} onClick={() => onRefund(r, "retry")} style={small} type="button">Thử lại</button>}{" "}
                          {can.markSucceeded && <button className="btn btn-secondary" disabled={busy} onClick={() => onRefund(r, "mark")} style={small} type="button">Đã hoàn tay</button>}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </Section>

        <Section title="Giao dịch lệch hoặc treo" sub="Đối soát đã ghi chú, hoặc đã hỏi cổng đủ số lần mà vẫn chưa có kết quả.">
          <div style={{ display: "grid", gap: 16 }}>
            <AttemptTable rows={report?.flaggedAttempts ?? []} empty="Không có giao dịch bị đánh dấu lệch." />
            <AttemptTable rows={report?.unresolvedAttempts ?? []} empty="Không có giao dịch treo." />
          </div>
        </Section>

        <Section title="Kiểm tra chéo" sub="Hai danh sách này phải luôn rỗng.">
          <div style={{ display: "grid", gap: 16 }}>
            <AttemptTable rows={report?.paidWithUnexpectedBooking ?? []} empty="Không có khoản tiền đã về mà đơn không ở trạng thái đã xác nhận/đã hoàn." />
            {(report?.confirmedWithoutPayment.length ?? 0) === 0 ? (
              <Empty text="Không có đơn đã xác nhận mà thiếu bản ghi thanh toán." />
            ) : (
              <div className="eh-admin-table-wrap">
                <table className="eh-admin-table" style={{ fontSize: 12.5 }}>
                  <thead><tr><th>Đơn đã xác nhận nhưng thiếu thanh toán</th><th>Tổng</th><th>Tạo lúc</th></tr></thead>
                  <tbody>
                    {report!.confirmedWithoutPayment.map((b) => (
                      <tr key={b.bookingId}><td style={{ fontFamily: "monospace" }}>{b.bookingId}</td><td>{formatCurrency(b.totalAmount)}</td><td>{formatDateTime(b.createdAt)}</td></tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </Section>
      </div>
    </div>
  );
}
