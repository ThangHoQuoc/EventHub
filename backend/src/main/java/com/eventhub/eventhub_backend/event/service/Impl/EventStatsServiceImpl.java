package com.eventhub.eventhub_backend.event.service.Impl;

import com.eventhub.eventhub_backend.admin.dto.response.EventStatsResponse;
import com.eventhub.eventhub_backend.admin.dto.response.TicketTypeStatsDto;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.event.service.EventStatsService;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository;
import com.eventhub.eventhub_backend.ticketing.entity.TicketStatus;
import com.eventhub.eventhub_backend.ticketing.repository.TicketRepository;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus;
import com.eventhub.eventhub_backend.waitlist.repository.WaitlistEntryRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class EventStatsServiceImpl implements EventStatsService {

    EventRepository eventRepository;
    BookingRepository bookingRepository;
    TicketTypeRepository ticketTypeRepository;
    TicketRepository ticketRepository;
    WaitlistEntryRepository waitlistEntryRepository;
    com.eventhub.eventhub_backend.refund.repository.RefundRepository refundRepository;
    CurrentUserService currentUserService;

    @Override
    @Transactional(readOnly = true)
    public EventStatsResponse getEventStats(String eventId) {
        if (!StringUtils.hasText(eventId)) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));

        validateOrganizerOrAdmin(event);

        // Tách rõ đang giữ / đã thanh toán / đã check-in / đã hoàn (mục 4.5): soldQuantity trên TicketType gồm cả
        // vé đang giữ cho đơn chờ thanh toán nên không dùng làm "đã bán".
        Map<String, Long> paid = toMap(bookingRepository.sumQuantityByTicketType(eventId, BookingStatus.CONFIRMED));
        Map<String, Long> held = toMap(bookingRepository.sumQuantityByTicketType(eventId, BookingStatus.PENDING_PAYMENT));
        Map<String, Long> refunded = toMap(bookingRepository.sumQuantityByTicketType(eventId, BookingStatus.REFUNDED));
        Map<String, Long> checkedIn = toMap(ticketRepository.countByTicketTypeForEvent(eventId, TicketStatus.USED));

        BigDecimal gross = nz(bookingRepository.sumRevenueByEventIdAndBookingStatus(eventId, BookingStatus.CONFIRMED))
                .add(nz(bookingRepository.sumRevenueByEventIdAndBookingStatus(eventId, BookingStatus.REFUNDED)));
        BigDecimal refundedAmount = nz(refundRepository.sumAmountForEvent(eventId, REFUND_COUNTED, REFUND_OF_TICKET_PRICE));

        List<TicketType> ticketTypes = ticketTypeRepository.findByEventId(eventId);
        List<TicketTypeStatsDto> ticketTypeDtos = new ArrayList<>();

        long totalCapacity = 0, totalSold = 0, totalHeld = 0, totalOffered = 0, totalRefunded = 0;

        for (TicketType tt : ticketTypes) {
            int qty = tt.getQuantity() != null ? tt.getQuantity() : 0;
            int sold = paid.getOrDefault(tt.getId(), 0L).intValue();
            int holding = held.getOrDefault(tt.getId(), 0L).intValue();
            int offered = tt.getOfferedQuantity() != null ? tt.getOfferedQuantity() : 0;
            int refundedQty = refunded.getOrDefault(tt.getId(), 0L).intValue();
            double occupancy = percent(sold, qty);

            totalCapacity += qty;
            totalSold += sold;
            totalHeld += holding;
            totalOffered += offered;
            totalRefunded += refundedQty;

            ticketTypeDtos.add(TicketTypeStatsDto.builder()
                    .ticketTypeId(tt.getId())
                    .name(tt.getName())
                    .price(tt.getPrice())
                    .quantity(qty)
                    .soldQuantity(sold)
                    .heldQuantity(holding)
                    .offeredQuantity(offered)
                    .checkedInQuantity(checkedIn.getOrDefault(tt.getId(), 0L).intValue())
                    .refundedQuantity(refundedQty)
                    .availableQuantity(tt.publicAvailable())
                    .occupancyRate(occupancy)
                    .build());
        }

        long checkedInTickets = ticketRepository.countByTicketTypeEventIdAndStatus(eventId, TicketStatus.USED);
        long waitingCount = waitlistEntryRepository.countByTicketTypeEventIdAndStatus(eventId, WaitlistEntryStatus.WAITING);

        return EventStatsResponse.builder()
                .eventId(event.getId())
                .title(event.getTitle())
                .status(event.getStatus())
                .totalRevenue(gross.subtract(refundedAmount))
                .grossRevenue(gross)
                .refundedAmount(refundedAmount)
                .totalCapacity(totalCapacity)
                .totalSold(totalSold)
                .totalHeld(totalHeld)
                .totalOffered(totalOffered)
                .totalRefunded(totalRefunded)
                .occupancyRate(percent(totalSold, totalCapacity))
                .checkedInTickets(checkedInTickets)
                .waitingCount(waitingCount)
                .ticketTypes(ticketTypeDtos)
                .build();
    }

    /** Hoàn tiền đã chốt sẽ chi (không tính yêu cầu chờ duyệt hoặc bị từ chối). */
    public static final List<RefundStatus> REFUND_COUNTED =
            List.of(RefundStatus.APPROVED, RefundStatus.PROCESSING, RefundStatus.SUCCEEDED, RefundStatus.FAILED);
    /** Hoàn trên tiền vé đã tính vào gross; hoàn thanh toán trùng/trễ không nằm trong gross. */
    public static final List<RefundReason> REFUND_OF_TICKET_PRICE = List.of(RefundReason.CUSTOMER_REQUEST, RefundReason.EVENT_CANCELLED);

    private static Map<String, Long> toMap(List<Object[]> rows) {
        Map<String, Long> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put((String) row[0], ((Number) row[1]).longValue());
        }
        return map;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static double percent(long part, long whole) {
        return whole > 0 ? BigDecimal.valueOf((double) part * 100 / whole).setScale(1, RoundingMode.HALF_UP).doubleValue() : 0.0;
    }

    private void validateOrganizerOrAdmin(Event event) {
        Role role = currentUserService.getCurrentUserRole();
        if (role == Role.ADMIN) {
            return;
        }

        if (role != Role.ORGANIZER) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        if (event.getOrganizer() == null || !currentUserService.getCurrentUserId().equals(event.getOrganizer().getId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }
}
