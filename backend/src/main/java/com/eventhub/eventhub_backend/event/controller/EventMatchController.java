package com.eventhub.eventhub_backend.event.controller;

import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.ratelimit.RateLimiterService;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import com.eventhub.eventhub_backend.event.dto.request.EventMatchRequest;
import com.eventhub.eventhub_backend.event.dto.response.EventMatchResponse;
import com.eventhub.eventhub_backend.event.service.EventMatchingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class EventMatchController {

    private final EventMatchingService eventMatchingService;
    private final RateLimiterService rateLimiter;

    /** Endpoint công khai và có thể gọi AI trả phí, nên giới hạn theo IP. */
    @Value("${eventhub.ai.match.max-per-ip-per-minute:10}")
    private int maxPerIpPerMinute = 10;

    @PostMapping("/match")
    public ApiResponse<EventMatchResponse> matchEvents(@Valid @RequestBody EventMatchRequest request,
                                                       HttpServletRequest servletRequest) {
        if (!rateLimiter.tryAcquire("event-match:" + servletRequest.getRemoteAddr(), maxPerIpPerMinute, Duration.ofMinutes(1))) {
            throw new AppException(ErrorCode.TOO_MANY_REQUESTS);
        }
        EventMatchResponse response = eventMatchingService.matchEvents(request);
        return ApiResponse.<EventMatchResponse>builder()
                .code(1000)
                .message("Events matched successfully")
                .result(response)
                .build();
    }
}
