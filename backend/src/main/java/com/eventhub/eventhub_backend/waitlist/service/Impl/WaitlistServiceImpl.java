package com.eventhub.eventhub_backend.waitlist.service.Impl;

import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.PageResponse;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import com.eventhub.eventhub_backend.waitlist.dto.request.JoinWaitlistRequest;
import com.eventhub.eventhub_backend.waitlist.dto.response.WaitlistEntryResponse;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntry;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus;
import com.eventhub.eventhub_backend.waitlist.repository.WaitlistEntryRepository;
import com.eventhub.eventhub_backend.waitlist.repository.WaitlistOfferRepository;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOffer;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOfferStatus;
import com.eventhub.eventhub_backend.ticket.event.TicketAvailabilityChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import com.eventhub.eventhub_backend.waitlist.service.WaitlistService;
import jakarta.transaction.Transactional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class WaitlistServiceImpl implements WaitlistService {

    public static final List<WaitlistEntryStatus> ACTIVE_STATUSES = List.of(
            WaitlistEntryStatus.WAITING,
            WaitlistEntryStatus.OFFERED
    );

    private final WaitlistEntryRepository waitlistEntryRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final WaitlistOfferRepository waitlistOfferRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public WaitlistEntryResponse joinWaitlist(String ticketTypeId, JoinWaitlistRequest request) {
        requireCustomer();
        validateJoinRequest(ticketTypeId, request);

        String customerId = currentUserService.getCurrentUserId();
        User customer = userRepository.findById(customerId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        TicketType ticketType = ticketTypeRepository.findByIdForUpdate(ticketTypeId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));

        validateJoinableTicketType(ticketType);

        // Không cho xếp hàng xin nhiều vé hơn mức được mua: lời mời đó sẽ không bao giờ đổi thành đơn được.
        Integer limit = ticketType.getEvent().getMaxTicketsPerCustomer();
        if (limit != null && request.getQuantity() > limit) {
            throw new AppException(ErrorCode.TICKET_LIMIT_EXCEEDED);
        }

        if (waitlistEntryRepository.existsByCustomerIdAndTicketTypeIdAndStatusIn(
                customerId,
                ticketTypeId,
                ACTIVE_STATUSES
        )) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        WaitlistEntry entry = WaitlistEntry.builder()
                .customer(customer)
                .ticketType(ticketType)
                .quantity(request.getQuantity())
                .status(WaitlistEntryStatus.WAITING)
                .build();

        return toResponse(waitlistEntryRepository.save(entry));
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public PageResponse<WaitlistEntryResponse> getMyWaitlist(Pageable pageable) {
        requireCustomer();

        String customerId = currentUserService.getCurrentUserId();
        Page<WaitlistEntryResponse> page = waitlistEntryRepository.findByCustomerId(customerId, pageable)
                .map(this::toResponse);

        return PageResponse.<WaitlistEntryResponse>builder()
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
    @Transactional
    public WaitlistEntryResponse leaveWaitlist(String entryId) {
        requireCustomer();
        String typeId = waitlistEntryRepository.findTicketTypeIdById(entryId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        // Cùng thứ tự khóa với luồng lời mời: TicketType trước.
        TicketType type = ticketTypeRepository.findByIdForUpdate(typeId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
        WaitlistEntry entry = waitlistEntryRepository.findById(entryId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        if (!entry.getCustomer().getId().equals(currentUserService.getCurrentUserId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if (entry.getStatus() == WaitlistEntryStatus.CANCELLED) {
            return toResponse(entry);
        }
        if (!ACTIVE_STATUSES.contains(entry.getStatus())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        boolean releasedHold = false;
        if (entry.getStatus() == WaitlistEntryStatus.OFFERED) {
            WaitlistOffer offer = waitlistOfferRepository.findFirstByWaitlistEntryIdAndStatus(entryId, WaitlistOfferStatus.CREATED).orElse(null);
            if (offer != null) {
                offer.setStatus(WaitlistOfferStatus.SKIPPED);
                waitlistOfferRepository.save(offer);
                type.setOfferedQuantity(Math.max(0, type.getOfferedQuantity() - offer.getQuantity()));
                ticketTypeRepository.save(type);
                releasedHold = true;
            }
        }
        entry.setStatus(WaitlistEntryStatus.CANCELLED);
        waitlistEntryRepository.save(entry);
        if (releasedHold) {
            // Mời người tiếp theo sau khi commit.
            eventPublisher.publishEvent(new TicketAvailabilityChangedEvent(typeId));
        }
        return toResponse(entry);
    }

    @Override
    @Transactional
    public int closeWaitlistForTicketType(String ticketTypeId) {
        TicketType type = ticketTypeRepository.findByIdForUpdate(ticketTypeId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
        for (WaitlistOffer offer : waitlistOfferRepository.findByTicketTypeIdAndStatus(ticketTypeId, WaitlistOfferStatus.CREATED)) {
            offer.setStatus(WaitlistOfferStatus.EXPIRED);
            waitlistOfferRepository.save(offer);
        }
        type.setOfferedQuantity(0);
        ticketTypeRepository.save(type);
        int closed = 0;
        for (String id : waitlistEntryRepository.findIdsByTicketTypeAndStatusIn(ticketTypeId, ACTIVE_STATUSES)) {
            WaitlistEntry entry = waitlistEntryRepository.findById(id).orElseThrow();
            entry.setStatus(WaitlistEntryStatus.EXPIRED);
            waitlistEntryRepository.save(entry);
            closed++;
        }
        return closed;
    }

    private void requireCustomer() {
        if (currentUserService.getCurrentUserRole() != Role.CUSTOMER) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    private void validateJoinRequest(String ticketTypeId, JoinWaitlistRequest request) {
        if (!StringUtils.hasText(ticketTypeId)
                || request == null
                || request.getQuantity() == null
                || request.getQuantity() <= 0) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    private void validateJoinableTicketType(TicketType ticketType) {
        Event event = ticketType.getEvent();
        if (event == null || event.getStatus() != EventStatus.PUBLISHED) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        // Ngoài cửa sổ bán hoặc đang tạm dừng thì không xếp hàng.
        ErrorCode saleBlocked = ticketType.saleBlockedReason(java.time.Instant.now());
        if (saleBlocked != null) {
            throw new AppException(saleBlocked);
        }

        // Còn vé bán công khai thì mua luôn, không cần xếp hàng.
        if (ticketType.publicAvailable() > 0) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    private WaitlistEntryResponse toResponse(WaitlistEntry entry) {
        TicketType ticketType = entry.getTicketType();
        Event event = ticketType.getEvent();

        return WaitlistEntryResponse.builder()
                .id(entry.getId())
                .customerId(entry.getCustomer().getId())
                .ticketTypeId(ticketType.getId())
                .ticketTypeName(ticketType.getName())
                .eventId(event.getId())
                .eventTitle(event.getTitle())
                .quantity(entry.getQuantity())
                .status(entry.getStatus())
                .position(entry.getStatus() == WaitlistEntryStatus.WAITING && entry.getCreatedAt() != null
                        ? waitlistEntryRepository.countAhead(ticketType.getId(), WaitlistEntryStatus.WAITING, entry.getCreatedAt(), entry.getId()) + 1
                        : null)
                .createdAt(entry.getCreatedAt())
                .build();
    }
}
