package com.eventhub.eventhub_backend.payment.reconciliation;

/** Tóm tắt một lượt đối soát. */
public record ReconciliationRunResult(int checked, int confirmed, int failed, int stillPending, int errors, int mismatches) {
}
