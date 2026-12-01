package com.eventhub.eventhub_backend.checkin.service;

import com.eventhub.eventhub_backend.checkin.entity.EventStaffStatus;
import com.eventhub.eventhub_backend.checkin.repository.EventStaffRepository;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Ai được soát vé của một sự kiện: admin, organizer sở hữu sự kiện, hoặc nhân viên soát vé đang ACTIVE. */
@Service
@RequiredArgsConstructor
public class CheckInAccessService {

    public enum Access { ADMIN, OWNER, STAFF }

    private final CurrentUserService currentUserService;
    private final EventStaffRepository eventStaffRepository;

    public Access requireScanAccess(Event event) {
        Role role = currentUserService.getCurrentUserRole();
        String userId = currentUserService.getCurrentUserId();
        if (role == Role.ADMIN) {
            return Access.ADMIN;
        }
        if (isOwner(event, userId)) {
            return Access.OWNER;
        }
        if (eventStaffRepository.existsByEventIdAndUserIdAndStatus(event.getId(), userId, EventStaffStatus.ACTIVE)) {
            return Access.STAFF;
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    /** Quản lý nhân viên soát vé: chỉ admin hoặc organizer sở hữu sự kiện (nhân viên không mời được người khác). */
    public void requireManageAccess(Event event) {
        Role role = currentUserService.getCurrentUserRole();
        if (role == Role.ADMIN) {
            return;
        }
        if (role == Role.ORGANIZER && isOwner(event, currentUserService.getCurrentUserId())) {
            return;
        }
        throw new AppException(ErrorCode.UNAUTHORIZED);
    }

    private boolean isOwner(Event event, String userId) {
        return event.getOrganizer() != null && userId != null && userId.equals(event.getOrganizer().getId());
    }
}
