package com.eventhub.eventhub_backend.admin.service.Impl;

import com.eventhub.eventhub_backend.admin.dto.response.AdminPlatformStatsResponse;
import com.eventhub.eventhub_backend.admin.dto.response.TopEventStatsDto;
import com.eventhub.eventhub_backend.admin.service.AdminStatsService;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AdminStatsServiceImpl implements AdminStatsService {

    BookingRepository bookingRepository;
    TicketTypeRepository ticketTypeRepository;
    EventRepository eventRepository;
    UserRepository userRepository;
    com.eventhub.eventhub_backend.refund.repository.RefundRepository refundRepository;

    @Override
    @Transactional(readOnly = true)
    public AdminPlatformStatsResponse getPlatformStats() {
        BigDecimal gross = nz(bookingRepository.sumTotalAmountByStatus(BookingStatus.CONFIRMED))
                .add(nz(bookingRepository.sumTotalAmountByStatus(BookingStatus.REFUNDED)));
        BigDecimal refundedAmount = nz(refundRepository.sumAmount(
                com.eventhub.eventhub_backend.event.service.Impl.EventStatsServiceImpl.REFUND_COUNTED,
                com.eventhub.eventhub_backend.event.service.Impl.EventStatsServiceImpl.REFUND_OF_TICKET_PRICE));
        BigDecimal totalRevenue = gross.subtract(refundedAmount);

        // Đã thanh toán, không gồm vé đang giữ cho đơn chờ thanh toán.
        long totalTicketsSold = bookingRepository.sumQuantityByStatus(BookingStatus.CONFIRMED);
        long totalTicketsHeld = bookingRepository.sumQuantityByStatus(BookingStatus.PENDING_PAYMENT);
        long totalActiveEvents = eventRepository.countByStatus(EventStatus.PUBLISHED);
        long totalUsers = userRepository.count();

        // Lấy top 5 sự kiện doanh thu cao nhất
        List<Event> publishedEvents = eventRepository.findByStatus(EventStatus.PUBLISHED);
        List<TopEventStatsDto> topEvents = new ArrayList<>();

        for (Event event : publishedEvents) {
            BigDecimal revenue = bookingRepository.sumRevenueByEventIdAndBookingStatus(event.getId(), BookingStatus.CONFIRMED);
            if (revenue == null) {
                revenue = BigDecimal.ZERO;
            }

            long soldTickets = bookingRepository.sumQuantityByEventAndStatus(event.getId(), BookingStatus.CONFIRMED);

            topEvents.add(TopEventStatsDto.builder()
                    .eventId(event.getId())
                    .title(event.getTitle())
                    .category(event.getCategory() != null ? event.getCategory() : "OTHER")
                    .thumbnailUrl(event.getThumbnailUrl())
                    .revenue(revenue)
                    .soldTickets(soldTickets)
                    .build());
        }

        topEvents.sort(Comparator.comparing(TopEventStatsDto::getRevenue).reversed());
        if (topEvents.size() > 5) {
            topEvents = topEvents.subList(0, 5);
        }

        return AdminPlatformStatsResponse.builder()
                .totalRevenue(totalRevenue)
                .grossRevenue(gross)
                .refundedAmount(refundedAmount)
                .totalTicketsSold(totalTicketsSold)
                .totalTicketsHeld(totalTicketsHeld)
                .totalActiveEvents(totalActiveEvents)
                .totalUsers(totalUsers)
                .topEvents(topEvents)
                .build();
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
