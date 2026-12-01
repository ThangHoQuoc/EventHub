package com.eventhub.eventhub_backend.booking.service;

import com.eventhub.eventhub_backend.booking.dto.request.CreateBookingRequest;
import com.eventhub.eventhub_backend.booking.dto.response.BookingResponse;
import com.eventhub.eventhub_backend.common.response.PageResponse;
import org.springframework.data.domain.Pageable;

import java.time.Instant;

public interface BookingService {

    BookingResponse createBooking(CreateBookingRequest request);

    BookingResponse createBookingFromWaitlistOffer(CreateBookingRequest request);

    PageResponse<BookingResponse> getMyBookings(Pageable pageable);

    BookingResponse getBooking(String bookingId);

    BookingResponse cancelBooking(String bookingId);

    /** Hết hạn các đơn PENDING_PAYMENT có holdExpiresAt trước {@code now} và trả tồn kho. */
    int expirePendingBookings(Instant now);

    PageResponse<BookingResponse> getPendingBookings(Pageable pageable);
}
