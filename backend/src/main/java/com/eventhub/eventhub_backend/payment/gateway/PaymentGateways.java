package com.eventhub.eventhub_backend.payment.gateway;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Tra cổng theo provider. Provider không có cổng (MANUAL, chuyển khoản) thì hoàn tiền bằng tay. */
@Component
public class PaymentGateways {

    private final Map<String, PaymentGateway> byProvider;

    public PaymentGateways(List<PaymentGateway> gateways) {
        this.byProvider = gateways.stream().collect(Collectors.toUnmodifiableMap(PaymentGateway::provider, Function.identity()));
    }

    public Optional<PaymentGateway> find(String provider) {
        return Optional.ofNullable(provider).map(byProvider::get);
    }

    public Set<String> providers() {
        return byProvider.keySet();
    }
}
