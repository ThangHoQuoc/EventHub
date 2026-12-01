package com.eventhub.eventhub_backend.ticket;

import com.eventhub.eventhub_backend.ticket.dto.request.CreateTicketTypeRequest;
import com.eventhub.eventhub_backend.ticket.dto.request.UpdateTicketTypeRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class TicketTypePriceValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void freeTicketTypesAreAllowedButNegativePricesAreNot() {
        assertThat(priceViolations(BigDecimal.ZERO)).isZero();
        assertThat(priceViolations(new BigDecimal("150000"))).isZero();
        assertThat(priceViolations(new BigDecimal("-1"))).isEqualTo(1);
    }

    @Test
    void updateAcceptsFreePrice() {
        UpdateTicketTypeRequest zero = new UpdateTicketTypeRequest();
        zero.setPrice(BigDecimal.ZERO);
        UpdateTicketTypeRequest negative = new UpdateTicketTypeRequest();
        negative.setPrice(new BigDecimal("-5"));
        assertThat(validator.validateProperty(zero, "price")).isEmpty();
        assertThat(validator.validateProperty(negative, "price")).hasSize(1);
    }

    private long priceViolations(BigDecimal price) {
        CreateTicketTypeRequest request = new CreateTicketTypeRequest();
        request.setPrice(price);
        return validator.validateProperty(request, "price").size();
    }
}
