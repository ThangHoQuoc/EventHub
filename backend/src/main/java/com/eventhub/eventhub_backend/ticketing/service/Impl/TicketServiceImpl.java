package com.eventhub.eventhub_backend.ticketing.service.Impl;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingItem;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.PageResponse;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.common.ratelimit.RateLimiterService;
import com.eventhub.eventhub_backend.ticketing.security.TicketCodes;
import com.eventhub.eventhub_backend.ticketing.security.TicketQrSigner;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.ticketing.entity.TicketStatus;
import com.eventhub.eventhub_backend.ticketing.repository.TicketRepository;
import com.eventhub.eventhub_backend.ticketing.service.TicketService;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import org.springframework.transaction.annotation.Transactional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TicketServiceImpl implements TicketService {

    private final TicketRepository ticketRepository;
    private final CurrentUserService currentUserService;
    private final EmailService emailService;
    private final TicketQrSigner qrSigner;
    private final RateLimiterService rateLimiterService;

    /** Cấp lại QR tối đa 5 lần/giờ/khách: đủ cho người lỡ để lộ QR, không đủ để spam email. */
    private static final int REISSUE_LIMIT_PER_HOUR = 5;

    @Override
    @Transactional
    public List<TicketResponse> issueTicketsForBooking(Booking booking) {
        validateIssuableBooking(booking);

        List<Ticket> existingTickets = ticketRepository.findByBookingId(booking.getId());
        if (!existingTickets.isEmpty()) {
            return existingTickets.stream()
                    .map(this::toResponse)
                    .toList();
        }

        List<Ticket> tickets = new ArrayList<>();

        for (BookingItem item : booking.getItems()) {
            validateBookingItem(item);

            for (int index = 0; index < item.getQuantity(); index++) {
                String ticketCode = TicketCodes.newCode();
                tickets.add(Ticket.builder()
                        .booking(booking)
                        .ticketType(item.getTicketType())
                        .customer(booking.getCustomer())
                        .ticketCode(ticketCode)
                        .shortCode(TicketCodes.shortCode(ticketCode))
                        .qrVersion(1)
                        .status(TicketStatus.VALID)
                        .build());
            }
        }

        return ticketRepository.saveAll(tickets).stream()
                .map(this::toResponse)
                .toList();
    }

    // open-in-view tắt: phải đọc loại vé/sự kiện (lazy) trong transaction.
    @Override
    @Transactional(readOnly = true)
    public PageResponse<TicketResponse> getMyTickets(Pageable pageable) {
        requireCustomer();

        String customerId = currentUserService.getCurrentUserId();
        Page<TicketResponse> page = ticketRepository.findByCustomerId(customerId, pageable)
                .map(this::toResponse);

        return PageResponse.<TicketResponse>builder()
                .content(page.getContent())
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public TicketResponse getMyTicket(String ticketId) {
        requireCustomer();

        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_NOT_FOUND));

        validateOwner(ticket);

        return toResponse(ticket);
    }

    @Override
    @Transactional // email đi qua outbox (ghi DB)
    public void resendTicketEmail(String ticketCode) {
        if (!StringUtils.hasText(ticketCode)) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        Ticket ticket = ticketRepository.findByTicketCode(TicketCodes.normalize(ticketCode))
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_NOT_FOUND));

        Role role = currentUserService.getCurrentUserRole();
        if (role == Role.ADMIN) {
            // Admin allowed
        } else if (role == Role.CUSTOMER) {
            validateOwner(ticket);
        } else if (role == Role.ORGANIZER) {
            Event event = ticket.getTicketType().getEvent();
            if (event == null || event.getOrganizer() == null
                    || !currentUserService.getCurrentUserId().equals(event.getOrganizer().getId())) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
        } else {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        if (emailService != null) {
            emailService.sendSingleTicketEmail(ticket, qrPayload(ticket));
        }
    }

    @Override
    @Transactional
    public TicketResponse reissueQr(String ticketId) {
        requireCustomer();
        String customerId = currentUserService.getCurrentUserId();
        if (!rateLimiterService.tryAcquire("ticket-qr-reissue:" + customerId, REISSUE_LIMIT_PER_HOUR, Duration.ofHours(1))) {
            throw new AppException(ErrorCode.TOO_MANY_REQUESTS);
        }

        Ticket ticket = ticketRepository.findByIdForUpdate(ticketId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_NOT_FOUND));
        validateOwner(ticket);
        if (ticket.getStatus() != TicketStatus.VALID) {
            throw new AppException(ErrorCode.TICKET_NOT_REISSUABLE);
        }

        // QR cũ (ảnh chụp màn hình, bản đã chuyển cho người khác) bị từ chối từ lúc này.
        ticket.setQrVersion(ticket.getQrVersion() + 1);
        Ticket saved = ticketRepository.save(ticket);
        if (emailService != null) {
            emailService.sendSingleTicketEmail(saved, qrPayload(saved));
        }
        return toResponse(saved);
    }

    private void validateIssuableBooking(Booking booking) {
        if (booking == null || !StringUtils.hasText(booking.getId())
                || booking.getStatus() != BookingStatus.CONFIRMED
                || booking.getCustomer() == null
                || booking.getItems() == null || booking.getItems().isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    private void validateBookingItem(BookingItem item) {
        if (item == null || item.getTicketType() == null
                || item.getQuantity() == null || item.getQuantity() <= 0) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    private void requireCustomer() {
        if (currentUserService.getCurrentUserRole() != Role.CUSTOMER) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    private void validateOwner(Ticket ticket) {
        if (ticket.getCustomer() == null
                || !currentUserService.getCurrentUserId().equals(ticket.getCustomer().getId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    private String qrPayload(Ticket ticket) {
        return qrSigner.sign(ticket.getId(), ticket.getTicketType().getEvent().getId(), ticket.getQrVersion());
    }

    private TicketResponse toResponse(Ticket ticket) {
        TicketType ticketType = ticket.getTicketType();
        Event event = ticketType.getEvent();
        User customer = ticket.getCustomer();

        return TicketResponse.builder()
                .id(ticket.getId())
                .ticketCode(ticket.getTicketCode())
                .qrPayload(qrSigner.sign(ticket.getId(), event.getId(), ticket.getQrVersion()))
                .qrVersion(ticket.getQrVersion())
                .status(ticket.getStatus())
                .bookingId(ticket.getBooking().getId())
                .customerId(customer.getId())
                .ticketTypeId(ticketType.getId())
                .ticketTypeName(ticketType.getName())
                .eventId(event.getId())
                .eventTitle(event.getTitle())
                .issuedAt(ticket.getCreatedAt())
                .checkedInAt(ticket.getCheckedInAt())
                .build();
    }
}
