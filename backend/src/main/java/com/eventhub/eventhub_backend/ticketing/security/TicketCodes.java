package com.eventhub.eventhub_backend.ticketing.security;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Mã vé ngẫu nhiên (mục 3.1).
 *
 * <p>Mã đầy đủ: 26 ký tự Crockford base32 từ 16 byte ngẫu nhiên (128 bit), không suy ra được từ
 * mã đơn hay mã vé khác. Dạng rút gọn: 10 ký tự đầu (50 bit), chỉ dùng để gõ tay tại cổng và
 * luôn tra trong phạm vi một sự kiện.
 */
public final class TicketCodes {

    public static final int SHORT_LENGTH = 10;
    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private TicketCodes() {
    }

    public static String newCode() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        StringBuilder out = new StringBuilder(26);
        int buffer = 0;
        int bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append(ALPHABET[(buffer >>> (bits - 5)) & 31]);
                bits -= 5;
            }
        }
        if (bits > 0) {
            out.append(ALPHABET[(buffer << (5 - bits)) & 31]);
        }
        return out.toString();
    }

    public static String shortCode(String code) {
        return code.substring(0, Math.min(SHORT_LENGTH, code.length()));
    }

    /** Bỏ khoảng trắng, gạch nối; viết hoa. Người gõ tay có thể nhập "abcd-efgh-..." */
    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(input.length());
        for (char c : input.toUpperCase(Locale.ROOT).toCharArray()) {
            if ((c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z')) {
                out.append(c);
            }
        }
        return out.toString();
    }
}
