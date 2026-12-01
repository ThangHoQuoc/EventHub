import { useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { CustomerLayout } from "../components/customer/CustomerLayout";
import { RequestState } from "../components/ui/RequestState";
import { useAuth } from "../context/AuthContext";
import { acceptStaffInviteApi, type EventStaffDto } from "../api/checkin";
import { ApiError } from "../api/client";

/** Người được mời bấm link trong email: nhận lời mời bằng đúng tài khoản có email đó. */
export function StaffInvitePage() {
  const { token } = useParams();
  const { user } = useAuth();
  const [staff, setStaff] = useState<EventStaffDto>();
  const [error, setError] = useState<string>();
  const started = useRef(false);

  useEffect(() => {
    if (!token || started.current) return;
    started.current = true;
    acceptStaffInviteApi(token)
      .then(setStaff)
      .catch((err: unknown) => {
        if (err instanceof ApiError && err.code === 1024) {
          setError(`Lời mời này gửi tới email khác. Bạn đang đăng nhập bằng ${user?.email ?? "tài khoản khác"}; hãy đăng xuất rồi đăng nhập bằng email đã nhận lời mời.`);
        } else if (err instanceof ApiError && err.code === 1023) {
          setError("Link mời đã được dùng, đã hết hạn hoặc đã bị thu hồi. Hãy nhờ ban tổ chức gửi lại lời mời.");
        } else {
          setError(err instanceof Error ? err.message : "Không nhận được lời mời.");
        }
      });
  }, [token, user?.email]);

  return (
    <CustomerLayout description="Nhận quyền soát vé tại cổng cho một sự kiện." title="Lời mời soát vé">
      {!staff && !error && <RequestState loading />}
      {error && (
        <div className="notice" role="alert">
          <p>{error}</p>
        </div>
      )}
      {staff && (
        <div className="eh-staff-card">
          <h3>Bạn là nhân viên soát vé của “{staff.eventTitle}”</h3>
          <p className="eh-staff-note">
            Bạn chỉ có quyền quét vé của sự kiện này. Ban tổ chức có thể thu hồi quyền bất cứ lúc nào.
          </p>
          <p style={{ marginTop: 16 }}>
            <Link className="btn btn-primary" to={`/check-in/${staff.eventId}`}>
              Mở trạm soát vé
            </Link>
          </p>
        </div>
      )}
    </CustomerLayout>
  );
}
