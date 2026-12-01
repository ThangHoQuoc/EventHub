package com.eventhub.eventhub_backend.common.observability;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTest {

    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    void generatesIdPutsItInMdcDuringRequestAndClearsAfterwards() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/events"), response,
                new MockFilterChain(new jakarta.servlet.http.HttpServlet() {
                    @Override
                    protected void service(jakarta.servlet.http.HttpServletRequest req, jakarta.servlet.http.HttpServletResponse res) {
                        seen.set(MDC.get(LogContext.REQUEST_ID));
                    }
                }));

        assertThat(seen.get()).matches("[0-9a-f]{32}");
        assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo(seen.get());
        assertThat(MDC.get(LogContext.REQUEST_ID)).isNull();
    }

    @Test
    void reusesSafeIncomingIdAndReplacesUnsafeOne() throws Exception {
        MockHttpServletRequest ok = new MockHttpServletRequest("GET", "/");
        ok.addHeader(RequestIdFilter.HEADER, "frontend-1234abcd");
        MockHttpServletResponse okResponse = new MockHttpServletResponse();
        filter.doFilter(ok, okResponse, new MockFilterChain());
        assertThat(okResponse.getHeader(RequestIdFilter.HEADER)).isEqualTo("frontend-1234abcd");

        MockHttpServletRequest bad = new MockHttpServletRequest("GET", "/");
        bad.addHeader(RequestIdFilter.HEADER, "abc\nFAKE LOG LINE");
        MockHttpServletResponse badResponse = new MockHttpServletResponse();
        filter.doFilter(bad, badResponse, new MockFilterChain());
        assertThat(badResponse.getHeader(RequestIdFilter.HEADER)).matches("[0-9a-f]{32}");
    }

    @Test
    void bookingScopeRestoresPreviousValue() {
        try (LogContext.Scope outer = LogContext.booking("b-1")) {
            try (LogContext.Scope inner = LogContext.booking("b-2")) {
                assertThat(MDC.get(LogContext.BOOKING_ID)).isEqualTo("b-2");
            }
            assertThat(MDC.get(LogContext.BOOKING_ID)).isEqualTo("b-1");
        }
        assertThat(MDC.get(LogContext.BOOKING_ID)).isNull();
    }
}
