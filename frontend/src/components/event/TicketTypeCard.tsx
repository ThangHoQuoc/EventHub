import type { TicketType } from "../../types/ticket";
import { formatTicketPrice } from "../../utils/format";
import { Badge } from "../ui/Badge";

type TicketTypeCardProps = {
  ticketType: TicketType;
  selected: boolean;
  onSelect: () => void;
  disabled?: boolean;
};

export function TicketTypeCard({ ticketType, selected, onSelect, disabled }: TicketTypeCardProps) {
  const isSoldOut = ticketType.status === "SOLD_OUT";

  return (
    <button
      className={selected ? "ticket-type ticket-type-selected" : "ticket-type"}
      aria-pressed={selected}
      disabled={disabled}
      onClick={onSelect}
      type="button"
    >
      <span>
        <strong>{ticketType.name}</strong>
        <small>{ticketType.description}</small>
      </span>
      <span className="ticket-price">
        {formatTicketPrice(ticketType.price)}
        <Badge tone={ticketType.status === "LOW_STOCK" ? "warning" : isSoldOut ? "muted" : "success"}>
          {isSoldOut ? "Hết vé" : `Còn ${ticketType.availableQuantity}`}
        </Badge>
      </span>
    </button>
  );
}
