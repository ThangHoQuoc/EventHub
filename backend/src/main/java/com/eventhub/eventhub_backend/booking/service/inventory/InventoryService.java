package com.eventhub.eventhub_backend.booking.service.inventory;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingItem;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticket.event.TicketAvailabilityChangedEvent;
import com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.TreeMap;

/**
 * Trả chỗ của một đơn về kho. Gọi trong transaction đã khóa Booking; khóa TicketType theo id tăng dần
 * (thứ tự khóa chung: Booking → PaymentAttempt → TicketType).
 */
@Component
@RequiredArgsConstructor
public class InventoryService {

    private final TicketTypeRepository ticketTypeRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(propagation = Propagation.MANDATORY)
    public void release(Booking booking) {
        Map<String, Integer> quantities = new TreeMap<>();
        if (booking.getItems() != null) {
            for (BookingItem item : booking.getItems()) {
                quantities.merge(item.getTicketType().getId(), item.getQuantity(), Integer::sum);
            }
        }
        quantities.forEach((id, quantity) -> {
            TicketType type = ticketTypeRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
            int sold = type.getSoldQuantity() == null ? 0 : type.getSoldQuantity();
            type.setSoldQuantity(Math.max(0, sold - quantity));
            ticketTypeRepository.save(type);
            eventPublisher.publishEvent(new TicketAvailabilityChangedEvent(id));
        });
    }
}
