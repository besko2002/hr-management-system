package com.example.hr.common;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestCorrelationFilterTest {

    private final RequestCorrelationFilter filter = new RequestCorrelationFilter();

    @Test
    void generatesRequestIdSetsHeaderAndMdcAndCleansUp() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/employees");
        MockHttpServletResponse res = new MockHttpServletResponse();
        AtomicReference<String> observedMdc = new AtomicReference<>();

        filter.doFilter(req, res, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
                observedMdc.set(MDC.get(RequestCorrelationFilter.MDC_KEY));
            }
        });

        String header = res.getHeader(RequestCorrelationFilter.HEADER);
        assertThat(header).isNotBlank();
        assertThat(UUID.fromString(header)).isNotNull();
        assertThat(observedMdc.get()).isEqualTo(header);
        assertThat(MDC.get(RequestCorrelationFilter.MDC_KEY)).isNull();
    }

    @Test
    void propagatesSafeIncomingRequestId() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/employees");
        req.addHeader(RequestCorrelationFilter.HEADER, "trace-abc_123.9");
        MockHttpServletResponse res = new MockHttpServletResponse();
        AtomicReference<String> observedMdc = new AtomicReference<>();

        filter.doFilter(req, res, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
                observedMdc.set(MDC.get(RequestCorrelationFilter.MDC_KEY));
            }
        });

        assertThat(res.getHeader(RequestCorrelationFilter.HEADER)).isEqualTo("trace-abc_123.9");
        assertThat(observedMdc.get()).isEqualTo("trace-abc_123.9");
        assertThat(MDC.get(RequestCorrelationFilter.MDC_KEY)).isNull();
    }

    @Test
    void replacesUnsafeIncomingHeaderToPreventLogInjection() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/employees");
        req.addHeader(RequestCorrelationFilter.HEADER, "bad\r\nInjected: yes");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, new MockFilterChain());

        String header = res.getHeader(RequestCorrelationFilter.HEADER);
        assertThat(header).doesNotContain("\r").doesNotContain("\n");
        assertThat(UUID.fromString(header)).isNotNull();
    }
}
