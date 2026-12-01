package com.eventhub.eventhub_backend.payment;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingItem;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.payment.config.VNPayConfig;
import com.eventhub.eventhub_backend.payment.dto.request.ConfirmPaymentRequest;
import com.eventhub.eventhub_backend.payment.dto.request.CreatePaymentUrlRequest;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentResponse;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentUrlResponse;
import com.eventhub.eventhub_backend.payment.entity.Payment;
import com.eventhub.eventhub_backend.payment.entity.PaymentStatus;
import com.eventhub.eventhub_backend.payment.repository.PaymentRepository;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.common.audit.AuditService;
import org.mockito.ArgumentCaptor;
import com.eventhub.eventhub_backend.payment.service.Impl.PaymentServiceImpl;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticketing.service.TicketService;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PaymentServiceImplTest {

    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final TicketService ticketService = mock(TicketService.class);
    private final CurrentUserService currentUserService = mock(CurrentUserService.class);
    private final EmailService emailService = mock(EmailService.class);
    private final VNPayConfig vnpayConfig = new VNPayConfig();
    private final PaymentAttemptRepository attemptRepository = mock(PaymentAttemptRepository.class);
    private final AuditService auditService = mock(AuditService.class);

    private PaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(vnpayConfig, "vnpTmnCode", "TESTTMN1");
        ReflectionTestUtils.setField(vnpayConfig, "vnpHashSecret", "TEST_ONLY_VNPAY_HASH_SECRET_0000");
        ReflectionTestUtils.setField(vnpayConfig, "vnpPayUrl", "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html");
        ReflectionTestUtils.setField(vnpayConfig, "vnpReturnUrl", "http://localhost:5173/payment/result");

        // Luồng VNPay đã chuyển sang VnpayPaymentServiceImpl; test ở VnpayPaymentFlowTest (PostgreSQL thật).
        when(currentUserService.getCurrentUserId()).thenReturn("admin-1");
        paymentService = new PaymentServiceImpl(
                bookingRepository,
                paymentRepository,
                attemptRepository,
                ticketService,
                emailService,
                auditService,
                currentUserService
        );
    }

    @Test
    void confirmPayment_shouldConfirmPendingBookingWithoutChangingReservedInventory() {
        TicketType vip = createTicketType("ticket-type-1", 100, 27);
        Booking booking = createBooking("booking-1", BookingStatus.PENDING_PAYMENT, vip, 2);
        ConfirmPaymentRequest request = createRequest("booking-1", "MANUAL", "tx-1");

        when(paymentRepository.findByProviderAndProviderTransactionId("MANUAL", "tx-1"))
                .thenReturn(Optional.empty());
        when(bookingRepository.findByIdForUpdate("booking-1")).thenReturn(Optional.of(booking));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> {
            Payment payment = invocation.getArgument(0);
            payment.setId("payment-1");
            return payment;
        });

        PaymentResponse response = paymentService.confirmPayment(request);

        assertThat(response.getId()).isEqualTo("payment-1");
        assertThat(response.getBookingId()).isEqualTo("booking-1");
        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(response.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(response.getAmount()).isEqualByComparingTo(BigDecimal.valueOf(1000000));
        assertThat(vip.getSoldQuantity()).isEqualTo(27);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verify(bookingRepository).save(booking);
        verify(paymentRepository).save(any(Payment.class));
        verify(ticketService).issueTicketsForBooking(booking);
        ArgumentCaptor<PaymentAttempt> attempt = ArgumentCaptor.forClass(PaymentAttempt.class);
        verify(attemptRepository).save(attempt.capture());
        assertThat(attempt.getValue().getStatus()).isEqualTo(PaymentAttemptStatus.SUCCESS);
        assertThat(attempt.getValue().getTxnRef()).isEqualTo("M:MANUAL:tx-1");
        verify(auditService).record(eq("admin-1"), eq("PAYMENT_MANUAL_CONFIRM"), eq("BOOKING"), eq("booking-1"),
                org.mockito.ArgumentMatchers.contains("reason=khách chuyển khoản"));
    }

    @Test
    void confirmPayment_shouldRejectAmountThatDoesNotMatchBookingTotal() {
        TicketType vip = createTicketType("ticket-type-1", 100, 27);
        Booking booking = createBooking("booking-1", BookingStatus.PENDING_PAYMENT, vip, 2);
        ConfirmPaymentRequest request = createRequest("booking-1", "MANUAL", "tx-1");
        request.setAmount(BigDecimal.valueOf(999999));

        when(paymentRepository.findByProviderAndProviderTransactionId("MANUAL", "tx-1")).thenReturn(Optional.empty());
        when(bookingRepository.findByIdForUpdate("booking-1")).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> paymentService.confirmPayment(request))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        verify(paymentRepository, never()).save(any(Payment.class));
        verify(auditService, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void confirmPayment_shouldRequireReason() {
        ConfirmPaymentRequest request = createRequest("booking-1", "MANUAL", "tx-1");
        request.setReason("  ");
        assertThatThrownBy(() -> paymentService.confirmPayment(request))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    void confirmPayment_shouldRejectBookingThatIsNotPendingPayment() {
        TicketType vip = createTicketType("ticket-type-1", 100, 25);
        Booking booking = createBooking("booking-1", BookingStatus.CANCELLED, vip, 2);
        ConfirmPaymentRequest request = createRequest("booking-1", "MANUAL", "tx-1");

        when(paymentRepository.findByProviderAndProviderTransactionId("MANUAL", "tx-1"))
                .thenReturn(Optional.empty());
        when(bookingRepository.findByIdForUpdate("booking-1")).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> paymentService.confirmPayment(request))
                .isInstanceOf(AppException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_REQUEST);

        assertThat(vip.getSoldQuantity()).isEqualTo(25);
        verify(bookingRepository, never()).save(booking);
        verify(paymentRepository, never()).save(any(Payment.class));
        verify(ticketService, never()).issueTicketsForBooking(any(Booking.class));
    }

    private ConfirmPaymentRequest createRequest(String bookingId, String provider, String providerTransactionId) {
        return ConfirmPaymentRequest.builder()
                .bookingId(bookingId)
                .provider(provider)
                .providerTransactionId(providerTransactionId)
                .amount(BigDecimal.valueOf(1000000))
                .reason("khách chuyển khoản")
                .build();
    }

    private Booking createBooking(String id, BookingStatus status, TicketType ticketType, int quantity) {
        Booking booking = Booking.builder()
                .customer(createCustomer("customer-1"))
                .status(status)
                .totalAmount(ticketType.getPrice().multiply(BigDecimal.valueOf(quantity)))
                .build();
        booking.setId(id);

        BookingItem item = BookingItem.builder()
                .booking(booking)
                .ticketType(ticketType)
                .quantity(quantity)
                .unitPrice(ticketType.getPrice())
                .subtotal(ticketType.getPrice().multiply(BigDecimal.valueOf(quantity)))
                .build();
        item.setId("booking-item-1");
        booking.setItems(List.of(item));

        return booking;
    }

    private TicketType createTicketType(String id, int quantity, int soldQuantity) {
        TicketType ticketType = TicketType.builder()
                .name("VIP")
                .price(BigDecimal.valueOf(500000))
                .quantity(quantity)
                .soldQuantity(soldQuantity)
                .event(createEvent())
                .build();
        ticketType.setId(id);
        return ticketType;
    }

    private Event createEvent() {
        Event event = Event.builder()
                .title("Java Workshop")
                .status(EventStatus.PUBLISHED)
                .startAt(Instant.now().plusSeconds(3600))
                .endAt(Instant.now().plusSeconds(7200))
                .build();
        event.setId("event-1");
        return event;
    }

    private User createCustomer(String id) {
        User customer = User.builder()
                .role(Role.CUSTOMER)
                .build();
        customer.setId(id);
        return customer;
    }
}
