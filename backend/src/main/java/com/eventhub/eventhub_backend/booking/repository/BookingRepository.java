package com.eventhub.eventhub_backend.booking.repository;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, String> {

    Page<Booking> findByCustomerId(String customerId, Pageable pageable);

    Page<Booking> findByStatus(BookingStatus status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.status = :status and b.holdExpiresAt < :now order by b.id")
    List<Booking> findByStatusAndHoldExpiresAtBefore(@Param("status") BookingStatus status,
                                                     @Param("now") Instant now);

    /** Tổng số vé khách đang giữ hoặc đã mua cho một sự kiện. */
    @Query("SELECT COALESCE(SUM(i.quantity), 0) FROM BookingItem i WHERE i.booking.customer.id = :customerId "
            + "AND i.ticketType.event.id = :eventId AND i.booking.status IN :statuses")
    long sumQuantityByCustomerAndEvent(@Param("customerId") String customerId, @Param("eventId") String eventId,
                                       @Param("statuses") List<BookingStatus> statuses);

    @Query("SELECT COUNT(DISTINCT b.id) FROM Booking b JOIN b.items i WHERE b.customer.id = :customerId "
            + "AND i.ticketType.event.id = :eventId AND b.status = :status")
    long countByCustomerAndEventAndStatus(@Param("customerId") String customerId, @Param("eventId") String eventId,
                                          @Param("status") BookingStatus status);

    /** Số đơn khách để hết hạn kể từ một mốc (đơn tự hủy thì không tính). */
    @Query("SELECT COUNT(b) FROM Booking b WHERE b.customer.id = :customerId AND b.status = :status AND b.holdExpiresAt > :since")
    long countByCustomerAndStatusSince(@Param("customerId") String customerId, @Param("status") BookingStatus status,
                                       @Param("since") Instant since);

    @Query("SELECT COALESCE(SUM(b.totalAmount), 0) FROM Booking b WHERE b.status = :status")
    BigDecimal sumTotalAmountByStatus(@Param("status") BookingStatus status);

    @Query("SELECT COALESCE(SUM(i.subtotal), 0) FROM BookingItem i WHERE i.ticketType.event.id = :eventId AND i.booking.status = :status")
    BigDecimal sumRevenueByEventIdAndBookingStatus(@Param("eventId") String eventId, @Param("status") BookingStatus status);

    /** Đơn có tính tiền đã xác nhận mà không có Payment thành công nào: lệch cần xem khi đối soát. */
    @Query("select b from Booking b where b.status = com.eventhub.eventhub_backend.booking.entity.BookingStatus.CONFIRMED "
            + "and b.totalAmount > 0 and not exists (select p.id from Payment p where p.booking = b "
            + "and p.status = com.eventhub.eventhub_backend.payment.entity.PaymentStatus.SUCCESS) order by b.createdAt desc")
    List<Booking> findConfirmedWithoutPayment(org.springframework.data.domain.Pageable pageable);

    /** Id các đơn của sự kiện ở những trạng thái cho trước (đơn có thể nhiều loại vé, nên distinct). */
    @Query("select distinct b.id from Booking b join b.items i where i.ticketType.event.id = :eventId and b.status in :statuses")
    List<String> findIdsByEventAndStatusIn(@Param("eventId") String eventId, @Param("statuses") Collection<BookingStatus> statuses);

    @Query("select count(distinct b.id) from Booking b join b.items i where i.ticketType.event.id = :eventId and b.status = :status")
    long countByEventAndStatus(@Param("eventId") String eventId, @Param("status") BookingStatus status);

    /** Số vé theo loại vé của một sự kiện, theo trạng thái đơn: [ticketTypeId, sum(quantity)]. */
    @Query("select i.ticketType.id, coalesce(sum(i.quantity), 0) from BookingItem i "
            + "where i.ticketType.event.id = :eventId and i.booking.status = :status group by i.ticketType.id")
    List<Object[]> sumQuantityByTicketType(@Param("eventId") String eventId, @Param("status") BookingStatus status);

    @Query("select coalesce(sum(i.quantity), 0) from BookingItem i where i.booking.status = :status")
    long sumQuantityByStatus(@Param("status") BookingStatus status);

    @Query("select coalesce(sum(i.quantity), 0) from BookingItem i where i.ticketType.event.id = :eventId and i.booking.status = :status")
    long sumQuantityByEventAndStatus(@Param("eventId") String eventId, @Param("status") BookingStatus status);
}
