package com.eventhub.eventhub_backend.refund;

import com.eventhub.eventhub_backend.refund.entity.Refund;
import com.eventhub.eventhub_backend.refund.entity.RefundPolicy;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class RefundRulesTest {

    private final Instant start = Instant.parse("2027-01-10T12:00:00Z");

    @Test
    void stateMachineAllowsOnlyDocumentedTransitions() {
        assertTrue(RefundStatus.REQUESTED.canTransitionTo(RefundStatus.APPROVED));
        assertTrue(RefundStatus.REQUESTED.canTransitionTo(RefundStatus.REJECTED));
        assertFalse(RefundStatus.REQUESTED.canTransitionTo(RefundStatus.PROCESSING), "Không nhảy cóc qua duyệt");
        assertFalse(RefundStatus.REQUESTED.canTransitionTo(RefundStatus.SUCCEEDED));
        assertTrue(RefundStatus.APPROVED.canTransitionTo(RefundStatus.PROCESSING));
        assertFalse(RefundStatus.APPROVED.canTransitionTo(RefundStatus.REJECTED));
        assertTrue(RefundStatus.PROCESSING.canTransitionTo(RefundStatus.FAILED));
        assertFalse(RefundStatus.PROCESSING.canTransitionTo(RefundStatus.APPROVED));
        assertTrue(RefundStatus.FAILED.canTransitionTo(RefundStatus.APPROVED));
        assertTrue(RefundStatus.SUCCEEDED.isTerminal());
        assertTrue(RefundStatus.REJECTED.isTerminal());
        for (RefundStatus s : RefundStatus.values()) {
            assertFalse(RefundStatus.SUCCEEDED.canTransitionTo(s));
        }
    }

    @Test
    void transitionToThrowsOnIllegalMove() {
        Refund refund = Refund.builder().status(RefundStatus.SUCCEEDED).build();
        assertThrows(IllegalStateException.class, () -> refund.transitionTo(RefundStatus.PROCESSING));
        Refund requested = Refund.builder().status(RefundStatus.REQUESTED).build();
        requested.transitionTo(RefundStatus.APPROVED);
        assertEquals(RefundStatus.APPROVED, requested.getStatus());
    }

    @Test
    void policyPercentages() {
        assertEquals(0, RefundPolicy.NO_REFUND.refundPercent(start.minus(Duration.ofDays(30)), start));
        assertEquals(100, RefundPolicy.FLEXIBLE.refundPercent(start.minus(Duration.ofHours(24)), start));
        assertEquals(0, RefundPolicy.FLEXIBLE.refundPercent(start.minus(Duration.ofHours(23)), start));
        assertEquals(100, RefundPolicy.STANDARD.refundPercent(start.minus(Duration.ofDays(7)), start));
        assertEquals(50, RefundPolicy.STANDARD.refundPercent(start.minus(Duration.ofDays(6)), start));
        assertEquals(50, RefundPolicy.STANDARD.refundPercent(start.minus(Duration.ofHours(48)), start));
        assertEquals(0, RefundPolicy.STANDARD.refundPercent(start.minus(Duration.ofHours(47)), start));
        assertEquals(0, RefundPolicy.FLEXIBLE.refundPercent(start.plusSeconds(1), start), "Sự kiện đã bắt đầu");
    }

    @Test
    void amountRoundsDownToWholeDong() {
        assertEquals(0, new BigDecimal("75000").compareTo(RefundPolicy.amountFor(new BigDecimal("150001"), 50)));
        assertEquals(0, BigDecimal.ZERO.compareTo(RefundPolicy.amountFor(new BigDecimal("150000"), 0)));
    }
}
