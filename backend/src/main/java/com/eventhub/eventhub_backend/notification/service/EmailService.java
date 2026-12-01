package com.eventhub.eventhub_backend.notification.service;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOffer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface EmailService {

    /**
     * Gửi email xác nhận đặt vé thành công kèm danh sách vé điện tử và mã QR.
     *
     * @param booking Đơn đặt chỗ đã thanh toán
     * @param tickets Danh sách vé đã phát hành
     */
    void sendTicketConfirmationEmail(Booking booking, List<TicketResponse> tickets);

    /**
     * Gửi email thông báo có suất mua vé từ danh sách chờ (Waitlist Offer).
     *
     * @param offer Suất mời mua vé
     */
    void sendWaitlistOfferEmail(WaitlistOffer offer);

    /**
     * Gửi lại email cho một vé điện tử cụ thể.
     *
     * @param ticket    Thực thể vé điện tử
     * @param qrPayload Nội dung QR đã ký của vé (QR không lưu trong DB)
     */
    void sendSingleTicketEmail(Ticket ticket, String qrPayload);

    /**
     * Mời một địa chỉ email làm nhân viên soát vé cho sự kiện.
     *
     * @param email      Email người được mời
     * @param eventTitle Tên sự kiện
     * @param inviterName Người mời
     * @param inviteLink Link chấp nhận (chứa token một lần)
     * @param expiresAt  Hạn của link
     */
    void sendStaffInviteEmail(String email, String eventTitle, String inviterName, String inviteLink, Instant expiresAt);

    /**
     * Báo khách: EventHub đã nhận tiền nhưng không giao được vé, và đã tạo yêu cầu hoàn tiền.
     *
     * @param booking Đơn hàng liên quan
     * @param amount  Số tiền sẽ hoàn
     * @param reason  Lý do không giao được vé
     */
    void sendRefundNoticeEmail(Booking booking, BigDecimal amount, RefundReason reason);

    /**
     * Báo khách sự kiện đã bị hủy, kèm số tiền sẽ hoàn (0 với đơn miễn phí). Gửi tối đa một lần cho mỗi đơn.
     */
    void sendEventCancelledEmail(Booking booking, String eventTitle, BigDecimal refundAmount);
}
