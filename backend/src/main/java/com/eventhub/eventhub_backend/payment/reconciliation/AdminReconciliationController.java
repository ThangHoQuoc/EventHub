package com.eventhub.eventhub_backend.payment.reconciliation;

import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/reconciliation")
@PreAuthorize("hasRole('ADMIN')")
public class AdminReconciliationController {

    private final ReconciliationReportService reportService;
    private final PaymentReconciliationService reconciliationService;

    @GetMapping("/report")
    public ApiResponse<ReconciliationReport> report() {
        return ApiResponse.<ReconciliationReport>builder()
                .code(ErrorCode.SUCCESS.getCode())
                .message("Reconciliation report generated")
                .result(reportService.build())
                .build();
    }

    /** Chạy một lượt đối soát ngay (không chờ lịch 5 phút). */
    @PostMapping("/run")
    public ApiResponse<ReconciliationRunResult> run() {
        return ApiResponse.<ReconciliationRunResult>builder()
                .code(ErrorCode.SUCCESS.getCode())
                .message("Reconciliation run finished")
                .result(reconciliationService.reconcile(Instant.now()))
                .build();
    }
}
