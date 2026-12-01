import { useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import { OrganizerLayout } from "../components/organizer/OrganizerLayout";
import { RequestState } from "../components/ui/RequestState";
import { LineIcon } from "../components/ui/LineIcon";
import { useApiResource } from "../hooks/useApiResource";
import { inviteEventStaffApi, listEventStaffApi, revokeEventStaffApi, type EventStaffStatus } from "../api/checkin";
import { formatDateTime } from "../utils/format";

const STATUS_LABEL: Record<EventStaffStatus, string> = {
  ACTIVE: "Đang soát vé",
  INVITED: "Chờ nhận lời mời",
  REVOKED: "Đã thu hồi",
};

/** Organizer mời/thu hồi nhân viên soát vé của một sự kiện. */
export function EventStaffPage() {
  const { id = "" } = useParams();
  const staff = useApiResource(() => listEventStaffApi(id), [id]);
  const [email, setEmail] = useState("");
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ text: string; ok: boolean }>();

  async function invite(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!email.trim()) return;
    setBusy(true);
    setMessage(undefined);
    try {
      const invited = await inviteEventStaffApi(id, email.trim());
      setMessage({
        ok: true,
        text: invited.status === "ACTIVE"
          ? `${invited.email} đã là nhân viên soát vé.`
          : `Đã gửi lời mời tới ${invited.email}. Link có hiệu lực tới ${formatDateTime(invited.inviteExpiresAt ?? "")}.`,
      });
      setEmail("");
      staff.reload();
    } catch (err) {
      setMessage({ ok: false, text: err instanceof Error ? err.message : "Không gửi được lời mời." });
    } finally {
      setBusy(false);
    }
  }

  async function revoke(staffId: string, staffEmail: string) {
    setBusy(true);
    setMessage(undefined);
    try {
      await revokeEventStaffApi(id, staffId);
      setMessage({ ok: true, text: `Đã thu hồi quyền soát vé của ${staffEmail}. Lượt quét kế tiếp của họ sẽ bị chặn.` });
      staff.reload();
    } catch (err) {
      setMessage({ ok: false, text: err instanceof Error ? err.message : "Không thu hồi được." });
    } finally {
      setBusy(false);
    }
  }

  return (
    <OrganizerLayout
      description="Nhân viên soát vé chỉ quét được vé của sự kiện này: không sửa sự kiện, không xem doanh thu, không mời người khác."
      title="Nhân viên soát vé"
    >
      <section className="eh-staff-card">
        <h3>Mời qua email</h3>
        <form className="eh-staff-invite-form" onSubmit={invite}>
          <input
            aria-label="Email nhân viên"
            disabled={busy}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="email@congty.vn"
            required
            type="email"
            value={email}
          />
          <button className="btn btn-primary" disabled={busy || !email.trim()} type="submit">
            Gửi lời mời
          </button>
        </form>
        <p className="eh-staff-note">
          Người nhận phải đăng nhập (hoặc đăng ký) bằng đúng email này rồi bấm link trong thư. Link dùng một lần, hết hạn sau 7 ngày.
        </p>
        {message && (
          <p className={message.ok ? "eh-staff-note" : "form-error"} role={message.ok ? "status" : "alert"}>
            {message.text}
          </p>
        )}

        <RequestState error={staff.error} loading={staff.loading} onRetry={staff.reload} />
        {staff.data && staff.data.length === 0 && <p className="eh-staff-note">Chưa mời ai.</p>}
        <div className="eh-staff-list">
          {staff.data?.map((member) => (
            <div className="eh-staff-row" key={member.id}>
              <div>
                <strong>
                  {member.fullName ? `${member.fullName} · ` : ""}
                  {member.email}
                  <span className={`eh-staff-pill is-${member.status}`}>{STATUS_LABEL[member.status]}</span>
                </strong>
                <small>
                  {member.status === "ACTIVE" && member.acceptedAt && `Nhận lời mời ${formatDateTime(member.acceptedAt)}`}
                  {member.status === "INVITED" && member.inviteExpiresAt && `Link hết hạn ${formatDateTime(member.inviteExpiresAt)}`}
                </small>
              </div>
              {member.status !== "REVOKED" && (
                <button className="btn btn-secondary" disabled={busy} onClick={() => revoke(member.id, member.email)} type="button">
                  Thu hồi
                </button>
              )}
            </div>
          ))}
        </div>
      </section>
      <p style={{ marginTop: 20 }}>
        <Link className="eh-checkin-back" to={`/check-in/${id}`}>
          Mở trạm soát vé của sự kiện này <LineIcon name="arrow-right" />
        </Link>
      </p>
    </OrganizerLayout>
  );
}
