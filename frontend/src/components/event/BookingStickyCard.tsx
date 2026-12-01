import { useMemo, useState } from "react";
import { useNavigate, Link } from "react-router-dom";
import type { Event } from "../../types/event";
import type { TicketType } from "../../types/ticket";
import { formatTicketPrice } from "../../utils/format";
import { Button } from "../ui/Button";
import { TicketTypeCard } from "./TicketTypeCard";
import { joinWaitlistApi } from "../../api/waitlist";
import { useAuth } from "../../context/AuthContext";
import { bookingErrorMessage } from "../../utils/bookingErrors";
import { isOnSale, saleStatusLabel } from "../../utils/ticketSaleState";
import { formatDateTime } from "../../utils/format";

type BookingStickyCardProps = {
  event: Event;
  ticketTypes: TicketType[];
};

export function BookingStickyCard({ event, ticketTypes }: BookingStickyCardProps) {
  const navigate = useNavigate();
  const { user } = useAuth();
  const firstAvailable = ticketTypes.find((item) => item.status !== "SOLD_OUT" && isOnSale(item))
    ?? ticketTypes.find((item) => isOnSale(item)) ?? ticketTypes[0];
  const [selectedId, setSelectedId] = useState(firstAvailable?.id || "");
  const [quantity, setQuantity] = useState(1);
  const [isJoiningWaitlist, setIsJoiningWaitlist] = useState(false);
  const [waitlistSuccess, setWaitlistSuccess] = useState(false);
  const [waitlistError, setWaitlistError] = useState("");

  const selected = ticketTypes.find((item) => item.id === selectedId) ?? firstAvailable;
  const isSelectedSoldOut = selected?.status === "SOLD_OUT" || (selected?.availableQuantity ?? 0) <= 0;
  // Không cho chọn quá số vé còn lại, cũng không quá giới hạn vé mỗi khách của sự kiện.
  const maxSelectable = Math.max(1, Math.min(selected?.availableQuantity || 1, event.maxTicketsPerCustomer ?? Number.MAX_SAFE_INTEGER));
  const total = useMemo(() => (selected?.price || 0) * quantity, [quantity, selected?.price]);
  // Chưa mở bán / hết hạn / tạm dừng: không đặt được và cũng không xếp hàng chờ được.
  const selectedOffSale = !!selected && !isOnSale(selected);
  const showWaitlist = !selectedOffSale
    && (event.ticketAvailability === "WAITLIST_AVAILABLE" || event.ticketAvailability === "SOLD_OUT" || isSelectedSoldOut);

  async function handleJoinWaitlist() {
    if (!user) {
      setWaitlistError("Vui lòng đăng nhập để tham gia danh sách chờ.");
      window.setTimeout(() => navigate("/login"), 1500);
      return;
    }

    setIsJoiningWaitlist(true);
    setWaitlistError("");
    setWaitlistSuccess(false);

    try {
      if (!selected) throw new Error("Vui lòng chọn loại vé.");
      await joinWaitlistApi(selected.id, quantity);
      setWaitlistSuccess(true);
    } catch (err: unknown) {
      const msg = bookingErrorMessage(err, "Chưa thể tham gia danh sách chờ.");
      setWaitlistError(msg);
    } finally {
      setIsJoiningWaitlist(false);
    }
  }

  return (
    <aside className="booking-card">
      <div>
        <span className="eyebrow">{showWaitlist ? "Hàng chờ thông minh" : "Đặt vé"}</span>
        <h2>{showWaitlist ? "Vé hiện đã hết chỗ" : "Chọn loại vé"}</h2>
        <p>{showWaitlist ? "Tham gia Smart Waitlist để được tự động nhượng quyền mua khi có người hủy vé." : "Giá vé rõ ràng, xác nhận nhanh."}</p>
      </div>

      <div className="ticket-list">
        {ticketTypes.map((ticketType) => (
          <TicketTypeCard
            key={ticketType.id}
            disabled={isJoiningWaitlist}
            onSelect={() => { setSelectedId(ticketType.id); setQuantity(1); setWaitlistSuccess(false); setWaitlistError(""); }}
            selected={ticketType.id === selected?.id}
            ticketType={ticketType}
          />
        ))}
      </div>

      <label className="quantity-control">
        <span>Số lượng</span>
        <input
          min={1}
          disabled={isJoiningWaitlist || waitlistSuccess}
          max={showWaitlist ? undefined : maxSelectable}
          onChange={(event) => setQuantity(Math.max(1, Math.min(showWaitlist ? 2147483647 : maxSelectable, Math.floor(Number(event.target.value) || 1))))}
          type="number"
          value={quantity}
        />
      </label>
      {event.maxTicketsPerCustomer ? (
        <small style={{ color: "var(--eh-text-secondary)", fontSize: 12 }}>
          Tối đa {event.maxTicketsPerCustomer} vé mỗi khách cho sự kiện này.
        </small>
      ) : null}

      {waitlistSuccess ? (
        <div style={{ background: "var(--eh-green-50)", border: "1px solid var(--eh-green-100)", borderRadius: "var(--radius-md)", padding: 14, color: "var(--eh-green)" }}>
          <strong style={{ display: "block", fontSize: 13, marginBottom: 4 }}>Đã tham gia hàng chờ thành công!</strong>
          <small style={{ display: "block", color: "var(--eh-text)", fontSize: 11, marginBottom: 8 }}>Theo dõi lời mời trong danh sách chờ. Lời mời chưa giữ chỗ; số lượng được kiểm tra khi bạn chấp nhận.</small>
          <Link to="/my-waitlist" style={{ fontSize: 12, fontWeight: 700, textDecoration: "underline" }}>Xem danh sách chờ của tôi →</Link>
        </div>
      ) : null}

      {waitlistError ? (
        <p style={{ color: "var(--eh-error)", fontSize: 12, margin: "4px 0" }}>{waitlistError}</p>
      ) : null}

      {selectedOffSale ? (
        <>
          <p role="status" style={{ fontSize: 13, margin: "4px 0", color: "var(--eh-text-secondary)" }}>
            {selected!.saleStatus === "NOT_STARTED" && selected!.saleStartAt
              ? `Loại vé này mở bán lúc ${formatDateTime(selected!.saleStartAt)}.`
              : `Loại vé này hiện ${saleStatusLabel(selected!.saleStatus).toLowerCase()}.`}
          </p>
          <Button disabled>{saleStatusLabel(selected!.saleStatus)}</Button>
        </>
      ) : !showWaitlist ? (
        <>
          <div className="total-row">
            <span>Tổng tiền</span>
            <strong>{formatTicketPrice(total)}</strong>
          </div>
          <Button disabled={!selected || quantity > selected.availableQuantity || quantity > maxSelectable} onClick={() => navigate(`/checkout?eventId=${encodeURIComponent(event.id)}&ticketTypeId=${encodeURIComponent(selected!.id)}&quantity=${quantity}`)}>Đặt vé</Button>
        </>
      ) : (
        <Button disabled={isJoiningWaitlist || waitlistSuccess} onClick={handleJoinWaitlist}>
          {isJoiningWaitlist ? "Đang đăng ký..." : waitlistSuccess ? "Đã trong hàng đợi" : "Xếp hàng chờ vé này"}
        </Button>
      )}

    </aside>
  );
}
