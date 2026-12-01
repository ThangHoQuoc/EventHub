package com.eventhub.eventhub_backend.ticket.service.Impl;

import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.ticket.dto.request.CreateTicketTypeRequest;
import com.eventhub.eventhub_backend.ticket.dto.request.UpdateTicketTypeRequest;
import com.eventhub.eventhub_backend.ticket.dto.response.TicketTypeResponse;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticket.event.TicketAvailabilityChangedEvent;
import com.eventhub.eventhub_backend.ticket.mapper.TicketTypeMapper;
import com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository;
import com.eventhub.eventhub_backend.ticket.service.TicketTypeService;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;

/**
 * Loại vé. Trước khi công khai thì sửa tự do; sau khi công khai (mục 4.3 kế hoạch nâng cấp):
 *
 * <ul>
 *   <li>tăng số lượng: được, và mời waitlist ngay;</li>
 *   <li>giảm số lượng: được, nhưng không thấp hơn đã bán + đang giữ + đang mời waitlist;</li>
 *   <li>thêm loại vé, tạm dừng/mở lại, ẩn/hiện, đổi cửa sổ bán: được;</li>
 *   <li>đổi giá: được, chỉ áp dụng cho đơn mới (đơn cũ đã lưu đơn giá);</li>
 *   <li>xóa: chỉ khi chưa từng có đơn nào; nếu có thì ẩn hoặc tạm dừng.</li>
 * </ul>
 * Sự kiện đã hủy/kết thúc thì không sửa được nữa.
 */
@Service
@RequiredArgsConstructor
public class TicketTypeServiceImpl implements TicketTypeService {

    private final CurrentUserService currentUserService;
    private final TicketTypeMapper ticketTypeMapper;
    private final TicketTypeRepository ticketTypeRepository;
    private final EventRepository eventRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public TicketTypeResponse createTicketType(String eventId, CreateTicketTypeRequest request) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
        requireManager(event);
        requireEditable(event);

        boolean exist = ticketTypeRepository.findByEventId(eventId).stream()
                .anyMatch(ticketType -> ticketType.getName().equalsIgnoreCase(request.getName()));
        if (exist) {
            throw new AppException(ErrorCode.TICKET_TYPE_ALREADY_EXIST);
        }
        validateWindow(request.getSaleStartAt(), request.getSaleEndAt(), event);

        TicketType result = ticketTypeMapper.toTicketType(request);
        result.setEvent(event);
        result.setSoldQuantity(0);
        result.setOfferedQuantity(0);
        result.setSalesPaused(false);
        result.setHidden(Boolean.TRUE.equals(request.getHidden()));
        ticketTypeRepository.save(result);
        return ticketTypeMapper.toTicketTypeResponse(result);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TicketTypeResponse> getTicketTypesByEvent(String eventId) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
        boolean manager = isManager(event);
        return ticketTypeRepository.findByEventId(eventId).stream()
                // Loại vé ẩn (vé mời) chỉ hiện cho ban tổ chức/admin.
                .filter(type -> manager || !Boolean.TRUE.equals(type.getHidden()))
                .map(ticketTypeMapper::toTicketTypeResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public TicketTypeResponse getTicketTypeById(String ticketTypeId) {
        TicketType ticketType = ticketTypeRepository.findById(ticketTypeId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
        return ticketTypeMapper.toTicketTypeResponse(ticketType);
    }

    @Override
    @Transactional
    public TicketTypeResponse updateTicketType(String ticketTypeId, UpdateTicketTypeRequest request) {
        TicketType unlocked = ticketTypeRepository.findById(ticketTypeId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
        Event event = unlocked.getEvent();
        requireManager(event);
        requireEditable(event);

        // Khóa dòng: số đã bán/đang giữ đổi liên tục khi đang mở bán.
        TicketType ticketType = ticketTypeRepository.findByIdForUpdate(ticketTypeId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));

        if (request.getName() != null) {
            if (!StringUtils.hasText(request.getName())) {
                throw new AppException(ErrorCode.INVALID_REQUEST);
            }
            boolean exist = ticketTypeRepository.findByEventId(event.getId()).stream()
                    .anyMatch(item -> !item.getId().equals(ticketType.getId()) && item.getName().equalsIgnoreCase(request.getName()));
            if (exist) {
                throw new AppException(ErrorCode.TICKET_TYPE_ALREADY_EXIST);
            }
            ticketType.setName(request.getName());
        }
        if (request.getDescription() != null) {
            ticketType.setDescription(request.getDescription());
        }
        if (request.getPrice() != null) {
            // Đơn đã tạo giữ nguyên đơn giá đã lưu trong BookingItem.
            ticketType.setPrice(request.getPrice());
        }

        boolean capacityAdded = false;
        if (request.getQuantity() != null) {
            int sold = ticketType.getSoldQuantity() == null ? 0 : ticketType.getSoldQuantity();
            int offered = ticketType.getOfferedQuantity() == null ? 0 : ticketType.getOfferedQuantity();
            if (request.getQuantity() < sold + offered) {
                throw new AppException(ErrorCode.TICKET_QUANTITY_BELOW_RESERVED);
            }
            capacityAdded = ticketType.getQuantity() != null && request.getQuantity() > ticketType.getQuantity();
            ticketType.setQuantity(request.getQuantity());
        }

        Instant start = request.getSaleStartAt() != null ? request.getSaleStartAt() : ticketType.getSaleStartAt();
        Instant end = request.getSaleEndAt() != null ? request.getSaleEndAt() : ticketType.getSaleEndAt();
        validateWindow(start, end, event);
        ticketType.setSaleStartAt(start);
        ticketType.setSaleEndAt(end);

        boolean resumed = false;
        if (request.getSalesPaused() != null) {
            resumed = Boolean.TRUE.equals(ticketType.getSalesPaused()) && !request.getSalesPaused();
            ticketType.setSalesPaused(request.getSalesPaused());
        }
        if (request.getHidden() != null) {
            ticketType.setHidden(request.getHidden());
        }

        ticketTypeRepository.save(ticketType);
        if ((capacityAdded || resumed) && event.getStatus() == EventStatus.PUBLISHED) {
            // Thêm chỗ hoặc mở lại bán: mời người đang chờ trước (sau commit).
            eventPublisher.publishEvent(new TicketAvailabilityChangedEvent(ticketType.getId()));
        }
        return ticketTypeMapper.toTicketTypeResponse(ticketType);
    }

    @Override
    @Transactional
    public void deleteTicketType(String ticketTypeId) {
        TicketType ticketType = ticketTypeRepository.findByIdForUpdate(ticketTypeId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
        Event event = ticketType.getEvent();
        requireManager(event);
        requireEditable(event);

        if ((ticketType.getSoldQuantity() != null && ticketType.getSoldQuantity() > 0)
                || ticketTypeRepository.hasBookings(ticketTypeId)) {
            throw new AppException(ErrorCode.TICKET_TYPE_IN_USE);
        }
        if (event.getStatus() == EventStatus.PUBLISHED
                && ticketTypeRepository.findByEventId(event.getId()).size() <= 1) {
            // Sự kiện đang bán phải còn ít nhất một loại vé.
            throw new AppException(ErrorCode.EVENT_HAS_NO_TICKET_TYPES);
        }
        ticketTypeRepository.delete(ticketType);
    }

    private void requireManager(Event event) {
        Role role = currentUserService.getCurrentUserRole();
        if (role == Role.ADMIN) {
            return;
        }
        if (role != Role.ORGANIZER || !currentUserService.getCurrentUserId().equals(event.getOrganizer().getId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    private static void requireEditable(Event event) {
        if (event.getStatus() != EventStatus.DRAFT && event.getStatus() != EventStatus.PUBLISHED) {
            throw new AppException(ErrorCode.EVENT_CANNOT_BE_UPDATED);
        }
    }

    private static void validateWindow(Instant start, Instant end, Event event) {
        if (start != null && end != null && !start.isBefore(end)) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        // Không bán sau khi sự kiện kết thúc.
        if (end != null && event.getEndAt() != null && end.isAfter(event.getEndAt())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** Người xem là admin hoặc chủ sự kiện; khách vãng lai (chưa đăng nhập) thì không. */
    private boolean isManager(Event event) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return false;
        }
        try {
            Role role = currentUserService.getCurrentUserRole();
            return role == Role.ADMIN || (role == Role.ORGANIZER && event.getOrganizer() != null
                    && event.getOrganizer().getId().equals(currentUserService.getCurrentUserId()));
        } catch (RuntimeException e) {
            return false;
        }
    }
}
