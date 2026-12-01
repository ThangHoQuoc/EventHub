package com.eventhub.eventhub_backend.ticketing.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;

/**
 * Ký và kiểm tra nội dung QR của vé (mục 3.1).
 *
 * <p>Payload: {@code ticketId.eventId.version.mac}, với mac = 16 byte đầu của
 * HMAC-SHA256(secret, "EH1|ticketId|eventId|version"), base64url. Sửa 1 ký tự bất kỳ thì mac
 * không khớp. {@code version} tăng khi khách cấp lại QR, nên QR cũ (đã chụp màn hình, đã chuyển
 * cho người khác) bị từ chối dù chữ ký vẫn đúng.
 */
@Component
public class TicketQrSigner {

    private static final int MAC_BYTES = 16;
    private static final int MIN_SECRET_LENGTH = 32;

    private final byte[] secret;

    public TicketQrSigner(@Value("${eventhub.ticket.qr-secret}") String secret) {
        if (secret == null || secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException(
                    "eventhub.ticket.qr-secret (TICKET_QR_SECRET) phải có ít nhất " + MIN_SECRET_LENGTH + " ký tự");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String sign(String ticketId, String eventId, int version) {
        return ticketId + "." + eventId + "." + version + "." + mac(ticketId, eventId, version);
    }

    /** Trả nội dung QR nếu đúng định dạng và chữ ký; rỗng nếu QR giả hoặc bị sửa. */
    public Optional<SignedTicketQr> verify(String payload) {
        if (payload == null) {
            return Optional.empty();
        }
        String[] parts = payload.trim().split("\\.", -1);
        if (parts.length != 4 || parts[0].isEmpty() || parts[1].isEmpty()) {
            return Optional.empty();
        }
        int version;
        try {
            version = Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        if (version < 1 || !String.valueOf(version).equals(parts[2])) {
            return Optional.empty();
        }
        byte[] expected = mac(parts[0], parts[1], version).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = parts[3].getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(expected, actual)) {
            return Optional.empty();
        }
        return Optional.of(new SignedTicketQr(parts[0], parts[1], version));
    }

    private String mac(String ticketId, String eventId, int version) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] full = hmac.doFinal(("EH1|" + ticketId + "|" + eventId + "|" + version)
                    .getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(full, MAC_BYTES));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 không khả dụng", e);
        }
    }

    public record SignedTicketQr(String ticketId, String eventId, int version) {
    }
}
