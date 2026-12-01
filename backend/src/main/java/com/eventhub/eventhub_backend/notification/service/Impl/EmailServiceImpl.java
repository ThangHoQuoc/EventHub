package com.eventhub.eventhub_backend.notification.service.Impl;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.notification.service.QRCodeService;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOffer;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * Gửi email thông báo.
 *
 * <p>Mỗi phương thức public chạy đồng bộ trên luồng của caller để chụp dữ liệu cần thiết
 * từ entity (vẫn đang trong transaction/session của caller), rồi mới đẩy việc dựng HTML,
 * sinh QR và gửi mail sang {@code mailTaskExecutor}. Luồng gửi mail không bao giờ chạm vào
 * entity JPA, nên không dùng chung Hibernate session với luồng đang commit.
 *
 * <p>Nếu đang có transaction, việc gửi chỉ được lên lịch sau khi transaction commit thành công:
 * transaction rollback thì không gửi email.
 */
@Slf4j
@Service
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender javaMailSender;
    private final QRCodeService qrCodeService;
    private final Executor mailTaskExecutor;

    public EmailServiceImpl(JavaMailSender javaMailSender,
                            QRCodeService qrCodeService,
                            @Qualifier("mailTaskExecutor") Executor mailTaskExecutor) {
        this.javaMailSender = javaMailSender;
        this.qrCodeService = qrCodeService;
        this.mailTaskExecutor = mailTaskExecutor;
    }

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    @Value("${app.mail.from-address:no-reply@eventhub.vn}")
    private String fromAddress;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm - dd/MM/yyyy")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private static final NumberFormat CURRENCY_FORMATTER = NumberFormat.getCurrencyInstance(Locale.of("vi", "VN"));

    @Override
    public void sendTicketConfirmationEmail(Booking booking, List<TicketResponse> tickets) {
        if (booking == null || booking.getCustomer() == null) {
            log.warn("Cannot send ticket confirmation email: booking or customer is null");
            return;
        }

        // Chụp dữ liệu trên luồng caller; luồng mail chỉ dùng các giá trị bất biến này.
        String recipientEmail = booking.getCustomer().getEmail();
        String customerName = booking.getCustomer().getFullName() != null ? booking.getCustomer().getFullName() : "Quý khách";
        String bookingId = booking.getId();
        BigDecimal totalAmount = booking.getTotalAmount();
        List<TicketResponse> ticketSnapshot = tickets != null ? List.copyOf(tickets) : List.of();

        dispatchAfterCommit(() -> doSendTicketConfirmationEmail(recipientEmail, customerName, bookingId, totalAmount, ticketSnapshot));
    }

    private void doSendTicketConfirmationEmail(String recipientEmail, String customerName, String bookingId,
                                               BigDecimal totalAmount, List<TicketResponse> tickets) {
        String eventTitle = !tickets.isEmpty() && tickets.getFirst().getEventTitle() != null
                ? tickets.getFirst().getEventTitle()
                : "Sự kiện EventHub";

        String subject = "[EventHub] Xác nhận đặt vé thành công & Vé điện tử - " + eventTitle;

        try {
            String htmlContent = buildTicketConfirmationHtml(bookingId, totalAmount, customerName, eventTitle, tickets);

            if (mailEnabled) {
                sendHtmlEmail(recipientEmail, subject, htmlContent);
                log.info("Ticket confirmation email sent successfully to {}", recipientEmail);
            } else {
                log.info("[MOCK EMAIL] Mail sending is disabled or in sandbox mode.");
                log.info("[MOCK EMAIL] To: {} | Subject: {}", recipientEmail, subject);
                log.info("[MOCK EMAIL] Generated {} e-tickets with QR codes for booking ID: {}",
                        tickets.size(), bookingId);
            }
        } catch (Exception e) {
            log.error("Failed to send ticket confirmation email to {}: {}", recipientEmail, e.getMessage(), e);
        }
    }

    @Override
    public void sendWaitlistOfferEmail(WaitlistOffer offer) {
        if (offer == null || offer.getWaitlistEntry() == null || offer.getWaitlistEntry().getCustomer() == null) {
            log.warn("Cannot send waitlist offer email: offer, entry or customer is null");
            return;
        }

        String recipientEmail = offer.getWaitlistEntry().getCustomer().getEmail();
        String customerName = offer.getWaitlistEntry().getCustomer().getFullName() != null
                ? offer.getWaitlistEntry().getCustomer().getFullName() : "Quý khách";
        String ticketTypeName = offer.getTicketType() != null ? offer.getTicketType().getName() : "Vé sự kiện";
        String eventTitle = offer.getTicketType() != null && offer.getTicketType().getEvent() != null
                ? offer.getTicketType().getEvent().getTitle()
                : "Sự kiện EventHub";

        int quantity = offer.getQuantity() != null ? offer.getQuantity() : 0;
        Instant expiresAt = offer.getExpiresAt();

        dispatchAfterCommit(() -> doSendWaitlistOfferEmail(recipientEmail, customerName, eventTitle, ticketTypeName, quantity, expiresAt));
    }

    private void doSendWaitlistOfferEmail(String recipientEmail, String customerName, String eventTitle,
                                          String ticketTypeName, int quantity, Instant expiresAt) {
        String subject = "[EventHub] Bạn nhận được suất mua vé từ Danh sách chờ - " + eventTitle;

        try {
            String htmlContent = buildWaitlistOfferHtml(expiresAt, quantity, customerName, eventTitle, ticketTypeName);

            if (mailEnabled) {
                sendHtmlEmail(recipientEmail, subject, htmlContent);
                log.info("Waitlist offer email sent successfully to {}", recipientEmail);
            } else {
                log.info("[MOCK EMAIL] Mail sending is disabled or in sandbox mode.");
                log.info("[MOCK EMAIL] To: {} | Subject: {}", recipientEmail, subject);
                log.info("[MOCK EMAIL] Waitlist offer for ticket type: {} expires at: {}", ticketTypeName, expiresAt);
            }
        } catch (Exception e) {
            log.error("Failed to send waitlist offer email to {}: {}", recipientEmail, e.getMessage(), e);
        }
    }

    @Override
    public void sendSingleTicketEmail(Ticket ticket, String qrPayload) {
        if (ticket == null || ticket.getCustomer() == null) {
            log.warn("Cannot resend ticket email: ticket or customer is null");
            return;
        }

        String recipientEmail = ticket.getCustomer().getEmail();
        String customerName = ticket.getCustomer().getFullName() != null ? ticket.getCustomer().getFullName() : "Quý khách";
        String eventTitle = ticket.getTicketType() != null && ticket.getTicketType().getEvent() != null
                ? ticket.getTicketType().getEvent().getTitle()
                : "Sự kiện EventHub";

        String ticketTypeName = ticket.getTicketType() != null ? ticket.getTicketType().getName() : "Vé tiêu chuẩn";
        String ticketCode = ticket.getTicketCode();

        dispatchAfterCommit(() -> doSendSingleTicketEmail(recipientEmail, customerName, eventTitle, ticketTypeName, ticketCode, qrPayload));
    }

    private void doSendSingleTicketEmail(String recipientEmail, String customerName, String eventTitle,
                                         String ticketTypeName, String ticketCode, String qrPayload) {
        String subject = "[EventHub] Gửi lại vé điện tử - " + eventTitle;

        try {
            String qrBase64 = qrCodeService.generateQRCodeBase64(qrPayload, 240, 240);

            String htmlContent = buildSingleTicketHtml(ticketCode, customerName, eventTitle, ticketTypeName, qrBase64);

            if (mailEnabled) {
                sendHtmlEmail(recipientEmail, subject, htmlContent);
                log.info("Single ticket email resent successfully to {}", recipientEmail);
            } else {
                log.info("[MOCK EMAIL] Resent ticket email to: {} for ticketCode: {}", recipientEmail, ticketCode);
            }
        } catch (Exception e) {
            log.error("Failed to resend ticket email to {}: {}", recipientEmail, e.getMessage(), e);
        }
    }

    @Override
    public void sendStaffInviteEmail(String email, String eventTitle, String inviterName, String inviteLink, Instant expiresAt) {
        if (email == null || inviteLink == null) {
            log.warn("Cannot send staff invite email: missing recipient or link");
            return;
        }
        String safeTitle = eventTitle != null ? eventTitle : "Sự kiện EventHub";
        String safeInviter = inviterName != null ? inviterName : "Ban tổ chức";
        String expiresText = expiresAt != null ? DATE_TIME_FORMATTER.format(expiresAt) : "";

        dispatchAfterCommit(() -> {
            String subject = "[EventHub] Lời mời soát vé - " + safeTitle;
            String html = String.format("""
                <!DOCTYPE html>
                <html lang="vi"><head><meta charset="UTF-8"><title>Lời mời soát vé</title></head>
                <body style="font-family:'Segoe UI', Tahoma, sans-serif; background:#f1f5f9; padding:30px 10px;">
                  <div style="max-width:560px; margin:0 auto; background:#fff; border-radius:16px; padding:28px 24px;">
                    <h1 style="margin:0 0 16px; font-size:22px; color:#0f172a;">EventHub</h1>
                    <p><strong>%s</strong> mời bạn làm nhân viên soát vé cho sự kiện <strong>%s</strong>.</p>
                    <p>Bạn chỉ có quyền quét vé tại cổng của sự kiện này. Hãy đăng nhập (hoặc đăng ký) bằng đúng địa chỉ email nhận thư này, rồi bấm nút bên dưới.</p>
                    <p style="text-align:center; margin:28px 0;">
                      <a href="%s" style="background:#4f46e5; color:#fff; padding:12px 22px; border-radius:10px; text-decoration:none; font-weight:700;">Nhận lời mời</a>
                    </p>
                    <p style="font-size:13px; color:#64748b;">Link dùng được một lần, hết hạn lúc %s. Nếu bạn không biết lời mời này, hãy bỏ qua email.</p>
                  </div>
                </body></html>
                """, escapeHtml(safeInviter), escapeHtml(safeTitle), inviteLink, expiresText);
            try {
                if (mailEnabled) {
                    sendHtmlEmail(email, subject, html);
                    log.info("Staff invite email sent to {}", email);
                } else {
                    log.info("[MOCK EMAIL] To: {} | Subject: {}", email, subject);
                }
            } catch (Exception e) {
                log.error("Failed to send staff invite email to {}: {}", email, e.getMessage(), e);
            }
        });
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    @Override
    public void sendRefundNoticeEmail(Booking booking, BigDecimal amount, RefundReason reason) {
        if (booking == null || booking.getCustomer() == null) {
            log.warn("Cannot send refund notice email: booking or customer is null");
            return;
        }
        String recipientEmail = booking.getCustomer().getEmail();
        String customerName = booking.getCustomer().getFullName() != null ? booking.getCustomer().getFullName() : "Quý khách";
        String bookingId = booking.getId();
        String amountText = amount != null ? CURRENCY_FORMATTER.format(amount) : "";
        String reasonText = switch (reason) {
            case NO_INVENTORY -> "Thanh toán của bạn đến sau khi hết thời gian giữ chỗ và vé đã được bán hết.";
            case EVENT_UNAVAILABLE -> "Sự kiện đã bị hủy hoặc không còn mở bán khi thanh toán của bạn được ghi nhận.";
            case DUPLICATE_PAYMENT -> "Đơn hàng này đã được thanh toán trước đó; khoản thanh toán sau là khoản trùng.";
        };

        dispatchAfterCommit(() -> {
            String subject = "[EventHub] Thông báo hoàn tiền cho đơn " + bookingId;
            String html = String.format("""
                <!DOCTYPE html>
                <html lang="vi"><head><meta charset="UTF-8"><title>Hoàn tiền EventHub</title></head>
                <body style="font-family:'Segoe UI', Tahoma, sans-serif; background:#f1f5f9; padding:30px 10px;">
                  <div style="max-width:560px; margin:0 auto; background:#fff; border-radius:16px; padding:28px 24px;">
                    <h1 style="margin:0 0 16px; font-size:22px; color:#0f172a;">EventHub</h1>
                    <p>Xin chào <strong>%s</strong>,</p>
                    <p>EventHub đã nhận được khoản thanh toán <strong>%s</strong> cho đơn <strong>%s</strong> nhưng không thể phát vé.</p>
                    <p>%s</p>
                    <p>Chúng tôi đã tạo yêu cầu hoàn lại toàn bộ số tiền. Bạn sẽ nhận thêm email khi tiền được hoàn về tài khoản.</p>
                    <p style="font-size:13px; color:#64748b;">Cần hỗ trợ? Liên hệ support@eventhub.vn và cung cấp mã đơn ở trên.</p>
                  </div>
                </body></html>
                """, customerName, amountText, bookingId, reasonText);
            try {
                if (mailEnabled) {
                    sendHtmlEmail(recipientEmail, subject, html);
                    log.info("Refund notice email sent to {}", recipientEmail);
                } else {
                    log.info("[MOCK EMAIL] To: {} | Subject: {}", recipientEmail, subject);
                }
            } catch (Exception e) {
                log.error("Failed to send refund notice email to {}: {}", recipientEmail, e.getMessage(), e);
            }
        });
    }

    /**
     * Có transaction đang chạy: chờ commit xong mới đẩy sang executor (rollback thì bỏ).
     * Không có transaction: đẩy sang executor ngay.
     */
    private void dispatchAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submit(task);
                }
            });
        } else {
            submit(task);
        }
    }

    private void submit(Runnable task) {
        try {
            mailTaskExecutor.execute(task);
        } catch (Exception e) {
            // Hàng đợi mail đầy hoặc executor đã tắt: không được làm hỏng nghiệp vụ đã commit.
            log.error("Could not schedule email task: {}", e.getMessage(), e);
        }
    }

    private void sendHtmlEmail(String to, String subject, String htmlBody) throws Exception {
        MimeMessage message = javaMailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(fromAddress, "EventHub Ticketing");
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(htmlBody, true);
        javaMailSender.send(message);
    }

    private String buildTicketConfirmationHtml(String bookingId, BigDecimal totalAmount, String customerName, String eventTitle, List<TicketResponse> tickets) {
        StringBuilder ticketsHtml = new StringBuilder();

        if (tickets != null && !tickets.isEmpty()) {
            for (TicketResponse t : tickets) {
                String qrBase64 = qrCodeService.generateQRCodeBase64(t.getQrPayload(), 220, 220);
                ticketsHtml.append(String.format("""
                    <div style="background:#ffffff; border:1px solid #e2e8f0; border-radius:12px; padding:20px; margin-bottom:20px; box-shadow:0 4px 6px -1px rgba(0,0,0,0.05); text-align:center;">
                        <div style="font-size:18px; font-weight:700; color:#1e293b; margin-bottom:4px;">%s</div>
                        <div style="font-size:13px; color:#64748b; margin-bottom:12px;">Mã vé: <span style="font-family:monospace; font-weight:bold; color:#2563eb; font-size:15px;">%s</span></div>
                        <div style="background:#f8fafc; display:inline-block; padding:12px; border-radius:8px; border:1px dashed #cbd5e1;">
                            <img src="%s" alt="QR Code Ticket" width="180" height="180" style="display:block; margin:0 auto;" />
                        </div>
                        <div style="margin-top:10px; font-size:12px; color:#94a3b8;">Xuất trình mã QR này tại quầy để check-in sự kiện</div>
                    </div>
                """, t.getTicketTypeName() != null ? t.getTicketTypeName() : "Vé vào cổng",
                     t.getTicketCode(),
                     qrBase64));
            }
        }

        String totalFormatted = totalAmount != null ? CURRENCY_FORMATTER.format(totalAmount) : "";

        return String.format("""
            <!DOCTYPE html>
            <html lang="vi">
            <head><meta charset="UTF-8"><title>Vé điện tử EventHub</title></head>
            <body style="font-family:'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; background-color:#f1f5f9; margin:0; padding:30px 10px;">
                <div style="max-width:620px; margin:0 auto; background:#ffffff; border-radius:16px; overflow:hidden; box-shadow:0 10px 25px rgba(0,0,0,0.08);">
                    <div style="background:linear-gradient(135deg, #2563eb 0%%, #1d4ed8 100%%); color:#ffffff; padding:32px 24px; text-align:center;">
                        <h1 style="margin:0 0 8px; font-size:26px; font-weight:800; letter-spacing:-0.5px;">EventHub</h1>
                        <p style="margin:0; font-size:16px; opacity:0.9;">Xác Nhận Đặt Vé & Vé Điện Tử</p>
                    </div>
                    
                    <div style="padding:28px 24px;">
                        <p style="font-size:16px; color:#334155; margin-top:0;">Xin chào <strong>%s</strong>,</p>
                        <p style="font-size:15px; color:#475569; line-height:1.6;">Đơn hàng của bạn cho sự kiện <strong>%s</strong> đã được thanh toán và xác nhận thành công. Dưới đây là thông tin chi tiết và vé điện tử check-in của bạn:</p>
                        
                        <div style="background:#f8fafc; border-radius:12px; padding:16px 20px; margin:20px 0; border-left:4px solid #2563eb;">
                            <div style="font-size:14px; color:#64748b; margin-bottom:6px;">Mã đơn hàng: <strong style="color:#0f172a;">%s</strong></div>
                            <div style="font-size:14px; color:#64748b; margin-bottom:6px;">Tổng thanh toán: <strong style="color:#16a34a; font-size:16px;">%s</strong></div>
                            <div style="font-size:14px; color:#64748b;">Số lượng vé: <strong style="color:#0f172a;">%d vé</strong></div>
                        </div>

                        <h3 style="color:#0f172a; font-size:18px; margin:28px 0 16px; border-bottom:2px solid #e2e8f0; padding-bottom:8px;">Danh Sách Vé Của Bạn</h3>
                        %s

                        <div style="background:#eff6ff; border:1px solid #bfdbfe; border-radius:10px; padding:16px; margin-top:24px; color:#1e40af; font-size:13px; line-height:1.5;">
                            📌 <strong>Lưu ý quan trọng:</strong> Mỗi mã QR chỉ có giá trị check-in một lần duy nhất. Vui lòng bảo mật mã vé và không chia sẻ cho người khác.
                        </div>
                    </div>

                    <div style="background:#f8fafc; padding:20px; text-align:center; font-size:12px; color:#94a3b8; border-top:1px solid #e2e8f0;">
                        Cảm ơn bạn đã lựa chọn EventHub. Nếu có thắc mắc, vui lòng liên hệ <a href="mailto:support@eventhub.vn" style="color:#2563eb; text-decoration:none;">support@eventhub.vn</a>.<br>
                        © 2026 EventHub Inc. All rights reserved.
                    </div>
                </div>
            </body>
            </html>
        """, customerName, eventTitle, bookingId, totalFormatted, tickets != null ? tickets.size() : 0, ticketsHtml.toString());
    }

    private String buildWaitlistOfferHtml(Instant expiresAt, int quantity, String customerName, String eventTitle, String ticketTypeName) {
        String expiryStr = expiresAt != null ? DATE_TIME_FORMATTER.format(expiresAt) : "trong 15 phút tới";
        String eventLink = frontendUrl + "/events";

        return String.format("""
            <!DOCTYPE html>
            <html lang="vi">
            <head><meta charset="UTF-8"><title>Suất mua vé EventHub</title></head>
            <body style="font-family:'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; background-color:#f1f5f9; margin:0; padding:30px 10px;">
                <div style="max-width:580px; margin:0 auto; background:#ffffff; border-radius:16px; overflow:hidden; box-shadow:0 10px 25px rgba(0,0,0,0.08);">
                    <div style="background:linear-gradient(135deg, #f59e0b 0%%, #d97706 100%%); color:#ffffff; padding:28px 20px; text-align:center;">
                        <h1 style="margin:0 0 6px; font-size:24px; font-weight:800;">EventHub Waitlist</h1>
                        <p style="margin:0; font-size:15px; opacity:0.95;">Đã có vé trống dành riêng cho bạn!</p>
                    </div>
                    
                    <div style="padding:28px 24px;">
                        <p style="font-size:15px; color:#334155; margin-top:0;">Xin chào <strong>%s</strong>,</p>
                        <p style="font-size:14px; color:#475569; line-height:1.6;">Hệ thống phát hiện có vé khả dụng từ sự kiện <strong>%s</strong> mà bạn đã đăng ký danh sách chờ (Waitlist).</p>
                        
                        <div style="background:#fffbeb; border:1px solid #fde68a; border-radius:12px; padding:18px; margin:20px 0;">
                            <div style="font-size:15px; color:#92400e; font-weight:700; margin-bottom:8px;">Loại vé: %s</div>
                            <div style="font-size:14px; color:#b45309; margin-bottom:6px;">Số lượng: <strong>%d vé</strong></div>
                            <div style="font-size:14px; color:#b45309;">Thời hạn hoàn tất thanh toán: <strong style="color:#b91c1c;">%s</strong></div>
                        </div>

                        <p style="font-size:13px; color:#64748b; line-height:1.5;">Suất mua vé này sẽ tự động hủy và chuyển tiếp cho người xếp hàng kế tiếp nếu bạn không hoàn tất xác nhận trước thời hạn trên.</p>

                        <div style="text-align:center; margin:30px 0;">
                            <a href="%s" style="background:#2563eb; color:#ffffff; padding:14px 28px; border-radius:8px; text-decoration:none; font-weight:700; font-size:15px; display:inline-block; box-shadow:0 4px 10px rgba(37,99,235,0.3);">Đặt & Thanh Toán Ngay</a>
                        </div>
                    </div>

                    <div style="background:#f8fafc; padding:18px; text-align:center; font-size:12px; color:#94a3b8; border-top:1px solid #e2e8f0;">
                        © 2026 EventHub Inc. Mọi thắc mắc vui lòng liên hệ support@eventhub.vn.
                    </div>
                </div>
            </body>
            </html>
        """, customerName, eventTitle, ticketTypeName, quantity, expiryStr, eventLink);
    }

    private String buildSingleTicketHtml(String ticketCode, String customerName, String eventTitle, String ticketTypeName, String qrBase64) {
        return String.format("""
            <!DOCTYPE html>
            <html lang="vi">
            <head><meta charset="UTF-8"><title>Vé điện tử EventHub</title></head>
            <body style="font-family:'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; background-color:#f1f5f9; margin:0; padding:30px 10px;">
                <div style="max-width:540px; margin:0 auto; background:#ffffff; border-radius:16px; overflow:hidden; box-shadow:0 10px 25px rgba(0,0,0,0.08);">
                    <div style="background:linear-gradient(135deg, #2563eb 0%%, #1d4ed8 100%%); color:#ffffff; padding:24px; text-align:center;">
                        <h1 style="margin:0 0 6px; font-size:24px; font-weight:800;">EventHub</h1>
                        <p style="margin:0; font-size:15px; opacity:0.9;">Vé Điện Tử Của Bạn</p>
                    </div>
                    
                    <div style="padding:24px;">
                        <p style="font-size:15px; color:#334155;">Xin chào <strong>%s</strong>,</p>
                        <p style="font-size:14px; color:#475569;">Dưới đây là vé điện tử cho sự kiện <strong>%s</strong>:</p>

                        <div style="background:#ffffff; border:1px solid #e2e8f0; border-radius:12px; padding:20px; margin:20px 0; text-align:center; box-shadow:0 4px 6px -1px rgba(0,0,0,0.05);">
                            <div style="font-size:18px; font-weight:700; color:#1e293b; margin-bottom:4px;">%s</div>
                            <div style="font-size:13px; color:#64748b; margin-bottom:12px;">Mã vé: <span style="font-family:monospace; font-weight:bold; color:#2563eb; font-size:16px;">%s</span></div>
                            <div style="background:#f8fafc; display:inline-block; padding:12px; border-radius:8px; border:1px dashed #cbd5e1;">
                                <img src="%s" alt="QR Code Ticket" width="180" height="180" style="display:block; margin:0 auto;" />
                            </div>
                        </div>

                        <div style="background:#eff6ff; border:1px solid #bfdbfe; border-radius:8px; padding:12px; color:#1e40af; font-size:12px; line-height:1.5;">
                            📌 Xuất trình mã QR tại cửa soát vé sự kiện để làm thủ tục check-in.
                        </div>
                    </div>

                    <div style="background:#f8fafc; padding:16px; text-align:center; font-size:12px; color:#94a3b8; border-top:1px solid #e2e8f0;">
                        © 2026 EventHub Inc. Hỗ trợ: support@eventhub.vn
                    </div>
                </div>
            </body>
            </html>
        """, customerName, eventTitle, ticketTypeName, ticketCode, qrBase64);
    }
}
