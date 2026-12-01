package com.eventhub.eventhub_backend.booking.service.Impl;

import com.eventhub.eventhub_backend.booking.dto.request.BookingItemRequest;
import com.eventhub.eventhub_backend.booking.dto.request.CreateBookingRequest;
import com.eventhub.eventhub_backend.booking.dto.response.BookingItemResponse;
import com.eventhub.eventhub_backend.booking.dto.response.BookingResponse;
import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingItem;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.event.BookingHoldEndedEvent;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.booking.service.BookingService;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.observability.BookingMetrics;
import com.eventhub.eventhub_backend.common.observability.LogContext;
import com.eventhub.eventhub_backend.common.ratelimit.RateLimiterService;
import com.eventhub.eventhub_backend.common.response.PageResponse;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus;
import com.eventhub.eventhub_backend.waitlist.repository.WaitlistEntryRepository;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticket.event.TicketAvailabilityChangedEvent;
import com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.service.TicketService;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import jakarta.transaction.Transactional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Value;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class BookingServiceImpl implements BookingService {

    private final BookingRepository bookingRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final ApplicationEventPublisher eventPublisher;
    private final TicketService ticketService;
    private final EmailService emailService;
    private final RateLimiterService rateLimiter;
    private final WaitlistEntryRepository waitlistEntryRepository;
    private final BookingMetrics bookingMetrics;

    /** Số lần tạo đơn tối đa mỗi khách trong một phút. */
    @Value("${eventhub.booking.rate-limit-per-minute:10}")
    private int createRateLimitPerMinute = 10;

    /** Để hết hạn từ chừng này đơn trong 24 giờ thì tạm không cho đặt tiếp. */
    @Value("${eventhub.booking.max-expired-per-day:3}")
    private int maxExpiredPerDay = 3;

    private static final List<BookingStatus> ACTIVE_STATUSES =
            List.of(BookingStatus.PENDING_PAYMENT, BookingStatus.CONFIRMED);

    /** Thời gian giữ chỗ cho một đơn chờ thanh toán. */
    @Value("${eventhub.booking.hold-duration:PT15M}")
    private Duration holdDuration = Duration.ofMinutes(15);

    @Override
    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request) {
        return create(request, false);
    }

    /**
     * Đặt vé từ lời mời waitlist. Phần giữ chỗ của lời mời đã được trả về kho ngay trước đó trong cùng
     * transaction (TicketType đang bị khóa), nên đơn này lấy đúng phần đó và không bị chặn bởi quy tắc
     * "vé nhả ra ưu tiên waitlist".
     */
    @Override
    @Transactional
    public BookingResponse createBookingFromWaitlistOffer(CreateBookingRequest request) {
        return create(request, true);
    }

    private BookingResponse create(CreateBookingRequest request, boolean fromWaitlistOffer) {
        try {
            return doCreate(request, fromWaitlistOffer);
        } catch (AppException e) {
            bookingMetrics.bookingRejected(e.getErrorCode().name());
            log.info("Booking rejected: {}", e.getErrorCode());
            throw e;
        }
    }

    private BookingResponse doCreate(CreateBookingRequest request, boolean fromWaitlistOffer) {

        requireCustomer();

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        String customerId = currentUserService.getCurrentUserId();
        Map<String, Integer> requestedQuantities = aggregateRequestedQuantities(request.getItems());

        if (!rateLimiter.tryAcquire("booking-create:" + customerId, createRateLimitPerMinute, Duration.ofMinutes(1))) {
            throw new AppException(ErrorCode.TOO_MANY_REQUESTS);
        }

        // Khóa dòng khách hàng: các lần đặt vé song song của cùng một khách chạy lần lượt,
        // nên kiểm tra giới hạn bên dưới không bị vượt. Thứ tự khóa: User → TicketType.
        User customer = userRepository.findByIdForUpdate(customerId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        Instant now = Instant.now();
        if (bookingRepository.countByCustomerAndStatusSince(customerId, BookingStatus.EXPIRED, now.minus(Duration.ofHours(24))) >= maxExpiredPerDay) {
            throw new AppException(ErrorCode.BOOKING_TEMPORARILY_BLOCKED);
        }

        Booking booking = Booking.builder().customer(customer).status(BookingStatus.PENDING_PAYMENT).totalAmount(BigDecimal.ZERO).build();

        List<BookingItem> items = new ArrayList<>();
        String eventId = null;
        BigDecimal totalAmount = BigDecimal.ZERO;
        Map<String, TicketType> ticketTypes = loadTicketTypes(requestedQuantities);

        for (Map.Entry<String, Integer> entry : requestedQuantities.entrySet()) {
            TicketType ticketType = ticketTypes.get(entry.getKey());

            Event event = ticketType.getEvent();
            if (event == null || event.getStatus() != EventStatus.PUBLISHED) {
                throw new AppException(ErrorCode.INVALID_REQUEST);
            }

            if (eventId == null) {
                eventId = event.getId();
            } else if (!eventId.equals(event.getId())) {
                throw new AppException(ErrorCode.INVALID_REQUEST);
            }

            ErrorCode saleBlocked = ticketType.saleBlockedReason(now);
            if (saleBlocked != null) {
                throw new AppException(saleBlocked);
            }

            Integer quantity = entry.getValue();
            validateAvailableQuantity(ticketType, quantity, fromWaitlistOffer);

            BigDecimal subtotal = ticketType.getPrice().multiply(BigDecimal.valueOf(quantity));
            BookingItem item = BookingItem.builder()
                    .booking(booking).
                    ticketType(ticketType)
                    .quantity(quantity)
                    .unitPrice(ticketType.getPrice())
                    .subtotal(subtotal).build();

            items.add(item);
            totalAmount = totalAmount.add(subtotal);
        }

        enforceCustomerLimits(customerId, eventId, ticketTypes.values().iterator().next().getEvent(), requestedQuantities);

        booking.setItems(items);
        // Chụp chính sách hoàn của sự kiện vào đơn: ban tổ chức đổi chính sách sau đó không ảnh hưởng đơn đã mua.
        Event bookedEvent = ticketTypes.values().iterator().next().getEvent();
        if (bookedEvent.getRefundPolicy() != null) {
            booking.setRefundPolicy(bookedEvent.getRefundPolicy());
        }
        booking.setTotalAmount(totalAmount);
        booking.setHoldExpiresAt(now.plus(holdDuration));

        reserveInventory(requestedQuantities);
        Booking savedBooking = bookingRepository.save(booking);

        if (totalAmount.signum() == 0) {
            // Vé miễn phí: không có gì để thanh toán, xác nhận và phát vé ngay trong cùng transaction.
            // VNPay cũng không nhận giao dịch 0đ, nên đơn 0đ không bao giờ được để ở PENDING_PAYMENT.
            savedBooking.setStatus(BookingStatus.CONFIRMED);
            savedBooking = bookingRepository.save(savedBooking);
            List<TicketResponse> tickets = ticketService.issueTicketsForBooking(savedBooking);
            // EmailServiceImpl tự hoãn gửi tới sau commit.
            emailService.sendTicketConfirmationEmail(savedBooking, tickets);
        }

        boolean free = totalAmount.signum() == 0;
        bookingMetrics.bookingCreated(free, fromWaitlistOffer);
        try (LogContext.Scope ignored = LogContext.booking(savedBooking.getId())) {
            log.info("Booking created: event={} tickets={} amount={} status={} holdExpiresAt={}{}",
                    eventId, requestedQuantities.values().stream().mapToInt(Integer::intValue).sum(), totalAmount,
                    savedBooking.getStatus(), savedBooking.getHoldExpiresAt(), fromWaitlistOffer ? " fromWaitlistOffer" : "");
        }

        return toResponse(savedBooking);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public PageResponse<BookingResponse> getMyBookings(Pageable pageable) {

        requireCustomer();

        String customerId = currentUserService.getCurrentUserId();
        Page<BookingResponse> page = bookingRepository.findByCustomerId(customerId, pageable).map(this::toResponse);

        return PageResponse.<BookingResponse>builder().content(page.getContent()).page(page.getNumber()).size(page.getSize()).totalElements(page.getTotalElements()).totalPages(page.getTotalPages()).first(page.isFirst()).last(page.isLast()).build();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public BookingResponse getBooking(String bookingId) {

        requireCustomer();

        Booking booking = bookingRepository.findById(bookingId).orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));

        validateOwner(booking);

        return toResponse(booking);
    }

    @Override
    @Transactional
    public BookingResponse cancelBooking(String bookingId) {

        requireCustomer();

        Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));

        validateOwner(booking);

        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        releaseInventory(booking);
        booking.setStatus(BookingStatus.CANCELLED);
        bookingRepository.save(booking);
        eventPublisher.publishEvent(new BookingHoldEndedEvent(List.of(booking.getId())));
        bookingMetrics.bookingCancelled();
        try (LogContext.Scope ignored = LogContext.booking(booking.getId())) {
            log.info("Booking cancelled by customer; hold released");
        }

        return toResponse(booking);
    }

    @Override
    @Transactional
    public int expirePendingBookings(Instant now) {
        if (now == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        List<Booking> expiredBookings = bookingRepository.findByStatusAndHoldExpiresAtBefore(
                BookingStatus.PENDING_PAYMENT,
                now
        );

        // Khóa hết Booking trước, rồi trả TicketType theo cùng thứ tự ID cho cả batch.
        Map<String, Integer> releasedQuantities = new LinkedHashMap<>();
        for (Booking booking : expiredBookings) {
            aggregateBookedQuantities(booking).forEach((id, quantity) ->
                    releasedQuantities.merge(id, quantity, Integer::sum));
        }
        releaseInventory(releasedQuantities);
        expiredBookings.forEach(booking -> booking.setStatus(BookingStatus.EXPIRED));

        bookingRepository.saveAll(expiredBookings);
        if (!expiredBookings.isEmpty()) {
            eventPublisher.publishEvent(new BookingHoldEndedEvent(expiredBookings.stream().map(Booking::getId).toList()));
            bookingMetrics.bookingsExpired(expiredBookings.size());
            for (Booking booking : expiredBookings) {
                try (LogContext.Scope ignored = LogContext.booking(booking.getId())) {
                    log.info("Booking expired: hold ended at {}", booking.getHoldExpiresAt());
                }
            }
        }

        return expiredBookings.size();
    }

    /** Một đơn chờ thanh toán mỗi sự kiện, và tổng vé (đang giữ + đã mua) không vượt giới hạn của sự kiện. */
    private void enforceCustomerLimits(String customerId, String eventId, Event event, Map<String, Integer> requestedQuantities) {
        if (bookingRepository.countByCustomerAndEventAndStatus(customerId, eventId, BookingStatus.PENDING_PAYMENT) > 0) {
            throw new AppException(ErrorCode.PENDING_BOOKING_EXISTS);
        }
        int limit = event.getMaxTicketsPerCustomer() == null
                ? Event.DEFAULT_MAX_TICKETS_PER_CUSTOMER : event.getMaxTicketsPerCustomer();
        long requested = requestedQuantities.values().stream().mapToLong(Integer::longValue).sum();
        long held = bookingRepository.sumQuantityByCustomerAndEvent(customerId, eventId, ACTIVE_STATUSES);
        if (held + requested > limit) {
            throw new AppException(ErrorCode.TICKET_LIMIT_EXCEEDED);
        }
    }

    private Map<String, Integer> aggregateRequestedQuantities(List<BookingItemRequest> items) {
        Map<String, Integer> requestedQuantities = new LinkedHashMap<>();

        for (BookingItemRequest item : items) {
            if (item.getTicketTypeId() == null || item.getTicketTypeId().isBlank() || item.getQuantity() == null || item.getQuantity() <= 0) {
                throw new AppException(ErrorCode.INVALID_REQUEST);
            }

            requestedQuantities.merge(item.getTicketTypeId(), item.getQuantity(), Integer::sum);
        }

        return requestedQuantities;
    }

    private Map<String, TicketType> loadTicketTypes(Map<String, Integer> requestedQuantities) {
        Map<String, TicketType> ticketTypes = new LinkedHashMap<>();

        requestedQuantities.keySet().stream().sorted().forEach(ticketTypeId -> {
            TicketType ticketType = ticketTypeRepository.findById(ticketTypeId)
                    .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
            ticketTypes.put(ticketTypeId, ticketType);
        });

        return ticketTypes;
    }

    private void validateAvailableQuantity(TicketType ticketType, Integer requestedQuantity, boolean fromWaitlistOffer) {
        if (ticketType.getQuantity() == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        int availableQuantity = ticketType.publicAvailable();
        if (requestedQuantity > availableQuantity) {
            throw new AppException(ErrorCode.NOT_ENOUGH_TICKETS);
        }
        // Vé vừa được nhả ra mà còn người chờ có thể nhận: để waitlist lấy trước (scheduler/listener sẽ mời ngay).
        if (!fromWaitlistOffer && waitlistEntryRepository
                .existsByTicketTypeIdAndStatusAndQuantityLessThanEqual(ticketType.getId(), WaitlistEntryStatus.WAITING, availableQuantity)) {
            throw new AppException(ErrorCode.TICKETS_RESERVED_FOR_WAITLIST);
        }
    }

    private void reserveInventory(Map<String, Integer> requestedQuantities) {
        requestedQuantities.keySet().stream().sorted().forEach(ticketTypeId -> {
            Integer requestedQuantity = requestedQuantities.get(ticketTypeId);
            int updatedRows = ticketTypeRepository.reserveAvailableQuantity(ticketTypeId, requestedQuantity);

            if (updatedRows != 1) {
                throw new AppException(ErrorCode.NOT_ENOUGH_TICKETS);
            }
        });
    }

    private void releaseInventory(Booking booking) {
        releaseInventory(aggregateBookedQuantities(booking));
    }

    private void releaseInventory(Map<String, Integer> bookedQuantities) {
        bookedQuantities.keySet().stream().sorted().forEach(ticketTypeId -> {
            TicketType ticketType = getLockedTicketType(ticketTypeId);
            int soldQuantity = ticketType.getSoldQuantity() == null ? 0 : ticketType.getSoldQuantity();
            int releasedQuantity = bookedQuantities.get(ticketTypeId);

            ticketType.setSoldQuantity(Math.max(0, soldQuantity - releasedQuantity));
            ticketTypeRepository.save(ticketType);
            eventPublisher.publishEvent(new TicketAvailabilityChangedEvent(ticketTypeId));
        });
    }

    private Map<String, Integer> aggregateBookedQuantities(Booking booking) {
        Map<String, Integer> bookedQuantities = new LinkedHashMap<>();

        if (booking.getItems() == null) {
            return bookedQuantities;
        }

        for (BookingItem item : booking.getItems()) {
            if (item.getTicketType() == null || item.getTicketType().getId() == null
                    || item.getQuantity() == null || item.getQuantity() <= 0) {
                throw new AppException(ErrorCode.INVALID_REQUEST);
            }

            bookedQuantities.merge(item.getTicketType().getId(), item.getQuantity(), Integer::sum);
        }

        return bookedQuantities;
    }

    private TicketType getLockedTicketType(String ticketTypeId) {
        return ticketTypeRepository.findByIdForUpdate(ticketTypeId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
    }

    private void requireCustomer() {
        if (currentUserService.getCurrentUserRole() != Role.CUSTOMER) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    private void validateOwner(Booking booking) {
        if (!currentUserService.getCurrentUserId().equals(booking.getCustomer().getId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    private BookingResponse toResponse(Booking booking) {
        List<BookingItemResponse> items = booking.getItems() == null ? List.of() : booking.getItems().stream().map(this::toItemResponse).toList();

        return BookingResponse.builder().id(booking.getId()).customerId(booking.getCustomer().getId()).status(booking.getStatus()).totalAmount(booking.getTotalAmount()).createdAt(booking.getCreatedAt()).holdExpiresAt(booking.getHoldExpiresAt()).items(items).build();
    }

    private BookingItemResponse toItemResponse(BookingItem item) {
        TicketType ticketType = item.getTicketType();
        Event event = ticketType.getEvent();

        return BookingItemResponse.builder().id(item.getId()).ticketTypeId(ticketType.getId()).ticketTypeName(ticketType.getName()).eventId(event.getId()).eventTitle(event.getTitle()).quantity(item.getQuantity()).unitPrice(item.getUnitPrice()).subtotal(item.getSubtotal()).build();
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public PageResponse<BookingResponse> getPendingBookings(Pageable pageable) {
        Page<Booking> page = bookingRepository.findByStatus(BookingStatus.PENDING_PAYMENT, pageable);
        return PageResponse.<BookingResponse>builder()
                .content(page.getContent().stream().map(this::toResponse).toList())
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .build();
    }
}