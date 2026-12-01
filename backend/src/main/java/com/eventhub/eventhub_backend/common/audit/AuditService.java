package com.eventhub.eventhub_backend.common.audit;

import com.eventhub.eventhub_backend.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Ghi audit log trong transaction của thao tác: thao tác rollback thì dòng log cũng không còn. */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository repository;
    private final UserRepository userRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String actorId, String action, String targetType, String targetId, String details) {
        repository.save(AuditLog.builder()
                .actor(actorId != null ? userRepository.getReferenceById(actorId) : null)
                .action(action)
                .targetType(targetType)
                .targetId(targetId)
                .details(details)
                .build());
    }
}
