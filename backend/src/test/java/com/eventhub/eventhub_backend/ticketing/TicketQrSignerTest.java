package com.eventhub.eventhub_backend.ticketing;

import com.eventhub.eventhub_backend.ticketing.security.TicketCodes;
import com.eventhub.eventhub_backend.ticketing.security.TicketQrSigner;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Mục 3.1: QR ký HMAC và mã vé ngẫu nhiên. */
class TicketQrSignerTest {

    private final TicketQrSigner signer = new TicketQrSigner("unit-test-only-ticket-qr-secret-0123456789");

    @Test
    void signedPayloadVerifiesAndCarriesTicketEventAndVersion() {
        String payload = signer.sign("ticket-1", "event-1", 3);

        assertThat(signer.verify(payload)).hasValueSatisfying(qr -> {
            assertThat(qr.ticketId()).isEqualTo("ticket-1");
            assertThat(qr.eventId()).isEqualTo("event-1");
            assertThat(qr.version()).isEqualTo(3);
        });
    }

    @Test
    void changingAnySingleCharacterIsRejected() {
        String payload = signer.sign("3f6c1a52-0d7b-4f7e-9a51-1f0c2b7d9e11", "evt-ai-summit", 1);
        String alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_.";
        for (int i = 0; i < payload.length(); i++) {
            for (char replacement : new char[]{alphabet.charAt(i % alphabet.length()), 'x', '0'}) {
                if (replacement == payload.charAt(i)) {
                    continue;
                }
                String tampered = payload.substring(0, i) + replacement + payload.substring(i + 1);
                assertThat(signer.verify(tampered)).as("vị trí %d -> %s", i, tampered).isEmpty();
            }
        }
    }

    @Test
    void anotherSecretOrMalformedPayloadIsRejected() {
        TicketQrSigner other = new TicketQrSigner("another-environment-ticket-qr-secret-012345");
        assertThat(other.verify(signer.sign("ticket-1", "event-1", 1))).isEmpty();
        assertThat(signer.verify(null)).isEmpty();
        assertThat(signer.verify("EVENTHUB|TICKET|EVH-booking-1-1")).isEmpty();
        assertThat(signer.verify("ticket-1.event-1.01." + "x".repeat(22))).isEmpty();
        assertThat(signer.verify("ticket-1.event-1.0." + "x".repeat(22))).isEmpty();
    }

    @Test
    void shortSecretIsRefusedAtStartup() {
        assertThatThrownBy(() -> new TicketQrSigner("too-short"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void ticketCodesAreRandom128BitBase32AndNormalizeManualInput() {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            String code = TicketCodes.newCode();
            assertThat(code).matches("[0-9A-HJKMNP-TV-Z]{26}");
            codes.add(code);
        }
        assertThat(codes).hasSize(10_000);

        String code = TicketCodes.newCode();
        String typed = (code.substring(0, 5) + "-" + code.substring(5, 10) + " " + code.substring(10)).toLowerCase();
        assertThat(TicketCodes.normalize(typed)).isEqualTo(code);
        assertThat(TicketCodes.shortCode(code)).hasSize(TicketCodes.SHORT_LENGTH).isEqualTo(code.substring(0, 10));
    }
}
