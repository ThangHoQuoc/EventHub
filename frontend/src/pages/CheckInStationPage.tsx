import { useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Link, useParams } from "react-router-dom";
import { Html5Qrcode } from "html5-qrcode";
import { OrganizerLayout } from "../components/organizer/OrganizerLayout";
import { CustomerLayout } from "../components/customer/CustomerLayout";
import { LineIcon } from "../components/ui/LineIcon";
import { RequestState } from "../components/ui/RequestState";
import { useAuth } from "../context/AuthContext";
import { useApiResource } from "../hooks/useApiResource";
import {
  getCheckInEventApi,
  getCheckInEventsApi,
  scanTicketApi,
  undoCheckInApi,
  type CheckInEventDto,
  type CheckInResultDto,
} from "../api/checkin";
import { canUndo, checkInProgress, checkInView, classifyScanInput, formatTicketCode, shortTicketCode, type CheckInTone } from "../utils/checkIn";
import { formatDateTime } from "../utils/format";

interface ScanLog {
  code: string;
  time: string;
  tone: CheckInTone;
  message: string;
}

interface CameraDevice {
  id: string;
  label: string;
}

// Âm thanh theo kết quả bằng Web Audio API (không cần file ngoài):
// hợp lệ = 1 tiếng cao ngắn, cảnh báo (sai sự kiện, chưa mở cổng) = 2 tiếng trung, từ chối = 1 tiếng trầm dài.
function triggerFeedback(tone: CheckInTone) {
  try {
    const AudioContextClass =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    if (AudioContextClass) {
      const ctx = new AudioContextClass();
      const beeps: Array<[number, number, number]> =
        tone === "success" ? [[880, 0, 0.18]] : tone === "warning" ? [[520, 0, 0.14], [520, 0.22, 0.14]] : [[220, 0, 0.5]];
      for (const [frequency, offset, duration] of beeps) {
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.frequency.setValueAtTime(frequency, ctx.currentTime + offset);
        gain.gain.setValueAtTime(0.22, ctx.currentTime + offset);
        gain.gain.exponentialRampToValueAtTime(0.01, ctx.currentTime + offset + duration);
        osc.start(ctx.currentTime + offset);
        osc.stop(ctx.currentTime + offset + duration);
      }
    }
  } catch {
    // Trình duyệt có thể chặn âm thanh khi chưa có thao tác người dùng
  }

  if (navigator.vibrate) {
    try {
      navigator.vibrate(tone === "success" ? [100] : tone === "warning" ? [120, 80, 120] : [400]);
    } catch {
      // Bỏ qua lỗi rung
    }
  }
}

const ACCESS_LABEL: Record<CheckInEventDto["access"], string> = {
  OWNER: "Ban tổ chức",
  STAFF: "Nhân viên soát vé",
  ADMIN: "Quản trị viên",
};

function StationLayout({ title, description, children }: { title: string; description: string; children: ReactNode }) {
  const { user } = useAuth();
  if (user?.role === "ORGANIZER" || user?.role === "ADMIN") {
    return (
      <OrganizerLayout activeNav="checkin" description={description} title={title}>
        {children}
      </OrganizerLayout>
    );
  }
  return (
    <CustomerLayout description={description} title={title}>
      {children}
    </CustomerLayout>
  );
}

export function CheckInStationPage() {
  const { eventId } = useParams();
  return eventId ? <CheckInStation eventId={eventId} /> : <CheckInEventPicker />;
}

/** Danh sách sự kiện người dùng được soát vé (sự kiện của mình, hoặc được mời làm nhân viên). */
function CheckInEventPicker() {
  const events = useApiResource(() => getCheckInEventsApi(), []);
  return (
    <StationLayout
      description="Chọn sự kiện bạn đang trực cổng. Máy quét chỉ chấp nhận vé của đúng sự kiện đã chọn."
      title="Trạm soát vé Check-in"
    >
      <RequestState error={events.error} loading={events.loading} onRetry={events.reload} />
      {events.data && events.data.length === 0 && (
        <p className="eh-checkin-empty">
          Chưa có sự kiện nào bạn được soát vé. Nhân viên soát vé cần nhận lời mời qua email từ ban tổ chức trước.
        </p>
      )}
      <div className="eh-checkin-event-list">
        {events.data?.map((event) => (
          <Link className="eh-checkin-event-item" key={event.id} to={`/check-in/${event.id}`}>
            <div>
              <strong>{event.title}</strong>
              <small>
                <LineIcon name="calendar" /> {formatDateTime(event.startAt)} · <LineIcon name="map-pin" /> {event.location}
              </small>
              <small>Mở cổng từ {formatDateTime(event.opensAt)} · {ACCESS_LABEL[event.access]}</small>
            </div>
            <span className="eh-checkin-event-count">
              {event.checkedInTickets}/{event.issuedTickets}
              <small>đã vào</small>
            </span>
          </Link>
        ))}
      </div>
    </StationLayout>
  );
}

function CheckInStation({ eventId }: { eventId: string }) {
  const summary = useApiResource(() => getCheckInEventApi(eventId), [eventId]);
  const [busy, setBusy] = useState(false);
  const [requestError, setRequestError] = useState("");
  const [ticketCode, setTicketCode] = useState("");
  const [result, setResult] = useState<CheckInResultDto>();
  const [logs, setLogs] = useState<ScanLog[]>([]);
  const [undoReason, setUndoReason] = useState("");
  const [undoOpen, setUndoOpen] = useState(false);

  // Camera states
  const [cameraActive, setCameraActive] = useState(true);
  const [cameraStatus, setCameraStatus] = useState<"idle" | "requesting" | "ready" | "error" | "paused">("idle");
  const [cameraErrorMessage, setCameraErrorMessage] = useState("");
  const [cameras, setCameras] = useState<CameraDevice[]>([]);
  const [selectedCameraId, setSelectedCameraId] = useState<string>("");
  const [facingMode, setFacingMode] = useState<"environment" | "user">("environment");

  const scannerRef = useRef<Html5Qrcode | null>(null);
  const lock = useRef(false);
  const lastScannedRef = useRef<{ code: string; time: number }>({ code: "", time: 0 });

  function pushLog(code: string, tone: CheckInTone, message: string) {
    const time = new Date().toLocaleTimeString("vi-VN");
    setLogs((prev) => [{ code, time, tone, message }, ...prev].slice(0, 50));
  }

  async function performCheckIn(rawCode: string) {
    const input = classifyScanInput(rawCode);
    if (!input || lock.current) return;

    lock.current = true;
    setBusy(true);
    setRequestError("");
    setResult(undefined);
    setUndoOpen(false);

    try {
      const res = await scanTicketApi(eventId, input);
      const view = checkInView(res.result);
      setResult(res);
      setTicketCode("");
      triggerFeedback(view.tone);
      pushLog(res.ticketCode ? shortTicketCode(res.ticketCode) : "—", view.tone, view.title);
      if (res.result === "OK") summary.reload();
    } catch (err) {
      // Lỗi quyền/mạng: không phải kết quả soát vé.
      const message = err instanceof Error ? err.message : "Không gửi được yêu cầu soát vé.";
      setRequestError(message);
      triggerFeedback("danger");
      pushLog("—", "danger", message);
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }

  const performRef = useRef(performCheckIn);
  performRef.current = performCheckIn;

  async function submitUndo(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!result?.ticketId || !undoReason.trim()) return;
    setBusy(true);
    setRequestError("");
    try {
      const res = await undoCheckInApi(result.ticketId, eventId, undoReason.trim());
      setResult(res);
      setUndoOpen(false);
      setUndoReason("");
      triggerFeedback("warning");
      pushLog(res.ticketCode ? shortTicketCode(res.ticketCode) : "—", "warning", checkInView(res.result).title);
      summary.reload();
    } catch (err) {
      setRequestError(err instanceof Error ? err.message : "Không hoàn tác được.");
    } finally {
      setBusy(false);
    }
  }

  // Khởi động Camera Scanner
  useEffect(() => {
    let isMounted = true;

    async function initCamera() {
      if (!cameraActive) {
        if (scannerRef.current && scannerRef.current.isScanning) {
          try {
            await scannerRef.current.stop();
          } catch {
            // Ignore stop errors
          }
        }
        setCameraStatus("paused");
        return;
      }

      setCameraStatus("requesting");
      setCameraErrorMessage("");

      try {
        // Lấy danh sách camera nếu có
        try {
          const devices = await Html5Qrcode.getCameras();
          if (isMounted && devices && devices.length > 0) {
            setCameras(devices.map((d) => ({ id: d.id, label: d.label || `Camera ${d.id}` })));
          }
        } catch {
          // Trình duyệt có thể chưa cấp quyền enumerateDevices
        }

        if (!scannerRef.current) {
          scannerRef.current = new Html5Qrcode("eh-qr-reader");
        }

        const scanner = scannerRef.current;
        if (scanner.isScanning) {
          try {
            await scanner.stop();
          } catch {
            // Ignore
          }
        }

        const cameraConfig = selectedCameraId
          ? selectedCameraId
          : { facingMode: facingMode };

        await scanner.start(
          cameraConfig,
          {
            fps: 10,
            qrbox: { width: 220, height: 220 },
            aspectRatio: 1.0,
          },
          (decodedText) => {
            if (!isMounted) return;
            const now = Date.now();
            // Debounce 2.5s đối với cùng 1 mã
            if (
              lastScannedRef.current.code === decodedText &&
              now - lastScannedRef.current.time < 2500
            ) {
              return;
            }
            lastScannedRef.current = { code: decodedText, time: now };
            performRef.current(decodedText);
          },
          () => {
            // Frame parse error - ignore
          }
        );

        if (isMounted) {
          setCameraStatus("ready");
        }
      } catch (err: unknown) {
        if (!isMounted) return;
        setCameraStatus("error");
        const msg =
          err instanceof Error
            ? err.message
            : "Không thể truy cập camera. Vui lòng cấp quyền trên trình duyệt.";
        if (msg.includes("NotAllowedError") || msg.includes("Permission denied")) {
          setCameraErrorMessage("Quyền truy cập Camera bị từ chối. Vui lòng cấp quyền trên thanh địa chỉ.");
        } else if (msg.includes("NotFoundError") || msg.includes("Requested device not found")) {
          setCameraErrorMessage("Không tìm thấy Camera trên thiết bị của bạn.");
        } else {
          setCameraErrorMessage("Lỗi camera: " + msg);
        }
      }
    }

    initCamera();

    return () => {
      isMounted = false;
      if (scannerRef.current && scannerRef.current.isScanning) {
        scannerRef.current.stop().catch(() => {});
      }
    };
  }, [cameraActive, selectedCameraId, facingMode]);

  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    performCheckIn(ticketCode);
  }

  function toggleFacingMode() {
    setSelectedCameraId("");
    setFacingMode((prev) => (prev === "environment" ? "user" : "environment"));
  }

  const event = summary.data;
  const view = result ? checkInView(result.result) : undefined;
  const admitted = logs.filter((l) => l.tone === "success").length;

  return (
    <StationLayout
      description={
        event
          ? `${event.title} · ${event.location}. Cổng mở từ ${formatDateTime(event.opensAt)} đến ${formatDateTime(event.endAt)}.`
          : "Quét QR hoặc nhập mã vé để xác thực khách vào cửa."
      }
      title="Trạm soát vé Check-in"
    >
      <RequestState error={summary.error} loading={summary.loading && !event} onRetry={summary.reload} />
      <div className="eh-checkin-layout">
        {/* Cột trái: Máy quét Camera & Kết quả */}
        <div style={{ display: "flex", flexDirection: "column", gap: "24px" }}>
          {/* Khung máy quét Laser Scanner tích hợp Camera thật */}
          <section aria-label="Kính ngắm quét mã vé" className="eh-checkin-scanner-box">
            {/* Viewfinder kính quét camera */}
            <div className="eh-scanner-viewfinder">
              {/* Thẻ chứa Video Camera từ html5-qrcode */}
              <div id="eh-qr-reader" className="eh-qr-reader-container" />

              {/* 4 góc viền laser neon */}
              <div className="eh-viewfinder-corner eh-corner-tl" />
              <div className="eh-viewfinder-corner eh-corner-tr" />
              <div className="eh-viewfinder-corner eh-corner-bl" />
              <div className="eh-viewfinder-corner eh-corner-br" />

              {/* Tia laser quét chuyển động neon */}
              {cameraActive && cameraStatus === "ready" && <div className="eh-scanner-laser" />}

              {/* Trạng thái quét & Hướng dẫn */}
              <div className="eh-scanner-status-text">
                <LineIcon name="search" />
                <p style={{ margin: 0, fontWeight: "700" }}>
                  {cameraStatus === "ready" && "Camera sẵn sàng · Đưa mã QR vào khung"}
                  {cameraStatus === "requesting" && "Đang kích hoạt Camera..."}
                  {cameraStatus === "paused" && "Camera đang tạm dừng"}
                  {cameraStatus === "error" && "Không thể mở Camera"}
                  {cameraStatus === "idle" && "Đang chuẩn bị máy quét"}
                </p>
                {cameraStatus === "error" ? (
                  <small style={{ color: "#fca5a5", display: "block", marginTop: "4px" }}>
                    {cameraErrorMessage}
                  </small>
                ) : (
                  <small style={{ color: "rgba(255,255,255,0.7)", display: "block", marginTop: "4px" }}>
                    {cameraStatus === "ready"
                      ? "Tự động nhận diện & phát âm thanh check-in"
                      : "Sử dụng camera webcam máy tính hoặc camera sau điện thoại"}
                  </small>
                )}
              </div>
            </div>

            {/* Các phím điều khiển Camera */}
            <div
              style={{
                marginTop: "22px",
                display: "flex",
                gap: "10px",
                flexWrap: "wrap",
                justifyContent: "center",
                alignItems: "center",
              }}
            >
              <button
                className="btn btn-secondary"
                onClick={() => setCameraActive(!cameraActive)}
                style={{
                  fontSize: "12px",
                  minHeight: "36px",
                  background: "rgba(255,255,255,0.1)",
                  borderColor: "rgba(255,255,255,0.2)",
                  color: "#ffffff",
                  fontWeight: "700",
                }}
                type="button"
              >
                {cameraActive ? "Tạm dừng camera" : "Bật camera quét"}
              </button>

              {cameras.length > 1 ? (
                <select
                  value={selectedCameraId}
                  onChange={(e) => setSelectedCameraId(e.target.value)}
                  style={{
                    fontSize: "12px",
                    height: "36px",
                    background: "rgba(255,255,255,0.12)",
                    borderColor: "rgba(255,255,255,0.25)",
                    color: "#ffffff",
                    borderRadius: "var(--radius-lg)",
                    padding: "0 10px",
                    fontWeight: "600",
                  }}
                >
                  <option value="" style={{ color: "#000" }}>
                    Mặc định ({facingMode === "environment" ? "Sau" : "Trước"})
                  </option>
                  {cameras.map((c) => (
                    <option key={c.id} value={c.id} style={{ color: "#000" }}>
                      {c.label}
                    </option>
                  ))}
                </select>
              ) : (
                <button
                  className="btn btn-secondary"
                  onClick={toggleFacingMode}
                  style={{
                    fontSize: "12px",
                    minHeight: "36px",
                    background: "rgba(255,255,255,0.1)",
                    borderColor: "rgba(255,255,255,0.2)",
                    color: "#ffffff",
                    fontWeight: "700",
                  }}
                  type="button"
                  title="Chuyển đổi giữa Camera trước và Camera sau"
                >
                  {facingMode === "environment" ? "Dùng Camera trước" : "Dùng Camera sau"}
                </button>
              )}

            </div>
          </section>

          {/* Nhập mã vé thủ công (khi QR mờ hoặc không có camera) */}
          <section className="eh-checkin-manual">
            <h3>Nhập mã vé thủ công</h3>
            <form onSubmit={submit} className="eh-checkin-manual-form">
              <input
                aria-label="Mã vé"
                autoCapitalize="characters"
                disabled={busy}
                onChange={(e) => setTicketCode(e.target.value)}
                placeholder="10 ký tự đầu của mã vé, ví dụ: ABCDE-FGHJK"
                required
                value={ticketCode}
              />
              <button className="btn btn-primary" disabled={busy || !ticketCode.trim()} type="submit">
                {busy ? "Đang xác thực..." : "Check-in"}
              </button>
            </form>
          </section>

          {result && view && (
            <section aria-live="assertive" className={`eh-checkin-result-card is-${view.tone}`}>
              <div className="eh-result-head">
                <div className="eh-result-icon">
                  <LineIcon name={view.admit ? "check" : "alert"} />
                </div>
                <div>
                  <h3 className="eh-result-title">{view.title}</h3>
                  <p className="eh-result-sub">{result.message}</p>
                </div>
              </div>

              {(result.ticketCode || result.opensAt) && (
                <div className="eh-result-meta-grid">
                  {result.ticketCode && (
                    <div className="eh-meta-item">
                      <small>Mã vé</small>
                      <strong className="mono">{formatTicketCode(result.ticketCode)}</strong>
                    </div>
                  )}
                  {result.customerName && (
                    <div className="eh-meta-item">
                      <small>Khách</small>
                      <strong>{result.customerName}</strong>
                    </div>
                  )}
                  {result.ticketTypeName && (
                    <div className="eh-meta-item">
                      <small>Hạng vé</small>
                      <strong>{result.ticketTypeName}</strong>
                    </div>
                  )}
                  {result.ticketEventTitle && (
                    <div className="eh-meta-item">
                      <small>Vé của sự kiện</small>
                      <strong>{result.ticketEventTitle}</strong>
                    </div>
                  )}
                  {result.checkedInAt && (
                    <div className="eh-meta-item">
                      <small>{result.result === "OK" ? "Vào cổng lúc" : "Đã check-in lúc"}</small>
                      <strong>{formatDateTime(result.checkedInAt)}</strong>
                    </div>
                  )}
                  {result.result === "ALREADY_USED" && (
                    <div className="eh-meta-item">
                      <small>Người quét</small>
                      <strong>{result.checkedInByName || "Không rõ (vé cũ)"}</strong>
                    </div>
                  )}
                  {result.result === "TOO_EARLY" && result.opensAt && (
                    <div className="eh-meta-item">
                      <small>Cổng mở lúc</small>
                      <strong>{formatDateTime(result.opensAt)}</strong>
                    </div>
                  )}
                </div>
              )}

              {result.result === "OK" && canUndo(result.undoableUntil) && (
                undoOpen ? (
                  <form className="eh-checkin-undo-form" onSubmit={submitUndo}>
                    <input
                      aria-label="Lý do hoàn tác"
                      autoFocus
                      maxLength={300}
                      onChange={(e) => setUndoReason(e.target.value)}
                      placeholder="Lý do, ví dụ: quét nhầm vé của người đi cùng"
                      required
                      value={undoReason}
                    />
                    <button className="btn btn-secondary" disabled={busy || !undoReason.trim()} type="submit">
                      Xác nhận hoàn tác
                    </button>
                  </form>
                ) : (
                  <button className="btn btn-secondary eh-checkin-undo-btn" onClick={() => setUndoOpen(true)} type="button">
                    Quét nhầm? Hoàn tác (trong 5 phút)
                  </button>
                )
              )}
            </section>
          )}

          {requestError && (
            <section className="eh-checkin-result-card is-danger" role="alert">
              <div className="eh-result-head">
                <div className="eh-result-icon">
                  <LineIcon name="alert" />
                </div>
                <div>
                  <h3 className="eh-result-title">KHÔNG GỬI ĐƯỢC YÊU CẦU</h3>
                  <p className="eh-result-sub">{requestError}</p>
                </div>
              </div>
            </section>
          )}
        </div>

        {/* Cột phải: Thống kê & lịch sử quét */}
        <aside style={{ display: "flex", flexDirection: "column", gap: "20px" }}>
          <section className="eh-checkin-panel">
            <h3>Tiến độ vào cổng</h3>
            {event && (
              <>
                <div className="eh-checkin-progress" aria-label="Tỉ lệ khách đã vào">
                  <span style={{ width: `${checkInProgress(event.checkedInTickets, event.issuedTickets)}%` }} />
                </div>
                <p className="eh-checkin-progress-text">
                  <strong>{event.checkedInTickets}</strong> / {event.issuedTickets} vé đã vào cổng
                </p>
              </>
            )}
            <div className="eh-checkin-stats">
              <div className="is-success">
                <strong>{admitted}</strong>
                <small>Hợp lệ (ca này)</small>
              </div>
              <div>
                <strong>{logs.length}</strong>
                <small>Lượt quét (ca này)</small>
              </div>
            </div>
          </section>

          <section className="eh-checkin-panel">
            <h3>Lịch sử quét vừa qua</h3>
            {logs.length > 0 ? (
              <div className="eh-checkin-log-list">
                {logs.map((log, idx) => (
                  <div className={`eh-checkin-log is-${log.tone}`} key={idx}>
                    <div>
                      <strong className="mono">{log.code}</strong>
                      <small>{log.message}</small>
                    </div>
                    <span>{log.time}</span>
                  </div>
                ))}
              </div>
            ) : (
              <p className="eh-checkin-empty">Chưa có lượt quét nào trong phiên này.</p>
            )}
          </section>

          <div style={{ textAlign: "center" }}>
            <Link className="eh-checkin-back" to="/check-in">
              Đổi sự kiện <LineIcon name="arrow-right" />
            </Link>
          </div>
        </aside>
      </div>
    </StationLayout>
  );
}
